CREATE SCHEMA account_provisioning;

CREATE TABLE account_provisioning.issuances (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email TEXT UNIQUE NOT NULL,
    full_name TEXT NOT NULL,
    role TEXT NOT NULL CHECK (role IN ('coordinator', 'volunteer', 'caregiver', 'donor')),
    secret_hash TEXT CHECK (secret_hash ~ '^[a-f0-9]{64}$'),
    issued_by UUID NOT NULL REFERENCES public.profiles(id) DEFERRABLE,
    expires_at TIMESTAMPTZ NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    window_started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    used_at TIMESTAMPTZ
);

REVOKE ALL ON SCHEMA account_provisioning FROM PUBLIC, anon, authenticated, service_role;
REVOKE ALL ON account_provisioning.issuances FROM PUBLIC, anon, authenticated, service_role;

CREATE FUNCTION public.issue_app_account(p_actor UUID, p_email TEXT, p_full_name TEXT,
    p_role TEXT, p_secret_hash TEXT, p_previous UUID DEFAULT NULL)
RETURNS JSONB LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    v_id UUID;
    v_previous UUID;
    v_expires TIMESTAMPTZ := clock_timestamp() + interval '24 hours';
BEGIN
    IF NOT EXISTS (SELECT 1 FROM public.profiles WHERE id = p_actor AND role = 'coordinator') THEN
        RAISE EXCEPTION 'Chỉ điều phối viên được cấp tài khoản.' USING ERRCODE = '42501';
    END IF;
    IF p_email IS NULL OR length(p_email) > 254 OR p_email <> lower(btrim(p_email))
        OR p_email !~ '^[^[:space:]@]+@[^[:space:]@]+[.][^[:space:]@]+$'
        OR nullif(btrim(p_full_name), '') IS NULL OR length(p_full_name) > 120
        OR p_role IS NULL OR p_role NOT IN ('coordinator', 'volunteer', 'caregiver', 'donor')
        OR p_secret_hash IS NULL OR p_secret_hash !~ '^[a-f0-9]{64}$' THEN
        RAISE EXCEPTION 'Thông tin cấp tài khoản không hợp lệ.' USING ERRCODE = '22023';
    END IF;

    PERFORM pg_advisory_xact_lock(hashtextextended('bcc-account:' || p_email, 0));
    IF EXISTS (SELECT 1 FROM auth.users WHERE lower(email) = p_email) THEN
        RAISE EXCEPTION 'Email này đã có tài khoản.' USING ERRCODE = '23505';
    END IF;

    SELECT id INTO v_previous FROM account_provisioning.issuances WHERE email = p_email FOR UPDATE;
    IF v_previous IS DISTINCT FROM p_previous THEN
        RAISE EXCEPTION 'Lượt cấp đã tồn tại hoặc thay đổi. Hãy làm mới danh sách quản lý.' USING ERRCODE = 'P0002';
    END IF;
    INSERT INTO account_provisioning.issuances (email, full_name, role, secret_hash, issued_by, expires_at)
    VALUES (p_email, btrim(p_full_name), p_role, p_secret_hash, p_actor, v_expires)
    ON CONFLICT (email) DO UPDATE SET id = gen_random_uuid(), full_name = EXCLUDED.full_name,
        role = EXCLUDED.role, secret_hash = EXCLUDED.secret_hash, issued_by = EXCLUDED.issued_by,
        expires_at = EXCLUDED.expires_at, attempts = 0, window_started_at = clock_timestamp(), used_at = NULL
    RETURNING id INTO v_id;

    INSERT INTO public.audit_logs (entity_name, entity_id, action, actor_id, details)
    VALUES ('account_issuances', v_id::TEXT, 'ISSUE_ACCOUNT', p_actor, jsonb_build_object('role', p_role));
    RETURN jsonb_build_object('expiresAt', v_expires);
END;
$$;

CREATE FUNCTION public.check_app_activation(p_email TEXT, p_secret_hash TEXT)
RETURNS JSONB LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    issuance account_provisioning.issuances%ROWTYPE;
    instant TIMESTAMPTZ;
    reset_window BOOLEAN;
BEGIN
    SELECT * INTO issuance FROM account_provisioning.issuances
    WHERE email = p_email FOR UPDATE;
    instant := clock_timestamp();
    IF NOT FOUND OR issuance.used_at IS NOT NULL OR issuance.expires_at <= instant THEN
        RETURN jsonb_build_object('status', 'invalid');
    END IF;
    reset_window := issuance.window_started_at <= instant - interval '15 minutes';
    IF NOT reset_window AND issuance.attempts >= 8 THEN
        RETURN jsonb_build_object('status', 'limited');
    END IF;
    UPDATE account_provisioning.issuances
    SET attempts = CASE WHEN reset_window THEN 1 ELSE issuance.attempts + 1 END,
        window_started_at = CASE WHEN reset_window THEN instant ELSE issuance.window_started_at END
    WHERE id = issuance.id;
    IF p_secret_hash IS DISTINCT FROM issuance.secret_hash THEN
        RETURN jsonb_build_object('status', 'invalid');
    END IF;
    RETURN jsonb_build_object('status', 'ready', 'issuanceId', issuance.id);
