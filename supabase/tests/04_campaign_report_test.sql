-- Run after migrations and local seed. Fixtures and test mutations are rolled back.
BEGIN;
SET LOCAL plpgsql.check_asserts = on;

INSERT INTO account_provisioning.issuances (id, email, full_name, role, issued_by, expires_at) VALUES
    ('11111111-1111-1111-1111-111111111112', 'qa-report-caregiver@example.test', 'Gia đình QA', 'caregiver', '22222222-2222-2222-2222-222222222222', now() + interval '1 hour'),
    ('22222222-2222-2222-2222-222222222223', 'qa-report-coordinator@example.test', 'Điều phối QA', 'coordinator', '22222222-2222-2222-2222-222222222222', now() + interval '1 hour'),
    ('44444444-4444-4444-4444-444444444445', 'qa-report-donor@example.test', 'Nhà hảo tâm QA', 'donor', '22222222-2222-2222-2222-222222222222', now() + interval '1 hour');
INSERT INTO auth.users (id, email) VALUES
    ('11111111-1111-1111-1111-111111111112', 'qa-report-caregiver@example.test'),
    ('22222222-2222-2222-2222-222222222223', 'qa-report-coordinator@example.test'),
    ('44444444-4444-4444-4444-444444444445', 'qa-report-donor@example.test');
UPDATE public.registrations SET user_id = '11111111-1111-1111-1111-111111111112' WHERE id = 'R0029';
UPDATE public.registrations SET status = 'PENDING' WHERE id = 'R0030';
INSERT INTO public.commitments (campaign_id, donor_id, donor_name, donor_phone, quantity)
VALUES ('c1', '44444444-4444-4444-4444-444444444444', 'QA donor', '0900000003', 40);

CREATE FUNCTION pg_temp.public_report(p_campaign TEXT)
RETURNS JSONB LANGUAGE sql STABLE AS $$
    SELECT entry FROM jsonb_array_elements(public.list_published_campaign_reports()->'reports') entry
    WHERE entry->>'campaign_id' = p_campaign;
$$;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222222', true);
DO $$
BEGIN
    ASSERT NOT (public.preview_campaign_report('c1')->>'can_close')::BOOLEAN;
    BEGIN
        PERFORM public.close_campaign('c1', 'QA', '');
        RAISE EXCEPTION 'Closed too early' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM LIKE 'Chỉ đóng%';
    END;
    BEGIN
        PERFORM public.close_campaign('c0', 'QA', '');
        RAISE EXCEPTION 'Closed legacy event' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM LIKE 'Chỉ đóng%';
    END;
    BEGIN
        PERFORM public.publish_campaign_report('c1', 1);
        RAISE EXCEPTION 'Published before close' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM = 'Đợt chưa có bản chốt.';
    END;
END;
$$;

SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333333', true);
DO $$
BEGIN
    ASSERT NOT (public.verify_ticket('https://example.test/', 'c1')->>'valid')::BOOLEAN;
    ASSERT NOT (public.verify_ticket('BC0013', 'c2')->>'valid')::BOOLEAN;
    ASSERT (public.verify_ticket('BC0013', 'c1')->>'valid')::BOOLEAN;
    ASSERT (public.campaign_summary('c1')->>'received')::INTEGER = 12;
    PERFORM public.confirm_handover('BC0013', 'c1', 'QR_SCAN');
    ASSERT (public.confirm_handover('BC0013', 'c1', 'QR_SCAN')->>'already_recorded')::BOOLEAN;
    ASSERT NOT (public.verify_ticket('BC0013', 'c1')->>'valid')::BOOLEAN;
    PERFORM public.confirm_handover('BC0014', 'c1', 'SHORT_CODE');
    FOR number IN 15..28 LOOP
        PERFORM public.confirm_handover('BC' || lpad(number::TEXT, 4, '0'), 'c1', 'SHORT_CODE');
    END LOOP;
END;
$$;

