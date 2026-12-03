ALTER TABLE public.campaigns
    ADD COLUMN contact_name TEXT,
    ADD COLUMN contact_details TEXT;

CREATE FUNCTION public.validate_campaign_schedule(
    p_times TIMESTAMPTZ[], p_location TEXT, p_contact_name TEXT, p_contact_details TEXT
) RETURNS void LANGUAGE plpgsql SET search_path = '' AS $$
BEGIN
    IF nullif(btrim(p_location), '') IS NULL OR nullif(btrim(p_contact_name), '') IS NULL
        OR nullif(btrim(p_contact_details), '') IS NULL THEN
        RAISE EXCEPTION 'Cần nhập điểm phát, tên đầu mối và thông tin liên hệ.';
    END IF;
    IF array_position(p_times, NULL) IS NOT NULL
        OR EXISTS (SELECT 1 FROM unnest(p_times) AS t(instant) WHERE NOT isfinite(t.instant))
        OR p_times[1] > p_times[2] OR p_times[2] > p_times[3] OR p_times[3] > p_times[4]
        OR p_times[4] > p_times[5] OR p_times[5] > p_times[6] OR p_times[6] >= p_times[7] THEN
        RAISE EXCEPTION 'Các mốc phải theo thứ tự từ hạn nhận hồ sơ đến kết thúc phát.';
    END IF;
    IF p_times[1] <= clock_timestamp() THEN
        RAISE EXCEPTION 'Hạn nhận hồ sơ phải còn ở tương lai.';
    END IF;
END;
$$;

CREATE FUNCTION public.campaign_pickup_label(p_start TIMESTAMPTZ, p_end TIMESTAMPTZ)
RETURNS TEXT LANGUAGE sql STABLE SET search_path = '' AS $$
    SELECT to_char(p_start AT TIME ZONE 'Asia/Ho_Chi_Minh', 'HH24:MI') || ' – ' ||
        to_char(p_end AT TIME ZONE 'Asia/Ho_Chi_Minh',
            CASE WHEN (p_start AT TIME ZONE 'Asia/Ho_Chi_Minh')::date =
                (p_end AT TIME ZONE 'Asia/Ho_Chi_Minh')::date THEN 'HH24:MI'
                ELSE 'HH24:MI DD/MM/YYYY' END);
$$;

CREATE FUNCTION public.create_campaign_with_schedule(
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
    IF EXISTS (SELECT 1 FROM public.profiles WHERE id = p_volunteer_id AND role = 'volunteer') THEN
        PERFORM public.assign_campaign_volunteer(v_id, p_volunteer_id);
    END IF;
    RETURN jsonb_build_object('id', v_id);
END;
$$;

CREATE FUNCTION public.update_campaign_schedule(
    p_campaign_id TEXT, p_expected_updated_at TIMESTAMPTZ,
    p_location TEXT, p_contact_name TEXT, p_contact_details TEXT,
    p_registration_closes_at TIMESTAMPTZ, p_completion_closes_at TIMESTAMPTZ,
    p_allocation_at TIMESTAMPTZ, p_cancellation_closes_at TIMESTAMPTZ,
    p_reallocation_closes_at TIMESTAMPTZ, p_pickup_starts_at TIMESTAMPTZ, p_pickup_ends_at TIMESTAMPTZ
) RETURNS JSONB LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    campaign public.campaigns;
BEGIN
    IF public.can_manage_campaign(p_campaign_id) IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'Bạn không có quyền sửa lịch đợt này.' USING ERRCODE = '42501';
    END IF;
    campaign := public.lock_campaign(p_campaign_id);
    IF campaign.allocated_at IS NOT NULL OR campaign.registration_closes_at <= clock_timestamp() THEN
        RAISE EXCEPTION 'Chỉ sửa lịch trước hạn nhận hồ sơ và trước khi phân bổ.';
    END IF;
    PERFORM public.validate_campaign_schedule(ARRAY[p_registration_closes_at, p_completion_closes_at,
        p_allocation_at, p_cancellation_closes_at, p_reallocation_closes_at, p_pickup_starts_at, p_pickup_ends_at],
        p_location, p_contact_name, p_contact_details);
    IF ROW(campaign.location, campaign.contact_name, campaign.contact_details, campaign.registration_closes_at,
        campaign.completion_closes_at, campaign.allocation_at, campaign.cancellation_closes_at,
        campaign.reallocation_closes_at, campaign.pickup_starts_at, campaign.pickup_ends_at)
        IS NOT DISTINCT FROM ROW(btrim(p_location), btrim(p_contact_name), btrim(p_contact_details),
        p_registration_closes_at, p_completion_closes_at, p_allocation_at, p_cancellation_closes_at,
        p_reallocation_closes_at, p_pickup_starts_at, p_pickup_ends_at) THEN
        RETURN jsonb_build_object('id', campaign.id, 'updated_at', campaign.updated_at);
    END IF;
    IF campaign.updated_at IS DISTINCT FROM p_expected_updated_at THEN
        RAISE EXCEPTION 'Đợt đã được cập nhật ở phiên khác. Hãy tải lại lịch rồi sửa tiếp.' USING ERRCODE = '40001';
    END IF;
    UPDATE public.campaigns SET
        location = btrim(p_location), contact_name = btrim(p_contact_name), contact_details = btrim(p_contact_details),
        registration_closes_at = p_registration_closes_at, completion_closes_at = p_completion_closes_at,
        allocation_at = p_allocation_at, cancellation_closes_at = p_cancellation_closes_at,
        reallocation_closes_at = p_reallocation_closes_at, pickup_starts_at = p_pickup_starts_at,
        pickup_ends_at = p_pickup_ends_at, event_date = (p_pickup_starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date,
        pickup_time = public.campaign_pickup_label(p_pickup_starts_at, p_pickup_ends_at),
        deadline = to_char(p_registration_closes_at AT TIME ZONE 'Asia/Ho_Chi_Minh', 'HH24:MI DD/MM/YYYY'),
        updated_at = clock_timestamp()
    WHERE id = campaign.id RETURNING * INTO campaign;
    RETURN jsonb_build_object('id', campaign.id, 'updated_at', campaign.updated_at);
END;
$$;

REVOKE ALL ON FUNCTION public.validate_campaign_schedule(TIMESTAMPTZ[], TEXT, TEXT, TEXT),
    public.campaign_pickup_label(TIMESTAMPTZ, TIMESTAMPTZ),
    public.create_campaign_with_schedule(TEXT, TEXT, TEXT, INTEGER, UUID, TEXT, TEXT, TEXT,
        TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ),
    public.update_campaign_schedule(TEXT, TIMESTAMPTZ, TEXT, TEXT, TEXT,
        TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ)
    FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.create_campaign_with_schedule(TEXT, TEXT, TEXT, INTEGER, UUID, TEXT, TEXT, TEXT,
        TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ),
    public.update_campaign_schedule(TEXT, TIMESTAMPTZ, TEXT, TEXT, TEXT,
        TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ, TIMESTAMPTZ)
    TO authenticated;
