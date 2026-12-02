-- Integration & business-rule tests for Plan 6 (update_my_profile) & Plan 7 (commitment review)
-- Run via: psql "$DB_URL" -X -v ON_ERROR_STOP=1 -f supabase/tests/02_profile_and_commitment_review_test.sql

BEGIN;
SET LOCAL plpgsql.check_asserts = on;

-- ============================================================================
-- 0. Privilege checks (internal helper revoked, public RPCs granted)
-- ============================================================================
DO $$
BEGIN
    ASSERT NOT has_function_privilege('authenticated', 'public.recalculate_campaign_supply(text)', 'EXECUTE'),
        'authenticated must NOT execute internal helper recalculate_campaign_supply';
    ASSERT has_function_privilege('authenticated', 'public.update_my_profile(text, text)', 'EXECUTE'),
        'authenticated must execute update_my_profile';
    ASSERT has_function_privilege('authenticated', 'public.save_commitment(text, integer, text, boolean, text)', 'EXECUTE'),
        'authenticated must execute save_commitment';
    ASSERT has_function_privilege('authenticated', 'public.review_commitment(uuid, text, integer, text, timestamptz)', 'EXECUTE'),
        'authenticated must execute review_commitment';
    ASSERT has_function_privilege('authenticated', 'public.update_campaign_self_supply(text, integer, integer, text)', 'EXECUTE'),
        'authenticated must execute update_campaign_self_supply';
    ASSERT NOT has_table_privilege('authenticated', 'public.profiles', 'UPDATE'),
        'authenticated must NOT directly UPDATE public.profiles';
    ASSERT NOT has_table_privilege('authenticated', 'public.commitments', 'UPDATE'),
        'authenticated must NOT directly UPDATE public.commitments';
    RAISE NOTICE 'PASS: 0. Privileges verified';
END $$;

-- ============================================================================
-- 1. Plan 6: update_my_profile (caregiver allows empty phone; role immutable)
-- ============================================================================
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111111', true);

DO $$
DECLARE
    v_res JSONB;
BEGIN
    v_res := public.update_my_profile('Chị Lan (Gia đình)', '');
    ASSERT v_res->>'full_name' = 'Chị Lan (Gia đình)', 'Caregiver full_name should update';
    ASSERT v_res->>'phone' = '', 'Caregiver phone should allow empty string';
    ASSERT v_res->>'role' = 'caregiver', 'Role must remain caregiver';

    v_res := public.update_my_profile('Chị Lan (Gia đình)', '0912 345 678');
    ASSERT v_res->>'phone' = '0912 345 678', 'Caregiver valid phone should save';

    BEGIN
        PERFORM public.update_my_profile('   ', '0912345678');
        RAISE EXCEPTION 'Expected blank name to fail';
    EXCEPTION WHEN invalid_parameter_value THEN
        NULL;
    END;

    BEGIN
        PERFORM public.update_my_profile('Chị Lan', '123');
        RAISE EXCEPTION 'Expected short phone to fail';
    EXCEPTION WHEN invalid_parameter_value THEN
        NULL;
    END;

    RAISE NOTICE 'PASS: 1. Caregiver update_my_profile verified';
END $$;

-- ============================================================================
-- 2. Plan 6: Donor cannot clear phone via update_my_profile
-- ============================================================================
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444444', true);

DO $$
DECLARE
    v_res JSONB;
BEGIN
    BEGIN
        PERFORM public.update_my_profile('Anh Minh', '');
        RAISE EXCEPTION 'Expected empty phone for donor to fail';
    EXCEPTION WHEN invalid_parameter_value THEN
        NULL;
    END;

    v_res := public.update_my_profile('Anh Minh (Nhà hảo tâm)', '0909888777');
    ASSERT v_res->>'full_name' = 'Anh Minh (Nhà hảo tâm)', 'Donor full_name should update';
    ASSERT v_res->>'phone' = '0909888777', 'Donor phone should update';
    ASSERT v_res->>'role' = 'donor', 'Donor role must remain donor';

    RAISE NOTICE 'PASS: 2. Donor update_my_profile verified';