RESET ROLE;
DO $$
BEGIN
    ASSERT (SELECT verification_method = 'QR_SCAN' FROM public.handovers WHERE registration_id = 'R0013');
    ASSERT (SELECT verification_method = 'SHORT_CODE' FROM public.handovers WHERE registration_id = 'R0014');
    ASSERT (SELECT count(*) = 28 FROM public.handovers WHERE campaign_id = 'c1');
END;
$$;
UPDATE public.campaigns SET pickup_ends_at = clock_timestamp() - interval '1 second' WHERE id = 'c1';

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222223', true);
DO $$
BEGIN
    BEGIN
        PERFORM public.close_campaign('c1', 'QA', '');
        RAISE EXCEPTION 'Non-owner closed' USING ERRCODE = 'XX000';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
END;
$$;

SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222222', true);
DO $$
DECLARE
    report JSONB;
    first JSONB;
BEGIN
    BEGIN
        PERFORM public.close_campaign('c1', '', '');
        RAISE EXCEPTION 'Closed without disposition' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM = 'Cần ghi cách xử lý số suất chưa trao.';
    END;
    ASSERT (SELECT status = 'ALLOCATED' FROM public.registrations WHERE id = 'R0029');
    ASSERT (SELECT NOT is_revoked FROM public.tickets WHERE registration_id = 'R0029');
    report := public.close_campaign('c1', 'Nội bộ 1', 'Công khai 1');
    ASSERT report = public.close_campaign('c1', 'Gửi lại', '');
    first := report->'versions'->0;
    ASSERT first @> '{"version":1,"pledged":40,"confirmed":30,"prepared":30,"received":28,"remaining":2,"not_collected":1}';
    ASSERT (SELECT closed_at IS NOT NULL AND is_archived AND NOT is_registration_open FROM public.campaigns WHERE id = 'c1');
    ASSERT (SELECT status = 'NOT_COLLECTED' FROM public.registrations WHERE id = 'R0029');
    ASSERT (SELECT count(*) = 6 FROM public.registrations WHERE campaign_id = 'c1' AND status = 'EXPIRED');
    ASSERT (SELECT is_revoked AND NOT is_used FROM public.tickets WHERE registration_id = 'R0029');
    ASSERT (SELECT NOT is_revoked AND is_used FROM public.tickets WHERE registration_id = 'R0013');
    BEGIN
        PERFORM public.update_campaign_self_supply('c1', 30, 29);
        RAISE EXCEPTION 'Updated closed source' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM LIKE 'Đợt hỗ trợ không tồn tại hoặc đã kết thúc%';
    END;
    BEGIN
        PERFORM public.assign_campaign_volunteer('c1', '33333333-3333-3333-3333-333333333333');
        RAISE EXCEPTION 'Assigned to closed event' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM LIKE 'Đợt hỗ trợ không tồn tại hoặc đã kết thúc%';
    END;
END;
$$;

SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333333', true);
DO $$
BEGIN
    ASSERT NOT EXISTS (SELECT FROM public.campaigns WHERE id = 'c1');
    ASSERT (public.confirm_handover('BC0013', 'c1', 'QR_SCAN')->>'already_recorded')::BOOLEAN;
    ASSERT NOT (public.verify_ticket('BC0029', 'c1')->>'valid')::BOOLEAN;
    BEGIN
        PERFORM public.confirm_handover('BC0029', 'c1', 'QR_SCAN');
        RAISE EXCEPTION 'Recorded after close' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM = 'Mã đã dùng hoặc đã mất hiệu lực.';
    END;
END;
$$;

SELECT set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111112', true);
DO $$
BEGIN
    ASSERT (SELECT status = 'NOT_COLLECTED' FROM public.registrations WHERE id = 'R0029');
    ASSERT NOT EXISTS (SELECT FROM public.campaigns WHERE id = 'c1');
    ASSERT (public.my_closed_campaign_metadata()->'campaigns'->0) ? 'title';
    ASSERT NOT ((public.my_closed_campaign_metadata()->'campaigns'->0) ? 'prepared_supply');
    ASSERT pg_temp.public_report('c1') IS NULL;
    BEGIN
        PERFORM public.campaign_summary('c1');
        RAISE EXCEPTION 'Leaked closed numbers' USING ERRCODE = 'XX000';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
