ALTER TABLE public.recipients
    ALTER COLUMN phone DROP NOT NULL,
    ADD COLUMN contact_method TEXT NOT NULL DEFAULT 'PHONE',
    ADD CONSTRAINT recipient_contact_method CHECK (
        (contact_method = 'PHONE' AND phone IS NOT NULL AND btrim(phone) <> '')
        OR (contact_method = 'DESK_PICKUP' AND phone IS NULL)
    );

ALTER TABLE public.registrations
    ALTER COLUMN phone DROP NOT NULL,
    ADD COLUMN contact_method TEXT NOT NULL DEFAULT 'PHONE',
    ADD COLUMN appointment_code TEXT,
    ADD COLUMN appointment_note TEXT,
    ADD COLUMN desk_request_id UUID,
    ADD COLUMN desk_initial_complete BOOLEAN,
    ADD CONSTRAINT registration_contact_method CHECK (
        (contact_method = 'PHONE' AND phone IS NOT NULL AND btrim(phone) <> ''
            AND appointment_code IS NULL AND appointment_note IS NULL
            AND desk_request_id IS NULL AND desk_initial_complete IS NULL)
        OR (contact_method = 'DESK_PICKUP' AND phone IS NULL AND is_assisted AND user_id IS NULL
            AND appointment_code IS NOT NULL AND appointment_code ~ '^HEN-[A-F0-9]{12}$'
            AND appointment_note IS NOT NULL AND btrim(appointment_note) <> ''
            AND desk_request_id IS NOT NULL AND desk_initial_complete IS NOT NULL)
    ),
    ADD CONSTRAINT registration_campaign_appointment UNIQUE (campaign_id, appointment_code),
    ADD CONSTRAINT registration_desk_request UNIQUE (campaign_id, assisted_by, desk_request_id);

CREATE FUNCTION public.create_assisted_desk_registration(
    p_campaign_id TEXT, p_recipient_name TEXT, p_appointment_note TEXT,
    p_consent BOOLEAN, p_is_complete BOOLEAN, p_request_id UUID
) RETURNS JSONB LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    campaign public.campaigns;
    registration public.registrations;
    v_name TEXT := regexp_replace(btrim(p_recipient_name), '[[:space:]]+', ' ', 'g');
    v_note TEXT := btrim(p_appointment_note);
    v_recipient UUID;
    v_code TEXT;
    v_now TIMESTAMPTZ;
BEGIN
    IF public.can_manage_campaign(p_campaign_id) IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'Bạn không có quyền đăng ký hộ cho đợt này.' USING ERRCODE = '42501';
    END IF;
    -- Use the same lock as submission and allocation. A retry can read its prior
    -- result even after intake closes or completion is recorded.
    SELECT * INTO STRICT campaign FROM public.campaigns WHERE id = p_campaign_id FOR UPDATE;
    IF p_consent IS DISTINCT FROM true OR p_is_complete IS NULL OR p_request_id IS NULL
        OR v_name IS NULL OR char_length(v_name) NOT BETWEEN 2 AND 120
        OR v_note IS NULL OR char_length(v_note) NOT BETWEEN 1 AND 500 THEN
        RAISE EXCEPTION 'Cần tên, ghi chú hẹn tại bàn và sự đồng ý của người nhận.';
    END IF;
    SELECT * INTO registration FROM public.registrations
    WHERE campaign_id = p_campaign_id AND assisted_by = auth.uid() AND desk_request_id = p_request_id;
    IF FOUND THEN
        IF ROW(registration.recipient_name, registration.appointment_note, registration.desk_initial_complete)
            IS DISTINCT FROM ROW(v_name, v_note, p_is_complete) THEN
            RAISE EXCEPTION 'Mã gửi này đã dùng cho thông tin khác. Tra lại hồ sơ đã lưu.';
        END IF;
        RETURN jsonb_build_object('id', registration.id, 'status', registration.status,
            'appointment_code', registration.appointment_code);
    END IF;

    v_now := clock_timestamp();
    IF campaign.is_archived OR NOT campaign.is_registration_open OR v_now >= campaign.registration_closes_at THEN
        RAISE EXCEPTION 'Đợt này đã đóng nhận hồ sơ mới.';
    END IF;
    LOOP
        v_code := 'HEN-' || upper(substr(replace(gen_random_uuid()::text, '-', ''), 1, 12));
        EXIT WHEN NOT EXISTS (SELECT 1 FROM public.registrations
            WHERE campaign_id = p_campaign_id AND appointment_code = v_code);
    END LOOP;
    INSERT INTO public.recipients (name_key, phone, contact_method)
    VALUES (lower(v_name), NULL, 'DESK_PICKUP') RETURNING id INTO v_recipient;
    INSERT INTO public.registrations (
        id, campaign_id, recipient_id, recipient_name, phone, is_assisted, assisted_by,
        consent_at, completed_info_at, contact_method, appointment_code, appointment_note,
        desk_request_id, desk_initial_complete
    ) VALUES (
        gen_random_uuid()::text, p_campaign_id, v_recipient, v_name, NULL, true, auth.uid(),
        v_now, CASE WHEN p_is_complete THEN v_now END, 'DESK_PICKUP', v_code, v_note,
        p_request_id, p_is_complete
    ) RETURNING * INTO registration;
    INSERT INTO public.audit_logs (entity_name, entity_id, action, actor_id)
    VALUES ('registrations', registration.id, 'SUBMIT', auth.uid());
    RETURN jsonb_build_object('id', registration.id, 'status', registration.status, 'appointment_code', v_code);
END;
$$;

REVOKE ALL ON FUNCTION public.create_assisted_desk_registration(TEXT, TEXT, TEXT, BOOLEAN, BOOLEAN, UUID)
    FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.create_assisted_desk_registration(TEXT, TEXT, TEXT, BOOLEAN, BOOLEAN, UUID)
    TO authenticated;