END $$;

-- ============================================================================
-- 3. Plan 7: save_commitment idempotency & role/phone guards
-- ============================================================================
-- Caregiver cannot submit commitment
SELECT set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111111', true);
DO $$
BEGIN
    BEGIN
        PERFORM public.save_commitment('c2', 5, 'Theo đợt', true, 'req-caregiver-fail');
        RAISE EXCEPTION 'Expected caregiver save_commitment to fail';
    EXCEPTION WHEN insufficient_privilege THEN
        NULL;
    END;
    RAISE NOTICE 'PASS: 3a. Non-donor blocked from save_commitment';
END $$;

-- Donor submits with request_id and retries with same request_id
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444444', true);
DO $$
DECLARE
    v_first JSONB;
    v_retry JSONB;
    v_pledged_before INTEGER;
    v_pledged_after INTEGER;
    v_confirmed_before INTEGER;
    v_confirmed_after INTEGER;
BEGIN
    SELECT pledged_supply, confirmed_supply
    INTO v_pledged_before, v_confirmed_before
    FROM public.campaigns
    WHERE id = 'c2';

    v_first := public.save_commitment('c2', 12, 'Theo đợt', true, 'req-duy-001');
    ASSERT (v_first->>'idempotent')::BOOLEAN IS FALSE, 'First call must not be idempotent';
    ASSERT v_first->>'status' = 'PENDING', 'New commitment must start as PENDING';
    ASSERT (v_first->>'confirmed_quantity')::INTEGER = 0, 'New commitment confirmed_quantity must be 0';

    v_retry := public.save_commitment('c2', 12, 'Theo đợt', true, 'req-duy-001');
    ASSERT (v_retry->>'idempotent')::BOOLEAN IS TRUE, 'Retry with same request_id must be idempotent';
    ASSERT v_retry->>'id' = v_first->>'id', 'Retry must return the same commitment id';

    SELECT pledged_supply, confirmed_supply
    INTO v_pledged_after, v_confirmed_after
    FROM public.campaigns
    WHERE id = 'c2';

    ASSERT v_pledged_after = v_pledged_before + 12,
        format('pledged_supply should increase once by 12 (expected %s, got %s)', v_pledged_before + 12, v_pledged_after);
    ASSERT v_confirmed_after = v_confirmed_before,
        'confirmed_supply must not change on PENDING commitment';

    -- Submit a second commitment to test rejection later
    PERFORM public.save_commitment('c2', 8, 'Mong muốn theo tuần', true, 'req-duy-002');

    RAISE NOTICE 'PASS: 3b. save_commitment idempotency & pledged_supply verified';
END $$;

-- ============================================================================
-- 4. Plan 7: review_commitment (partial confirm, idempotent retry, conflict, reject)
-- ============================================================================
-- Donor cannot review commitments
DO $$
DECLARE
    v_cid UUID;
BEGIN
    SELECT id INTO v_cid FROM public.commitments WHERE request_id = 'req-duy-001';
    BEGIN
        PERFORM public.review_commitment(v_cid, 'CONFIRM', 12, '', NULL);
        RAISE EXCEPTION 'Expected donor review_commitment to fail';
    EXCEPTION WHEN insufficient_privilege THEN
        NULL;
    END;
    RAISE NOTICE 'PASS: 4a. Non-coordinator blocked from review_commitment';
END $$;

-- Switch to Coordinator (22222222-...)
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222222', true);
DO $$
DECLARE
    v_cid1 UUID;
    v_cid2 UUID;
    v_stale_ts TIMESTAMPTZ;
    v_res JSONB;
    v_retry JSONB;
    v_summary JSONB;
