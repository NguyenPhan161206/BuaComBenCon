-- Run after migrations and local seed. All fixtures are rolled back.
BEGIN;
SET LOCAL plpgsql.check_asserts = on;

INSERT INTO account_provisioning.issuances (id, email, full_name, role, issued_by, expires_at) VALUES
    ('11111111-1111-1111-1111-111111111112', 'qa-second-caregiver@example.test', 'Gia đình QA', 'caregiver', '22222222-2222-2222-2222-222222222222', now() + interval '1 hour'),
    ('22222222-2222-2222-2222-222222222223', 'qa-second-coordinator@example.test', 'Điều phối QA', 'coordinator', '22222222-2222-2222-2222-222222222222', now() + interval '1 hour');
INSERT INTO auth.users (id, email) VALUES
    ('11111111-1111-1111-1111-111111111112', 'qa-second-caregiver@example.test'),
    ('22222222-2222-2222-2222-222222222223', 'qa-second-coordinator@example.test');

CREATE FUNCTION pg_temp.new_campaign(offset_time INTERVAL DEFAULT interval '1 day')
RETURNS TEXT LANGUAGE sql AS $$
    SELECT public.create_campaign_with_schedule('QA follow-up', 'Trưa', 'Một suất', 1,
        '33333333-3333-3333-3333-333333333333', 'Sảnh A', 'Bàn hỗ trợ', 'Máy lẻ 101',
        now() + offset_time, now() + offset_time + interval '1 hour',
        now() + offset_time + interval '2 hours', now() + offset_time + interval '3 hours',
        now() + offset_time + interval '4 hours', now() + offset_time + interval '5 hours',
        now() + offset_time + interval '6 hours')->>'id';
$$;

CREATE FUNCTION pg_temp.move_schedule(p_campaign TEXT, p_expected TIMESTAMPTZ, p_location TEXT)
RETURNS JSONB LANGUAGE sql AS $$
    SELECT public.update_campaign_schedule(p_campaign, p_expected, p_location, 'Bàn hỗ trợ', 'Máy lẻ 102',
        now() + interval '2 days', now() + interval '2 days 1 hour', now() + interval '2 days 2 hours',
        now() + interval '2 days 3 hours', now() + interval '2 days 4 hours', now() + interval '2 days 5 hours',
        now() + interval '2 days 6 hours');
$$;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222222', true);
DO $$
DECLARE
    v_campaign TEXT := pg_temp.new_campaign();
    version TIMESTAMPTZ;
    a JSONB;
    b JSONB;