END;
$$;

DROP TRIGGER create_caregiver_profile ON auth.users;
DROP FUNCTION public.create_caregiver_profile();

CREATE FUNCTION account_provisioning.activate_issued_profile()
RETURNS TRIGGER LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    issuance account_provisioning.issuances%ROWTYPE;
    address TEXT := lower(NEW.email);
BEGIN
    IF address IS NULL THEN
        RAISE EXCEPTION 'Tài khoản phải được điều phối viên cấp.' USING ERRCODE = '42501';
    END IF;

    PERFORM pg_advisory_xact_lock(hashtextextended('bcc-account:' || address, 0));
    UPDATE account_provisioning.issuances
    SET used_at = clock_timestamp(), secret_hash = NULL
    WHERE email = address AND id = NEW.id
        AND used_at IS NULL AND expires_at > clock_timestamp()
    RETURNING * INTO issuance;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Mật khẩu tạm đã đổi, hết hạn hoặc đã dùng.' USING ERRCODE = '42501';
    END IF;
    INSERT INTO public.profiles (id, full_name, phone, role)
    VALUES (NEW.id, issuance.full_name, '', issuance.role);
    INSERT INTO public.audit_logs (entity_name, entity_id, action, actor_id, details)
    VALUES ('account_issuances', issuance.id::TEXT, 'ACTIVATE_ACCOUNT', NEW.id,
        jsonb_build_object('role', issuance.role));
    RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION account_provisioning.activate_issued_profile() FROM PUBLIC, anon, authenticated;
CREATE TRIGGER activate_issued_profile AFTER INSERT ON auth.users
FOR EACH ROW EXECUTE FUNCTION account_provisioning.activate_issued_profile();

REVOKE ALL ON FUNCTION public.issue_app_account(UUID, TEXT, TEXT, TEXT, TEXT, UUID),
    public.check_app_activation(TEXT, TEXT) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.issue_app_account(UUID, TEXT, TEXT, TEXT, TEXT, UUID),
    public.check_app_activation(TEXT, TEXT) TO service_role;

CREATE FUNCTION public.list_app_accounts(p_actor UUID, p_search TEXT, p_offset INTEGER)
RETURNS JSONB LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    result JSONB;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM public.profiles WHERE id = p_actor AND role = 'coordinator') THEN
        RAISE EXCEPTION 'Chỉ điều phối viên được quản lý tài khoản.' USING ERRCODE = '42501';
    END IF;
    WITH candidates AS (
        SELECT u.id, u.email, p.full_name, p.role, false AS pending,
            CASE WHEN u.banned_until > now() THEN 'locked' ELSE 'active' END AS status
        FROM public.profiles p JOIN auth.users u ON u.id = p.id
        WHERE p.role IN ('coordinator', 'volunteer', 'caregiver', 'donor') AND u.email IS NOT NULL
        UNION ALL
        SELECT i.id, i.email, i.full_name, i.role, true,
            CASE WHEN i.expires_at <= now() THEN 'expired' ELSE 'pending' END
        FROM account_provisioning.issuances i WHERE i.used_at IS NULL
    ), page AS (
        SELECT * FROM candidates
        WHERE strpos(lower(email || ' ' || full_name), lower(btrim(coalesce(p_search, '')))) > 0
            OR btrim(coalesce(p_search, '')) = ''
        ORDER BY lower(email), id LIMIT 31 OFFSET greatest(coalesce(p_offset, 0), 0)
    )
    SELECT coalesce(jsonb_agg(to_jsonb(page) ORDER BY lower(email), id), '[]'::JSONB) INTO result FROM page;
    RETURN jsonb_build_object('accounts', result - 30, 'hasMore', jsonb_array_length(result) > 30);
END;
$$;

CREATE FUNCTION public.cancel_app_issuance(p_actor UUID, p_issuance UUID)
RETURNS VOID LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM public.profiles WHERE id = p_actor AND role = 'coordinator') THEN
        RAISE EXCEPTION 'Chỉ điều phối viên được quản lý tài khoản.' USING ERRCODE = '42501';
    END IF;
    DELETE FROM account_provisioning.issuances WHERE id = p_issuance AND used_at IS NULL;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Lượt cấp đã thay đổi hoặc đã kích hoạt.' USING ERRCODE = 'P0002';
    END IF;
    INSERT INTO public.audit_logs (entity_name, entity_id, action, actor_id)
    VALUES ('account_issuances', p_issuance::TEXT, 'CANCEL_ISSUANCE', p_actor);
END;
$$;

REVOKE ALL ON FUNCTION public.list_app_accounts(UUID, TEXT, INTEGER), public.cancel_app_issuance(UUID, UUID)
    FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.list_app_accounts(UUID, TEXT, INTEGER), public.cancel_app_issuance(UUID, UUID)
    TO service_role;