BEGIN
    SELECT id, updated_at INTO v_cid1, v_stale_ts
    FROM public.commitments
    WHERE request_id = 'req-duy-001';

    SELECT id INTO v_cid2
    FROM public.commitments
    WHERE request_id = 'req-duy-002';

    -- Partial confirmation: 7 out of 12
    v_res := public.review_commitment(v_cid1, 'CONFIRM', 7, 'Xac nhan 7 suat phu hop lich bep', v_stale_ts);
    ASSERT (v_res->>'idempotent')::BOOLEAN IS FALSE, 'First review must not be idempotent';
    ASSERT v_res->>'status' = 'PARTIALLY_CONFIRMED', 'Status must be PARTIALLY_CONFIRMED';
    ASSERT (v_res->>'confirmed_quantity')::INTEGER = 7, 'confirmed_quantity must be 7';
    ASSERT (v_res->>'campaign_self_prepared_supply')::INTEGER = 30, 'self_prepared_supply must remain 30';
    ASSERT (v_res->>'campaign_confirmed_supply')::INTEGER = 37, 'confirmed_supply must become 30 + 7 = 37';

    -- Idempotent retry with identical target result
    v_retry := public.review_commitment(v_cid1, 'CONFIRM', 7, 'Xac nhan 7 suat phu hop lich bep', v_stale_ts);
    ASSERT (v_retry->>'idempotent')::BOOLEAN IS TRUE, 'Identical review retry must be idempotent';

    -- Optimistic lock conflict: stale timestamp with different quantity
    BEGIN
        PERFORM public.review_commitment(v_cid1, 'CONFIRM', 10, 'Tang len 10', v_stale_ts);
        RAISE EXCEPTION 'Expected stale updated_at to raise serialization_failure';
    EXCEPTION WHEN serialization_failure THEN
        NULL;
    END;

    -- Reject without reason must fail
    BEGIN
        PERFORM public.review_commitment(v_cid2, 'REJECT', NULL, '   ', NULL);
        RAISE EXCEPTION 'Expected REJECT without reason to fail';
    EXCEPTION WHEN invalid_parameter_value THEN
        NULL;
    END;

    -- Reject with reason succeeds and removes 8 from pledged_supply
    v_res := public.review_commitment(v_cid2, 'REJECT', NULL, 'Vuot suc chua kho lanh', NULL);
    ASSERT v_res->>'status' = 'REJECTED', 'Status must be REJECTED';
    ASSERT (v_res->>'confirmed_quantity')::INTEGER = 0, 'Rejected commitment confirmed_quantity must be 0';
    -- Seed c2 had 10 (PENDING) + 12 (PARTIALLY_CONFIRMED) = 22 active pledged; 8 rejected excluded
    ASSERT (v_res->>'campaign_pledged_supply')::INTEGER = 22,
        format('Expected pledged_supply = 22, got %s', v_res->>'campaign_pledged_supply');
    ASSERT (v_res->>'campaign_confirmed_supply')::INTEGER = 37,
        'confirmed_supply must stay 37 after rejecting PENDING commitment';

    -- Update self_prepared_supply separately without overwriting confirmed commitments (+7)
    v_res := public.update_campaign_self_supply('c2', 25, 30, 'Tu chuan bi 25 suat');
    ASSERT (v_res->>'self_prepared_supply')::INTEGER = 25, 'self_prepared_supply must be 25';
    ASSERT (v_res->>'confirmed_from_commitments')::INTEGER = 7, 'confirmed_from_commitments must stay 7';
    ASSERT (v_res->>'confirmed_supply')::INTEGER = 32, 'confirmed_supply must be 25 + 7 = 32';

    -- Verify campaign_summary includes separated breakdown
    v_summary := public.campaign_summary('c2');
    ASSERT (v_summary->>'self_prepared')::INTEGER = 25, 'summary.self_prepared must be 25';
    ASSERT (v_summary->>'confirmed_from_commitments')::INTEGER = 7, 'summary.confirmed_from_commitments must be 7';
    ASSERT (v_summary->>'confirmed')::INTEGER = 32, 'summary.confirmed must be 32';
    ASSERT (v_summary->>'pledged')::INTEGER = 22, 'summary.pledged must be 22';

    RAISE NOTICE 'PASS: 4b. review_commitment, conflict guard, self_prepared_supply & summary verified';
END $$;

ROLLBACK;