BEGIN
    ASSERT EXISTS (SELECT 1 FROM jsonb_array_elements(public.campaign_volunteer_choices()->'volunteers') v
        WHERE v->>'id' = '33333333-3333-3333-3333-333333333333' AND NOT (v ? 'phone'));
    BEGIN
        PERFORM public.create_campaign_with_schedule('QA invalid volunteer', 'Trưa', 'Một suất', 1,
            auth.uid(), 'Sảnh', 'Bàn', '101', now() + interval '2 days', now() + interval '2 days',
            now() + interval '2 days', now() + interval '2 days', now() + interval '2 days',
            now() + interval '2 days', now() + interval '3 days');
        RAISE EXCEPTION 'Invalid volunteer accepted' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM LIKE 'Tài khoản không phải tình nguyện viên%';
    END;
    ASSERT NOT EXISTS (SELECT 1 FROM public.campaigns WHERE title = 'QA invalid volunteer');
    SELECT updated_at INTO STRICT version FROM public.campaigns WHERE id = v_campaign;
    ASSERT (SELECT location = 'Sảnh A' AND contact_name = 'Bàn hỗ trợ'
        AND allocation_at = now() + interval '1 day 2 hours'
        AND event_date = (pickup_starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date
        FROM public.campaigns WHERE id = v_campaign);
    PERFORM set_config('qa.campaign', v_campaign, true);
    PERFORM set_config('qa.version', version::text, true);
    BEGIN
        PERFORM pg_temp.new_campaign(interval '-1 day');
        RAISE EXCEPTION 'Expired intake accepted' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM LIKE 'Hạn nhận hồ sơ%';
    END;
    BEGIN
        PERFORM public.create_campaign_with_schedule('QA invalid', 'Trưa', 'Một suất', 1, NULL, 'Sảnh',
            'Bàn', '101', now() + interval '2 days', now() + interval '1 day',
            now() + interval '2 days', now() + interval '2 days', now() + interval '2 days',
            now() + interval '2 days', now() + interval '3 days');
        RAISE EXCEPTION 'Invalid order accepted' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM LIKE 'Các mốc phải%';
    END;
    BEGIN
        PERFORM public.create_assisted_desk_registration(v_campaign, 'Trùng Tên', 'Sảnh A',
            false, false, gen_random_uuid());
        RAISE EXCEPTION 'Missing consent accepted' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM LIKE 'Cần tên%';
    END;

    a := public.create_assisted_desk_registration(v_campaign, 'Trùng Tên', 'Bàn 1, 10h', true, false,
        'a0000000-0000-0000-0000-000000000001');
    b := public.create_assisted_desk_registration(v_campaign, 'Trùng Tên', 'Bàn 2, 10h', true, true,
        'a0000000-0000-0000-0000-000000000002');
    ASSERT a->>'appointment_code' LIKE 'HEN-%' AND a->>'appointment_code' <> b->>'appointment_code';
    ASSERT jsonb_array_length(public.find_desk_appointments(v_campaign, '  trùng   tên ')->'appointments') = 2;
    ASSERT public.find_desk_appointments(v_campaign, lower(a->>'appointment_code'))
        #>> '{appointments,0,registration,id}' = a->>'id';
    PERFORM set_config('qa.desk', a->>'id', true);
    PERFORM set_config('qa.appointment', a->>'appointment_code', true);
    PERFORM public.complete_registration(a->>'id', '');
    ASSERT a = public.create_assisted_desk_registration(v_campaign, 'Trùng Tên', 'Bàn 1, 10h', true, false,
        'a0000000-0000-0000-0000-000000000001');
    BEGIN
        PERFORM public.create_assisted_desk_registration(v_campaign, 'Trùng Tên', 'Bàn khác', true, false,
            'a0000000-0000-0000-0000-000000000001');
        RAISE EXCEPTION 'Changed retry accepted' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM LIKE 'Mã gửi này%';
    END;
    ASSERT (SELECT count(*) = 2 FROM public.registrations r
        WHERE r.campaign_id = v_campaign AND r.phone IS NULL AND r.recipient_name = 'Trùng Tên');
END $$;

SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222223', true);
DO $$
BEGIN
    ASSERT NOT EXISTS (SELECT 1 FROM public.registrations WHERE id = current_setting('qa.desk'));
    BEGIN
        PERFORM public.find_desk_appointments(current_setting('qa.campaign'), current_setting('qa.appointment'));
        RAISE EXCEPTION 'Outside coordinator could search desk appointments' USING ERRCODE = 'XX000';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
    BEGIN
        PERFORM pg_temp.move_schedule(current_setting('qa.campaign'), current_setting('qa.version')::timestamptz, 'Sảnh X');
        RAISE EXCEPTION 'Outside coordinator could update';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
END $$;

SELECT set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111111', true);
SELECT set_config('qa.g1', public.submit_registration(current_setting('qa.campaign'), 'Hồ sơ thứ nhất', '0912345678',
    '', false, true, true)->>'id', true);
SELECT set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111112', true);
SELECT set_config('qa.g2', public.submit_registration(current_setting('qa.campaign'), 'Hồ sơ thứ hai', '0912345677',
    '', false, true, true)->>'id', true);
DO $$
BEGIN
    ASSERT NOT EXISTS (SELECT 1 FROM public.registrations WHERE id = current_setting('qa.desk'));
    BEGIN
        PERFORM public.campaign_volunteer_choices();
        RAISE EXCEPTION 'Caregiver could list volunteer choices' USING ERRCODE = 'XX000';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
    BEGIN
        PERFORM public.create_assisted_desk_registration(current_setting('qa.campaign'), 'Không có quyền', 'Bàn 1',
            true, true, gen_random_uuid());
        RAISE EXCEPTION 'Caregiver created a desk registration';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
END $$;

SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222222', true);
DO $$
DECLARE
    id TEXT := current_setting('qa.campaign');
    original TIMESTAMPTZ := current_setting('qa.version')::timestamptz;
    saved JSONB;
BEGIN
    saved := pg_temp.move_schedule(id, original, 'Sảnh B');
    ASSERT saved = pg_temp.move_schedule(id, original, 'Sảnh B');
    BEGIN
        PERFORM pg_temp.move_schedule(id, original, 'Sảnh C');
        RAISE EXCEPTION 'Stale update overwrote the schedule';
    EXCEPTION WHEN serialization_failure THEN NULL;
    END;
    PERFORM public.review_registration(current_setting('qa.g1'), true);
    PERFORM public.review_registration(current_setting('qa.g2'), true);
    PERFORM public.review_registration(current_setting('qa.desk'), true);
END $$;

-- Advance persisted timestamps to simulate the phases without waiting in real time.
RESET ROLE;
WITH phase AS (SELECT clock_timestamp() AS instant)
UPDATE public.campaigns SET registration_closes_at = instant - interval '3 hours',
    completion_closes_at = instant, allocation_at = instant,
    cancellation_closes_at = instant + interval '1 hour', reallocation_closes_at = instant + interval '2 hours',
    pickup_starts_at = instant + interval '3 hours', pickup_ends_at = instant + interval '4 hours'
FROM phase WHERE id = current_setting('qa.campaign');
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222222', true);
SELECT public.allocate_campaign_meals(current_setting('qa.campaign'));
DO $$
BEGIN
    BEGIN
        PERFORM pg_temp.move_schedule(current_setting('qa.campaign'), current_setting('qa.version')::timestamptz, 'Sảnh D');
        RAISE EXCEPTION 'Allocated schedule was editable' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM LIKE 'Chỉ sửa lịch%';
    END;
    ASSERT (public.create_assisted_desk_registration(current_setting('qa.campaign'), 'Trùng Tên', 'Bàn 1, 10h',
        true, false, 'a0000000-0000-0000-0000-000000000001')->>'id') = current_setting('qa.desk');
    BEGIN
        PERFORM public.create_assisted_desk_registration(current_setting('qa.campaign'), 'Người mới', 'Bàn 3',
            true, true, gen_random_uuid());
        RAISE EXCEPTION 'New desk registration after intake' USING ERRCODE = 'XX000';
    EXCEPTION WHEN raise_exception THEN
        ASSERT SQLERRM LIKE 'Đợt này đã đóng%';
    END;
END $$;

SELECT set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111111', true);
DO $$
DECLARE
    n UUID;
    marked JSONB;
BEGIN
    ASSERT (SELECT count(*) = 1 FROM public.notifications WHERE event_type = 'SCHEDULE_CHANGED'
        AND schedule->>'location' = 'Sảnh B' AND (schedule->>'allocation_at')::timestamptz = now() + interval '2 days 2 hours');
    ASSERT (SELECT count(*) = 1 FROM public.notifications WHERE event_type = 'APPROVED');
    ASSERT public.notification_unread_count()->>'count' = '4';
    ASSERT (SELECT count(*) = 1 FROM public.notifications WHERE event_type = 'WAITING');
    SELECT id INTO STRICT n FROM public.notifications WHERE event_type = 'APPROVED';
    marked := public.mark_notification_read(n);
    ASSERT marked = public.mark_notification_read(n);
    ASSERT public.notification_unread_count()->>'count' = '3';
    PERFORM set_config('qa.notification', n::text, true);
END $$;

SELECT set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111112', true);
DO $$
BEGIN
    ASSERT NOT EXISTS (SELECT 1 FROM public.notifications WHERE id = current_setting('qa.notification')::uuid);
    ASSERT NOT has_table_privilege('authenticated', 'public.notifications', 'INSERT,UPDATE');
    BEGIN
        PERFORM public.mark_notification_read(current_setting('qa.notification')::uuid);
        RAISE EXCEPTION 'Another account marked this notification';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
    ASSERT (SELECT count(*) = 1 FROM public.notifications WHERE event_type = 'WAITING');
    PERFORM public.cancel_registration(current_setting('qa.g2'));
    PERFORM public.cancel_registration(current_setting('qa.g2'));
    ASSERT (SELECT count(*) = 1 FROM public.notifications WHERE event_type = 'CANCELLED');
END $$;

SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222222', true);
SELECT set_config('qa.ticket', (SELECT ticket_code FROM public.tickets WHERE registration_id = current_setting('qa.desk')), true);
SELECT public.update_campaign_self_supply(current_setting('qa.campaign'), 2, 2, '');
SELECT public.reallocate_meal(current_setting('qa.campaign'));
SELECT set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111111', true);
DO $$
BEGIN
    ASSERT (SELECT count(*) = 1 FROM public.notifications WHERE event_type = 'REALLOCATED'
        AND registration_id = current_setting('qa.g1'));
    ASSERT (SELECT count(*) = 2 FROM public.notifications WHERE event_type = 'SCHEDULE_CHANGED');
END $$;
RESET ROLE;
DO $$
BEGIN
    ASSERT NOT EXISTS (SELECT 1 FROM public.notifications WHERE registration_id = current_setting('qa.desk'));
    BEGIN
        UPDATE public.registrations SET status = 'CANCELLED' WHERE id = current_setting('qa.g1');
        RAISE EXCEPTION 'Rollback fixture';
    EXCEPTION WHEN raise_exception THEN NULL;
    END;
    ASSERT NOT EXISTS (SELECT 1 FROM public.notifications WHERE registration_id = current_setting('qa.g1')
        AND event_type = 'CANCELLED');
END $$;

-- Move into the pickup window to verify the distinct desk and ticket codes.
UPDATE public.tickets SET valid_from = now() - interval '1 minute'
WHERE registration_id = current_setting('qa.desk');
UPDATE public.campaigns SET cancellation_closes_at = now(), reallocation_closes_at = now(),
    pickup_starts_at = clock_timestamp(), allocation_at = now(), completion_closes_at = now()
WHERE id = current_setting('qa.campaign');
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333333', true);
DO $$
BEGIN
    ASSERT NOT EXISTS (SELECT 1 FROM public.registrations WHERE id = current_setting('qa.desk'));
    ASSERT NOT (public.verify_ticket(current_setting('qa.appointment'), current_setting('qa.campaign'))->>'valid')::boolean;
    ASSERT (public.verify_ticket(current_setting('qa.ticket'), current_setting('qa.campaign'))->>'valid')::boolean;
    PERFORM public.confirm_handover(current_setting('qa.ticket'), current_setting('qa.campaign'));
    ASSERT (public.confirm_handover(current_setting('qa.ticket'), current_setting('qa.campaign'))->>'already_recorded')::boolean;
END $$;

SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222222', true);
DO $$
BEGIN
    ASSERT (SELECT status = 'RECEIVED' AND appointment_code = current_setting('qa.appointment')
        FROM public.registrations WHERE id = current_setting('qa.desk'));
    RAISE NOTICE 'PASS: schedule, desk intake and handover, notification isolation and replay';
END $$;

SELECT set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111112', true);
DO $$
BEGIN
    ASSERT (SELECT count(*) = 2 FROM public.notifications WHERE event_type = 'SCHEDULE_CHANGED'),
        'Cancelled registration must not receive later schedule changes';
END $$;
ROLLBACK;