END;
$$;

SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444444', true);
DO $$
BEGIN
    ASSERT pg_temp.public_report('c1') IS NULL;
    ASSERT pg_temp.public_report('c0') @> '{"historical":true,"pledged":40,"confirmed":30,"prepared":30,"received":28,"remaining":2,"not_collected":null}';
    ASSERT public.my_closed_campaign_metadata()->'campaigns'->0->>'id' = 'c1';
    BEGIN
        PERFORM public.get_campaign_report('c1');
        RAISE EXCEPTION 'Donor could read private report' USING ERRCODE = 'XX000';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
    BEGIN
        PERFORM 1 FROM public.campaign_report_versions;
        RAISE EXCEPTION 'Donor could read version table' USING ERRCODE = 'XX000';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
END;
$$;

SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222222', true);
DO $$
DECLARE
    published JSONB;
    edited JSONB;
    request UUID := gen_random_uuid();
    noop_request UUID := gen_random_uuid();
BEGIN
    published := public.publish_campaign_report('c1', 1);
    ASSERT published = public.publish_campaign_report('c1', 1);
    ASSERT (published->>'published_version')::INTEGER = 1;
    BEGIN
        PERFORM public.revise_campaign_report('c1', 'NOTES', 'Nội bộ 2', 'Công khai 2', '', 1, request);
        RAISE EXCEPTION 'Revised without reason' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM LIKE 'Chọn loại điều chỉnh%';
    END;
    edited := public.revise_campaign_report('c1', 'NOTES', 'Nội bộ 2', 'Công khai 2', 'Sửa cách diễn đạt', 1, request);
    ASSERT edited = '{"version":2,"changed":true}'::JSONB;
    ASSERT edited = public.revise_campaign_report('c1', 'NOTES', 'Nội bộ 2', 'Công khai 2', 'Sửa cách diễn đạt', 1, request);
    BEGIN
        PERFORM public.revise_campaign_report('c1', 'NOTES', 'Khác', 'Công khai 2', 'Sửa cách diễn đạt', 1, request);
        RAISE EXCEPTION 'Changed retry accepted' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM = 'Mã yêu cầu đã dùng cho nội dung khác.';
    END;
    BEGIN
        PERFORM public.revise_campaign_report('c1', 'NOTES', 'Khác', 'Công khai 2', 'Cạnh tranh', 1, gen_random_uuid());
        RAISE EXCEPTION 'Stale revision accepted' USING ERRCODE = 'XX000';
    EXCEPTION WHEN serialization_failure THEN NULL;
    END;
    BEGIN
        PERFORM public.publish_campaign_report('c1', 1);
        RAISE EXCEPTION 'Stale publish accepted' USING ERRCODE = 'XX000';
    EXCEPTION WHEN serialization_failure THEN NULL;
    END;
    ASSERT public.revise_campaign_report('c1', 'NOTES', 'Nội bộ 2', 'Công khai 2', 'Giữ nguyên', 2, noop_request)
        = '{"version":2,"changed":false}'::JSONB;
    ASSERT public.revise_campaign_report('c1', 'NOTES', 'Nội bộ 2', 'Công khai 2', 'Giữ nguyên', 2, noop_request)
        = '{"version":2,"changed":false}'::JSONB;
    BEGIN
        PERFORM public.revise_campaign_report('c1', 'NOTES', 'Khác', 'Công khai 2', 'Giữ nguyên', 2, noop_request);
        RAISE EXCEPTION 'Changed no-op retry accepted' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM = 'Mã yêu cầu đã dùng cho nội dung khác.';
    END;
END;
$$;

SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444445', true);
DO $$
DECLARE
    report JSONB := pg_temp.public_report('c1');
