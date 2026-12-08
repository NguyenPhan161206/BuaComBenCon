CREATE FUNCTION public.campaign_volunteer_choices()
RETURNS JSONB LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = '' AS $$
BEGIN
    IF public.current_user_role() IS DISTINCT FROM 'coordinator' THEN
        RAISE EXCEPTION 'Bạn không có quyền xem danh sách tình nguyện viên.' USING ERRCODE = '42501';
    END IF;
    RETURN jsonb_build_object('volunteers', coalesce((
        SELECT jsonb_agg(jsonb_build_object('id', p.id, 'name', p.full_name) ORDER BY p.full_name, p.id)
        FROM public.profiles p WHERE p.role = 'volunteer'
    ), '[]'::jsonb));
END;
$$;

CREATE OR REPLACE FUNCTION public.create_campaign_with_schedule(
    p_title TEXT, p_meal TEXT, p_rules TEXT, p_confirmed INTEGER, p_volunteer_id UUID,
    p_location TEXT, p_contact_name TEXT, p_contact_details TEXT,
    p_registration_closes_at TIMESTAMPTZ, p_completion_closes_at TIMESTAMPTZ,
    p_allocation_at TIMESTAMPTZ, p_cancellation_closes_at TIMESTAMPTZ,
    p_reallocation_closes_at TIMESTAMPTZ, p_pickup_starts_at TIMESTAMPTZ, p_pickup_ends_at TIMESTAMPTZ
) RETURNS JSONB LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    v_id TEXT := gen_random_uuid()::text;
BEGIN
    IF public.current_user_role() IS DISTINCT FROM 'coordinator' THEN
        RAISE EXCEPTION 'Bạn không có quyền tạo đợt.' USING ERRCODE = '42501';
    END IF;
    IF nullif(btrim(p_title), '') IS NULL OR nullif(btrim(p_meal), '') IS NULL
        OR nullif(btrim(p_rules), '') IS NULL OR p_confirmed IS NULL OR p_confirmed NOT BETWEEN 1 AND 1000 THEN
        RAISE EXCEPTION 'Cần nhập tên đợt, loại bữa, tiêu chí và số suất từ 1 đến 1000.';
    END IF;
    PERFORM public.validate_campaign_schedule(ARRAY[p_registration_closes_at, p_completion_closes_at,
        p_allocation_at, p_cancellation_closes_at, p_reallocation_closes_at, p_pickup_starts_at, p_pickup_ends_at],
        p_location, p_contact_name, p_contact_details);
    INSERT INTO public.campaigns (id, coordinator_id, title, meal, event_date, pickup_time, location,
        contact_name, contact_details, deadline, rules, confirmed_supply, registration_closes_at,
        completion_closes_at, allocation_at, cancellation_closes_at, reallocation_closes_at,
        pickup_starts_at, pickup_ends_at)
    VALUES (v_id, auth.uid(), btrim(p_title), btrim(p_meal),
        (p_pickup_starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date,
        public.campaign_pickup_label(p_pickup_starts_at, p_pickup_ends_at), btrim(p_location),
        btrim(p_contact_name), btrim(p_contact_details),
        to_char(p_registration_closes_at AT TIME ZONE 'Asia/Ho_Chi_Minh', 'HH24:MI DD/MM/YYYY'),
        btrim(p_rules), p_confirmed, p_registration_closes_at, p_completion_closes_at, p_allocation_at,
        p_cancellation_closes_at, p_reallocation_closes_at, p_pickup_starts_at, p_pickup_ends_at);
    IF p_volunteer_id IS NOT NULL THEN
        PERFORM public.assign_campaign_volunteer(v_id, p_volunteer_id);
    END IF;
    RETURN jsonb_build_object('id', v_id);
END;
$$;

CREATE FUNCTION public.find_desk_appointments(p_campaign_id TEXT, p_query TEXT)
RETURNS JSONB LANGUAGE plpgsql STABLE SET search_path = '' AS $$
DECLARE
    v_query TEXT := regexp_replace(btrim(p_query), '[[:space:]]+', ' ', 'g');
BEGIN
    IF public.can_manage_campaign(p_campaign_id) IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'Bạn không có quyền tra hồ sơ tại bàn cho đợt này.' USING ERRCODE = '42501';
    END IF;
    IF v_query IS NULL OR char_length(v_query) NOT BETWEEN 1 AND 120 THEN
        RAISE EXCEPTION 'Nhập mã hẹn hoặc họ tên hợp lệ.';
    END IF;
    RETURN jsonb_build_object('appointments', coalesce((
        SELECT jsonb_agg(jsonb_build_object('registration', to_jsonb(r), 'ticket', to_jsonb(t))
            ORDER BY r.queue_number, r.id)
        FROM public.registrations r LEFT JOIN public.tickets t ON t.registration_id = r.id
        WHERE r.campaign_id = p_campaign_id AND r.contact_method = 'DESK_PICKUP'
            AND (r.appointment_code = upper(v_query) OR lower(r.recipient_name) = lower(v_query))
    ), '[]'::jsonb));
END;
$$;

REVOKE ALL ON FUNCTION public.campaign_volunteer_choices(), public.find_desk_appointments(TEXT, TEXT)
    FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.campaign_volunteer_choices(), public.find_desk_appointments(TEXT, TEXT)
    TO authenticated;
