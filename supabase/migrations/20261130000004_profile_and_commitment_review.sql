-- Migration: Plan 6 (update_my_profile) & Plan 7 (donor commitment review & supply separation)
-- Target repo: NguyenPhan161206/BuaComBenCon (branch duy-28)

-- ============================================================================
-- 1. SCHEMA EXTENSIONS (Plan 7: campaigns & commitments)
-- ============================================================================

ALTER TABLE public.campaigns
    ADD COLUMN IF NOT EXISTS self_prepared_supply INTEGER NOT NULL DEFAULT 0;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conrelid = 'public.campaigns'::regclass
          AND conname = 'campaigns_self_prepared_supply_check'
    ) THEN
        ALTER TABLE public.campaigns
            ADD CONSTRAINT campaigns_self_prepared_supply_check
            CHECK (self_prepared_supply >= 0);
    END IF;
END $$;

ALTER TABLE public.commitments
    ADD COLUMN IF NOT EXISTS confirmed_quantity INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS request_id TEXT,
    ADD COLUMN IF NOT EXISTS reviewed_by UUID REFERENCES public.profiles(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS review_note TEXT NOT NULL DEFAULT '';

-- Backfill confirmed_quantity for any pre-existing CONFIRMED commitments
UPDATE public.commitments
SET confirmed_quantity = quantity
WHERE status = 'CONFIRMED'
  AND confirmed_quantity = 0;

-- Backfill self_prepared_supply on existing campaigns so
-- confirmed_supply = self_prepared_supply + SUM(confirmed_quantity)
UPDATE public.campaigns c
SET self_prepared_supply = GREATEST(
    0,
    c.confirmed_supply - COALESCE((
        SELECT SUM(cm.confirmed_quantity)
        FROM public.commitments cm
        WHERE cm.campaign_id = c.id
          AND cm.status IN ('CONFIRMED', 'PARTIALLY_CONFIRMED')
    ), 0)
);

-- Keep self_prepared_supply in sync when seed.sql, create_campaign, or legacy inserts
-- create a new campaign with confirmed_supply > 0 without specifying self_prepared_supply
CREATE OR REPLACE FUNCTION public.sync_campaign_self_prepared_on_insert()
RETURNS TRIGGER
LANGUAGE plpgsql
SET search_path = ''
AS $$
BEGIN
    IF NEW.self_prepared_supply = 0 AND NEW.confirmed_supply > 0 THEN
        NEW.self_prepared_supply := NEW.confirmed_supply;
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_campaigns_sync_self_prepared ON public.campaigns;
CREATE TRIGGER trg_campaigns_sync_self_prepared
    BEFORE INSERT ON public.campaigns
    FOR EACH ROW
    EXECUTE FUNCTION public.sync_campaign_self_prepared_on_insert();

-- Replace old status CHECK constraint on public.commitments
DO $$
DECLARE
    v_constraint TEXT;
BEGIN
    SELECT conname INTO v_constraint
    FROM pg_constraint
    WHERE conrelid = 'public.commitments'::regclass
      AND contype = 'c'
      AND pg_get_constraintdef(oid) LIKE '%status%'
      AND pg_get_constraintdef(oid) LIKE '%PENDING%';

    IF v_constraint IS NOT NULL THEN
        EXECUTE format('ALTER TABLE public.commitments DROP CONSTRAINT %I', v_constraint);
    END IF;
END $$;

ALTER TABLE public.commitments
    DROP CONSTRAINT IF EXISTS commitments_status_check,
    DROP CONSTRAINT IF EXISTS commitments_confirmed_quantity_check,
    DROP CONSTRAINT IF EXISTS commitments_status_quantity_consistency,
    DROP CONSTRAINT IF EXISTS commitments_request_id_not_blank;

ALTER TABLE public.commitments
    ADD CONSTRAINT commitments_status_check
        CHECK (status IN ('PENDING', 'CONFIRMED', 'PARTIALLY_CONFIRMED', 'REJECTED', 'CANCELLED')),
    ADD CONSTRAINT commitments_confirmed_quantity_check
        CHECK (confirmed_quantity >= 0 AND confirmed_quantity <= quantity),
    ADD CONSTRAINT commitments_status_quantity_consistency
        CHECK (
            (status = 'PENDING' AND confirmed_quantity = 0)
            OR (status = 'CONFIRMED' AND confirmed_quantity = quantity)
            OR (status = 'PARTIALLY_CONFIRMED' AND confirmed_quantity > 0 AND confirmed_quantity < quantity)
            OR (status IN ('REJECTED', 'CANCELLED') AND confirmed_quantity = 0)
        ),
    ADD CONSTRAINT commitments_request_id_not_blank
        CHECK (request_id IS NULL OR btrim(request_id) <> '');

CREATE UNIQUE INDEX IF NOT EXISTS idx_commitments_donor_request_id
    ON public.commitments (donor_id, request_id)
    WHERE request_id IS NOT NULL;

-- ============================================================================
-- 2. INTERNAL HELPER: RECALCULATE CAMPAIGN SUPPLY
--    Caller MUST hold public.lock_campaign(p_campaign_id)
-- ============================================================================

CREATE OR REPLACE FUNCTION public.recalculate_campaign_supply(p_campaign_id TEXT)
RETURNS TABLE (
    pledged_supply INTEGER,
    confirmed_supply INTEGER,
    self_prepared_supply INTEGER,
    confirmed_from_commitments INTEGER
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_campaign public.campaigns%ROWTYPE;
    v_pledged INTEGER;
    v_from_commitments INTEGER;
    v_new_confirmed INTEGER;
    v_allocated_count INTEGER;
BEGIN
    SELECT * INTO v_campaign
    FROM public.campaigns
    WHERE id = p_campaign_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Khong tim thay dot ho tro %', p_campaign_id USING ERRCODE = 'P0002';
    END IF;

    SELECT
        COALESCE(SUM(quantity) FILTER (WHERE status IN ('PENDING', 'CONFIRMED', 'PARTIALLY_CONFIRMED')), 0),
        COALESCE(SUM(confirmed_quantity) FILTER (WHERE status IN ('CONFIRMED', 'PARTIALLY_CONFIRMED')), 0)
    INTO v_pledged, v_from_commitments
    FROM public.commitments
    WHERE campaign_id = p_campaign_id;

    v_new_confirmed := v_campaign.self_prepared_supply + v_from_commitments;

    IF v_new_confirmed > 1000 THEN
        RAISE EXCEPTION 'Tong nguon xac nhan vuot qua gioi han 1000 suat' USING ERRCODE = '22023';
    END IF;

    SELECT COUNT(*)::INTEGER INTO v_allocated_count
    FROM public.registrations
    WHERE campaign_id = p_campaign_id
      AND status IN ('ALLOCATED', 'RECEIVED');

    IF v_new_confirmed < v_allocated_count THEN
        RAISE EXCEPTION 'Tong nguon xac nhan (%) khong the thap hon so suat da phan bo (%)',
            v_new_confirmed, v_allocated_count
            USING ERRCODE = '22023';
    END IF;

    IF v_new_confirmed < v_campaign.prepared_supply THEN
        RAISE EXCEPTION 'Tong nguon xac nhan (%) khong the thap hon so suat thuc chuan bi (%)',
            v_new_confirmed, v_campaign.prepared_supply
            USING ERRCODE = '22023';
    END IF;

    UPDATE public.campaigns
    SET pledged_supply = v_pledged,
        confirmed_supply = v_new_confirmed,
        updated_at = clock_timestamp()
    WHERE id = p_campaign_id;

    RETURN QUERY
    SELECT v_pledged, v_new_confirmed, v_campaign.self_prepared_supply, v_from_commitments;
END;
$$;

-- ============================================================================
-- 3. PLAN 6 RPC: update_my_profile(p_full_name, p_phone)
-- ============================================================================

CREATE OR REPLACE FUNCTION public.update_my_profile(
    p_full_name TEXT,
    p_phone TEXT
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_uid UUID := auth.uid();
    v_profile public.profiles%ROWTYPE;
    v_name TEXT := btrim(coalesce(p_full_name, ''));
    v_phone TEXT := btrim(coalesce(p_phone, ''));
    v_digits TEXT;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Chua dang nhap' USING ERRCODE = '42501';
    END IF;

    SELECT * INTO v_profile
    FROM public.profiles
    WHERE id = v_uid
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Khong tim thay ho so nguoi dung' USING ERRCODE = '42501';
    END IF;

    IF v_name = '' OR char_length(v_name) > 120 THEN
        RAISE EXCEPTION 'Ten hien thi khong hop le' USING ERRCODE = '22023';
    END IF;

    IF v_phone = '' THEN
        IF v_profile.role <> 'caregiver' THEN
            RAISE EXCEPTION 'So dien thoai khong duoc de trong doi voi vai tro nay' USING ERRCODE = '22023';
        END IF;
    ELSE
        IF v_phone !~ '^[0-9+() .-]{8,20}$' THEN
            RAISE EXCEPTION 'So dien thoai khong hop le' USING ERRCODE = '22023';
        END IF;
        v_digits := regexp_replace(v_phone, '[^0-9]', '', 'g');
        IF char_length(v_digits) < 9 OR char_length(v_digits) > 15 THEN
            RAISE EXCEPTION 'So dien thoai phai co tu 9 den 15 chu so' USING ERRCODE = '22023';
        END IF;
    END IF;

    UPDATE public.profiles
    SET full_name = v_name,
        phone = v_phone,
        updated_at = clock_timestamp()
    WHERE id = v_uid
    RETURNING * INTO v_profile;

    INSERT INTO public.audit_logs (entity_name, entity_id, action, actor_id, details)
    VALUES (
        'profiles',
        v_uid::TEXT,
        'UPDATE_PROFILE',
        v_uid,
        jsonb_build_object(
            'full_name', v_profile.full_name,
            'has_phone', v_profile.phone <> ''
        )
    );

    RETURN jsonb_build_object(
        'id', v_profile.id,
        'full_name', v_profile.full_name,
        'phone', v_profile.phone,
        'role', v_profile.role,
        'updated_at', v_profile.updated_at
    );
END;
$$;

-- ============================================================================
-- 4. PLAN 7 RPC: save_commitment (idempotent via p_request_id)
-- ============================================================================

DROP FUNCTION IF EXISTS public.save_commitment(TEXT, INTEGER, TEXT, BOOLEAN);

CREATE OR REPLACE FUNCTION public.save_commitment(
    p_campaign_id TEXT,
    p_quantity INTEGER,
    p_cadence TEXT,
    p_consent BOOLEAN,
    p_request_id TEXT DEFAULT NULL
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_uid UUID := auth.uid();
    v_donor public.profiles%ROWTYPE;
    v_campaign public.campaigns%ROWTYPE;
    v_existing public.commitments%ROWTYPE;
    v_created public.commitments%ROWTYPE;
    v_req_id TEXT := NULLIF(btrim(coalesce(p_request_id, '')), '');
    v_digits TEXT;
BEGIN
    SELECT * INTO v_donor
    FROM public.profiles
    WHERE id = v_uid
      AND role = 'donor';

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Chi nha hao tam moi co the gui cam ket' USING ERRCODE = '42501';
    END IF;

    v_digits := regexp_replace(coalesce(v_donor.phone, ''), '[^0-9]', '', 'g');
    IF btrim(coalesce(v_donor.phone, '')) = '' OR char_length(v_digits) < 9 OR char_length(v_digits) > 15 THEN
        RAISE EXCEPTION 'Vui long cap nhat so dien thoai lien he hop le truoc khi gui cam ket'
            USING ERRCODE = '22023';
    END IF;

    IF p_consent IS DISTINCT FROM true OR p_quantity IS NULL OR p_quantity NOT BETWEEN 1 AND 1000 THEN
        RAISE EXCEPTION 'Thong tin cam ket khong hop le' USING ERRCODE = '22023';
    END IF;

    IF p_cadence NOT IN ('Theo đợt', 'Mong muốn theo tuần', 'Mong muốn theo tháng') THEN
        RAISE EXCEPTION 'Tan suat cam ket khong hop le' USING ERRCODE = '22023';
    END IF;

    PERFORM public.lock_campaign(p_campaign_id);

    SELECT * INTO v_campaign
    FROM public.campaigns
    WHERE id = p_campaign_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Khong tim thay dot ho tro %', p_campaign_id USING ERRCODE = 'P0002';
    END IF;

    IF v_campaign.is_archived THEN
        RAISE EXCEPTION 'Dot ho tro da dong, khong the gui them cam ket' USING ERRCODE = '22023';
    END IF;

    -- Idempotency check by (donor_id, request_id)
    IF v_req_id IS NOT NULL THEN
        SELECT * INTO v_existing
        FROM public.commitments
        WHERE donor_id = v_uid
          AND request_id = v_req_id;

        IF FOUND THEN
            RETURN jsonb_build_object(
                'id', v_existing.id,
                'campaign_id', v_existing.campaign_id,
                'quantity', v_existing.quantity,
                'confirmed_quantity', v_existing.confirmed_quantity,
                'cadence', v_existing.cadence,
                'status', v_existing.status,
                'request_id', v_existing.request_id,
                'created_at', v_existing.created_at,
                'updated_at', v_existing.updated_at,
                'idempotent', true
            );
        END IF;
    END IF;

    INSERT INTO public.commitments (
        campaign_id,
        donor_id,
        donor_name,
        donor_phone,
        quantity,
        cadence,
        consent,
        status,
        confirmed_quantity,
        request_id
    )
    VALUES (
        p_campaign_id,
        v_uid,
        v_donor.full_name,
        v_donor.phone,
        p_quantity,
        p_cadence,
        true,
        'PENDING',
        0,
        v_req_id
    )
    RETURNING * INTO v_created;

    PERFORM public.recalculate_campaign_supply(p_campaign_id);

    INSERT INTO public.audit_logs (entity_name, entity_id, action, actor_id, details)
    VALUES (
        'commitments',
        v_created.id::TEXT,
        'CREATE_COMMITMENT',
        v_uid,
        jsonb_build_object(
            'campaign_id', p_campaign_id,
            'quantity', p_quantity,
            'cadence', p_cadence,
            'request_id', v_req_id
        )
    );

    RETURN jsonb_build_object(
        'id', v_created.id,
        'campaign_id', v_created.campaign_id,
        'quantity', v_created.quantity,
        'confirmed_quantity', v_created.confirmed_quantity,
        'cadence', v_created.cadence,
        'status', v_created.status,
        'request_id', v_created.request_id,
        'created_at', v_created.created_at,
        'updated_at', v_created.updated_at,
        'idempotent', false
    );
END;
$$;

-- ============================================================================
-- 5. PLAN 7 RPC: review_commitment (confirm full/partial or reject with reason)
-- ============================================================================

CREATE OR REPLACE FUNCTION public.review_commitment(
    p_commitment_id UUID,
    p_decision TEXT,
    p_confirmed_quantity INTEGER DEFAULT NULL,
    p_review_note TEXT DEFAULT '',
    p_expected_updated_at TIMESTAMPTZ DEFAULT NULL
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_uid UUID := auth.uid();
    v_campaign_id TEXT;
    v_commitment public.commitments%ROWTYPE;
    v_decision TEXT := upper(btrim(coalesce(p_decision, '')));
    v_note TEXT := btrim(coalesce(p_review_note, ''));
    v_new_status TEXT;
    v_new_confirmed INTEGER;
    v_supply RECORD;
BEGIN
    SELECT campaign_id INTO v_campaign_id
    FROM public.commitments
    WHERE id = p_commitment_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Khong tim thay cam ket' USING ERRCODE = 'P0002';
    END IF;

    IF public.can_manage_campaign(v_campaign_id) IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'Ban khong co quyen duyet cam ket cho dot ho tro nay' USING ERRCODE = '42501';
    END IF;

    -- Lock campaign first, then commitment row to keep lock ordering consistent
    PERFORM public.lock_campaign(v_campaign_id);

    SELECT * INTO v_commitment
    FROM public.commitments
    WHERE id = p_commitment_id
    FOR UPDATE;

    IF v_commitment.status = 'CANCELLED' THEN
        RAISE EXCEPTION 'Cam ket da bi huy, khong the xu ly' USING ERRCODE = '22023';
    END IF;

    IF v_decision = 'CONFIRM' THEN
        v_new_confirmed := coalesce(p_confirmed_quantity, v_commitment.quantity);
        IF v_new_confirmed < 1 OR v_new_confirmed > v_commitment.quantity THEN
            RAISE EXCEPTION 'So suat xac nhan phai nam trong khoang tu 1 den %', v_commitment.quantity
                USING ERRCODE = '22023';
        END IF;
        v_new_status := CASE
            WHEN v_new_confirmed = v_commitment.quantity THEN 'CONFIRMED'
            ELSE 'PARTIALLY_CONFIRMED'
        END;
    ELSIF v_decision = 'REJECT' THEN
        IF v_note = '' THEN
            RAISE EXCEPTION 'Vui long nhap ly do tu choi cam ket' USING ERRCODE = '22023';
        END IF;
        v_new_confirmed := 0;
        v_new_status := 'REJECTED';
    ELSE
        RAISE EXCEPTION 'Quyet dinh xu ly khong hop le (chi nhan CONFIRM hoac REJECT)' USING ERRCODE = '22023';
    END IF;

    -- Idempotent if same target state is submitted again
    IF v_commitment.status = v_new_status
       AND v_commitment.confirmed_quantity = v_new_confirmed
       AND v_commitment.review_note = v_note THEN
        SELECT c.pledged_supply, c.confirmed_supply, c.self_prepared_supply
        INTO v_supply
        FROM public.campaigns c
        WHERE c.id = v_campaign_id;

        RETURN jsonb_build_object(
            'id', v_commitment.id,
            'campaign_id', v_commitment.campaign_id,
            'quantity', v_commitment.quantity,
            'confirmed_quantity', v_commitment.confirmed_quantity,
            'status', v_commitment.status,
            'reviewed_by', v_commitment.reviewed_by,
            'reviewed_at', v_commitment.reviewed_at,
            'review_note', v_commitment.review_note,
            'updated_at', v_commitment.updated_at,
            'campaign_pledged_supply', v_supply.pledged_supply,
            'campaign_confirmed_supply', v_supply.confirmed_supply,
            'campaign_self_prepared_supply', v_supply.self_prepared_supply,
            'idempotent', true
        );
    END IF;

    -- Optimistic concurrency check when caller passes expected updated_at
    IF p_expected_updated_at IS NOT NULL
       AND date_trunc('milliseconds', v_commitment.updated_at) <> date_trunc('milliseconds', p_expected_updated_at) THEN
        RAISE EXCEPTION 'Cam ket da duoc cap nhat boi phien khac, vui long lam moi du lieu'
            USING ERRCODE = '40001';
    END IF;

    UPDATE public.commitments
    SET status = v_new_status,
        confirmed_quantity = v_new_confirmed,
        reviewed_by = v_uid,
        reviewed_at = clock_timestamp(),
        review_note = v_note,
        updated_at = clock_timestamp()
    WHERE id = p_commitment_id
    RETURNING * INTO v_commitment;

    SELECT * INTO v_supply
    FROM public.recalculate_campaign_supply(v_campaign_id);

    INSERT INTO public.audit_logs (entity_name, entity_id, action, actor_id, details)
    VALUES (
        'commitments',
        p_commitment_id::TEXT,
        'REVIEW_COMMITMENT',
        v_uid,
        jsonb_build_object(
            'campaign_id', v_campaign_id,
            'decision', v_decision,
            'status', v_new_status,
            'confirmed_quantity', v_new_confirmed,
            'review_note', v_note,
            'campaign_confirmed_supply', v_supply.confirmed_supply,
            'campaign_pledged_supply', v_supply.pledged_supply
        )
    );

    RETURN jsonb_build_object(
        'id', v_commitment.id,
        'campaign_id', v_commitment.campaign_id,
        'quantity', v_commitment.quantity,
        'confirmed_quantity', v_commitment.confirmed_quantity,
        'status', v_commitment.status,
        'reviewed_by', v_commitment.reviewed_by,
        'reviewed_at', v_commitment.reviewed_at,
        'review_note', v_commitment.review_note,
        'updated_at', v_commitment.updated_at,
        'campaign_pledged_supply', v_supply.pledged_supply,
        'campaign_confirmed_supply', v_supply.confirmed_supply,
        'campaign_self_prepared_supply', v_supply.self_prepared_supply,
        'idempotent', false
    );
END;
$$;

-- ============================================================================
-- 6. PLAN 7 RPC: update_campaign_self_supply & keep update_campaign_supply synced
-- ============================================================================

CREATE OR REPLACE FUNCTION public.update_campaign_self_supply(
    p_campaign_id TEXT,
    p_self_prepared INTEGER,
    p_prepared INTEGER,
    p_note TEXT DEFAULT ''
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_uid UUID := auth.uid();
    v_from_commitments INTEGER;
    v_total_confirmed INTEGER;
    v_allocated_count INTEGER;
    v_handed_over_count INTEGER;
    v_pledged INTEGER;
BEGIN
    IF public.can_manage_campaign(p_campaign_id) IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'Ban khong co quyen cap nhat nguon dot ho tro nay' USING ERRCODE = '42501';
    END IF;

    PERFORM public.lock_campaign(p_campaign_id);

    IF p_self_prepared IS NULL OR p_prepared IS NULL OR p_self_prepared < 0 OR p_prepared < 0 OR p_self_prepared > 1000 THEN
        RAISE EXCEPTION 'So luong nguon khong hop le' USING ERRCODE = '22023';
    END IF;

    SELECT
        COALESCE(SUM(quantity) FILTER (WHERE status IN ('PENDING', 'CONFIRMED', 'PARTIALLY_CONFIRMED')), 0),
        COALESCE(SUM(confirmed_quantity) FILTER (WHERE status IN ('CONFIRMED', 'PARTIALLY_CONFIRMED')), 0)
    INTO v_pledged, v_from_commitments
    FROM public.commitments
    WHERE campaign_id = p_campaign_id;

    v_total_confirmed := p_self_prepared + v_from_commitments;

    IF v_total_confirmed > 1000 OR p_prepared > v_total_confirmed THEN
        RAISE EXCEPTION 'So thuc chuan bi khong the vuot qua tong nguon xac nhan (% suat)', v_total_confirmed
            USING ERRCODE = '22023';
    END IF;

    SELECT COUNT(*)::INTEGER INTO v_allocated_count
    FROM public.registrations
    WHERE campaign_id = p_campaign_id
      AND status IN ('ALLOCATED', 'RECEIVED');

    IF v_total_confirmed < v_allocated_count THEN
        RAISE EXCEPTION 'Tong nguon xac nhan (%) khong the thap hon so suat da phan bo (%)',
            v_total_confirmed, v_allocated_count
            USING ERRCODE = '22023';
    END IF;

    SELECT COUNT(*)::INTEGER INTO v_handed_over_count
    FROM public.handovers
    WHERE campaign_id = p_campaign_id;

    IF p_prepared < v_handed_over_count THEN
        RAISE EXCEPTION 'So suat thuc chuan bi (%) khong the thap hon so suat da trao (%)',
            p_prepared, v_handed_over_count
            USING ERRCODE = '22023';
    END IF;

    UPDATE public.campaigns
    SET self_prepared_supply = p_self_prepared,
        confirmed_supply = v_total_confirmed,
        pledged_supply = v_pledged,
        prepared_supply = p_prepared,
        note = coalesce(p_note, ''),
        updated_at = clock_timestamp()
    WHERE id = p_campaign_id;

    INSERT INTO public.audit_logs (entity_name, entity_id, action, actor_id, details)
    VALUES (
        'campaigns',
        p_campaign_id,
        'UPDATE_SELF_SUPPLY',
        v_uid,
        jsonb_build_object(
            'self_prepared_supply', p_self_prepared,
            'confirmed_from_commitments', v_from_commitments,
            'confirmed_supply', v_total_confirmed,
            'prepared_supply', p_prepared
        )
    );

    RETURN jsonb_build_object(
        'campaign_id', p_campaign_id,
        'self_prepared_supply', p_self_prepared,
        'confirmed_from_commitments', v_from_commitments,
        'confirmed_supply', v_total_confirmed,
        'pledged_supply', v_pledged,
        'prepared_supply', p_prepared
    );
END;
$$;

-- Keep legacy update_campaign_supply consistent with self_prepared_supply
CREATE OR REPLACE FUNCTION public.update_campaign_supply(
    p_campaign_id TEXT,
    p_confirmed INTEGER,
    p_prepared INTEGER,
    p_note TEXT DEFAULT ''
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_from_commitments INTEGER;
    v_self_prepared INTEGER;
BEGIN
    IF public.can_manage_campaign(p_campaign_id) IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'Ban khong co quyen cap nhat nguon dot ho tro nay' USING ERRCODE = '42501';
    END IF;

    PERFORM public.lock_campaign(p_campaign_id);

    SELECT COALESCE(SUM(confirmed_quantity) FILTER (WHERE status IN ('CONFIRMED', 'PARTIALLY_CONFIRMED')), 0)
    INTO v_from_commitments
    FROM public.commitments
    WHERE campaign_id = p_campaign_id;

    IF p_confirmed IS NULL OR p_confirmed < v_from_commitments THEN
        RAISE EXCEPTION 'Tong nguon xac nhan khong the thap hon tong cam ket da xac nhan (% suat)', v_from_commitments
            USING ERRCODE = '22023';
    END IF;

    v_self_prepared := p_confirmed - v_from_commitments;

    PERFORM public.update_campaign_self_supply(p_campaign_id, v_self_prepared, p_prepared, p_note);
END;
$$;

-- Extend campaign_summary JSONB with self_prepared & confirmed_from_commitments
CREATE OR REPLACE FUNCTION public.campaign_summary(p_campaign_id TEXT)
RETURNS JSONB
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_campaign public.campaigns%ROWTYPE;
    v_received INTEGER;
    v_recent JSONB;
    v_can_distribute BOOLEAN;
BEGIN
    SELECT * INTO v_campaign
    FROM public.campaigns
    WHERE id = p_campaign_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Khong tim thay dot ho tro %', p_campaign_id USING ERRCODE = 'P0002';
    END IF;

    v_can_distribute := public.can_distribute(p_campaign_id) IS TRUE;

    IF NOT v_can_distribute AND NOT (public.current_user_role() IN ('caregiver', 'donor') AND v_campaign.is_archived) THEN
        RAISE EXCEPTION 'Khong co quyen xem bao cao dot ho tro nay' USING ERRCODE = '42501';
    END IF;

    IF v_campaign.is_archived THEN
        v_received := v_campaign.archived_received;
    ELSE
        SELECT COUNT(*)::INTEGER INTO v_received
        FROM public.handovers
        WHERE campaign_id = p_campaign_id;
    END IF;

    IF v_can_distribute THEN
        SELECT COALESCE(jsonb_agg(h.handover_time), '[]'::jsonb) INTO v_recent
        FROM (
            SELECT handover_time
            FROM public.handovers
            WHERE campaign_id = p_campaign_id
            ORDER BY handover_time DESC
            LIMIT 50
        ) h;
    ELSE
        v_recent := '[]'::jsonb;
    END IF;

    RETURN jsonb_build_object(
        'pledged', v_campaign.pledged_supply,
        'confirmed', v_campaign.confirmed_supply,
        'self_prepared', v_campaign.self_prepared_supply,
        'confirmed_from_commitments', GREATEST(0, v_campaign.confirmed_supply - v_campaign.self_prepared_supply),
        'prepared', v_campaign.prepared_supply,
        'received', v_received,
        'recent_handovers', v_recent
    );
END;
$$;

-- ============================================================================
-- 7. PERMISSIONS (REVOKE / GRANT)
-- ============================================================================

REVOKE EXECUTE ON FUNCTION public.recalculate_campaign_supply(TEXT)
    FROM PUBLIC, anon, authenticated;

REVOKE EXECUTE ON FUNCTION public.update_my_profile(TEXT, TEXT)
    FROM PUBLIC, anon, authenticated;
REVOKE EXECUTE ON FUNCTION public.save_commitment(TEXT, INTEGER, TEXT, BOOLEAN, TEXT)
    FROM PUBLIC, anon, authenticated;
REVOKE EXECUTE ON FUNCTION public.review_commitment(UUID, TEXT, INTEGER, TEXT, TIMESTAMPTZ)
    FROM PUBLIC, anon, authenticated;
REVOKE EXECUTE ON FUNCTION public.update_campaign_self_supply(TEXT, INTEGER, INTEGER, TEXT)
    FROM PUBLIC, anon, authenticated;
REVOKE EXECUTE ON FUNCTION public.update_campaign_supply(TEXT, INTEGER, INTEGER, TEXT)
    FROM PUBLIC, anon, authenticated;
REVOKE EXECUTE ON FUNCTION public.campaign_summary(TEXT)
    FROM PUBLIC, anon, authenticated;

GRANT EXECUTE ON FUNCTION public.update_my_profile(TEXT, TEXT) TO authenticated;
GRANT EXECUTE ON FUNCTION public.save_commitment(TEXT, INTEGER, TEXT, BOOLEAN, TEXT) TO authenticated;
GRANT EXECUTE ON FUNCTION public.review_commitment(UUID, TEXT, INTEGER, TEXT, TIMESTAMPTZ) TO authenticated;
GRANT EXECUTE ON FUNCTION public.update_campaign_self_supply(TEXT, INTEGER, INTEGER, TEXT) TO authenticated;
GRANT EXECUTE ON FUNCTION public.update_campaign_supply(TEXT, INTEGER, INTEGER, TEXT) TO authenticated;
GRANT EXECUTE ON FUNCTION public.campaign_summary(TEXT) TO authenticated;