BEGIN
    ASSERT report @> '{"version":1,"public_note":"Công khai 1","remaining":2,"not_collected":1}';
    ASSERT NOT (report ?| ARRAY['disposition_note', 'reason', 'created_by', 'phone', 'tickets']);
    ASSERT public.my_closed_campaign_metadata()->'campaigns' = '[]'::JSONB;
    BEGIN
        PERFORM public.revise_campaign_report('c1', 'NOTES', 'Khác', '', 'Sai vai trò', 2, gen_random_uuid());
        RAISE EXCEPTION 'Donor revised report' USING ERRCODE = 'XX000';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
END;
$$;

RESET ROLE;
UPDATE public.registrations SET status = 'PENDING' WHERE id = 'R0030';
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222222', true);
DO $$
BEGIN
    BEGIN
        PERFORM public.preview_campaign_report('c1');
        RAISE EXCEPTION 'Closed report accepted an unfinished registration' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM LIKE 'Nguồn đối chiếu không khớp%';
    END;
END;
$$;
RESET ROLE;
UPDATE public.registrations SET status = 'EXPIRED' WHERE id = 'R0030';

UPDATE public.campaigns SET prepared_supply = 27 WHERE id = 'c1';
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222222', true);
DO $$
BEGIN
    BEGIN
        PERFORM public.revise_campaign_report('c1', 'RECALCULATE', NULL, NULL, 'Dữ liệu sai', 2, gen_random_uuid());
        RAISE EXCEPTION 'Invalid totals accepted' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM LIKE 'Nguồn đối chiếu không khớp%';
    END;
    ASSERT (public.get_campaign_report('c1')->>'current_version')::INTEGER = 2;
END;
$$;

RESET ROLE;
UPDATE public.campaigns SET prepared_supply = 29 WHERE id = 'c1';
SET LOCAL ROLE authenticated;
DO $$
DECLARE
    report JSONB;
BEGIN
    ASSERT public.preview_campaign_report('c1') @> '{"prepared":29,"received":28,"remaining":1,"not_collected":1}';
    BEGIN
        PERFORM public.revise_campaign_report('c1', 'RECALCULATE', NULL, NULL, 'Đối chiếu lại nguồn', 2,
            gen_random_uuid(), '{"pledged":40,"confirmed":30,"prepared":30,"received":28,"remaining":2,"not_collected":1}');
        RAISE EXCEPTION 'Stale source preview accepted' USING ERRCODE = 'XX000';
    EXCEPTION WHEN serialization_failure THEN NULL;
    END;
    ASSERT public.revise_campaign_report('c1', 'RECALCULATE', NULL, NULL, 'Đối chiếu lại nguồn', 2,
            gen_random_uuid(), '{"pledged":40,"confirmed":30,"prepared":29,"received":28,"remaining":1,"not_collected":1}')
        = '{"version":3,"changed":true}'::JSONB;
    report := public.publish_campaign_report('c1', 3);
    ASSERT report->'versions'->0 @> '{"previous_version":2,"prepared":29,"remaining":1,"reason":"Đối chiếu lại nguồn"}';
    ASSERT report->'versions'->1 @> '{"previous_version":1,"prepared":30,"remaining":2,"public_note":"Công khai 2"}';
    ASSERT report->'versions'->2 @> '{"version":1,"disposition_note":"Nội bộ 1","public_note":"Công khai 1"}';
END;
$$;

SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444444', true);
DO $$
BEGIN
    ASSERT pg_temp.public_report('c1') @> '{"version":3,"public_note":"Công khai 2","remaining":1}';
END;
$$;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444445', true);
DO $$
BEGIN
    ASSERT pg_temp.public_report('c1') @> '{"version":3,"public_note":"Công khai 2","remaining":1}';
END;
$$;

RESET ROLE;
DO $$
BEGIN
    ASSERT (SELECT count(*) = 28 FROM public.handovers WHERE campaign_id = 'c1');
    ASSERT (SELECT count(*) = 2 FROM public.audit_logs WHERE entity_name = 'campaign_reports' AND action = 'PUBLISH' AND entity_id = 'c1');
    RAISE NOTICE 'PASS: QR and short code, close and replay, closed RLS, publication and report revisions';
END;
$$;
ROLLBACK;
