-- Migration: Assign Volunteer to Campaign
-- Allows coordinators to assign volunteers to support food distribution for a campaign.

CREATE OR REPLACE FUNCTION public.assign_campaign_volunteer(
    p_campaign_id TEXT,
    p_volunteer_id UUID
) RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
    IF public.can_manage_campaign(p_campaign_id) IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'Bạn không có quyền phân công tình nguyện viên cho đợt này.' USING ERRCODE = '42501';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM public.profiles WHERE id = p_volunteer_id AND role = 'volunteer') THEN
        RAISE EXCEPTION 'Tài khoản không phải tình nguyện viên hợp lệ.';
    END IF;
    INSERT INTO public.campaign_volunteers (campaign_id, volunteer_id)
    VALUES (p_campaign_id, p_volunteer_id)
    ON CONFLICT (campaign_id, volunteer_id) DO NOTHING;
END;
$$;

CREATE OR REPLACE FUNCTION public.create_campaign(
    p_title TEXT, p_meal TEXT, p_date DATE, p_pickup_start TIME, p_pickup_end TIME,
    p_location TEXT, p_rules TEXT, p_confirmed INTEGER,
    p_volunteer_id UUID
) RETURNS JSONB LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    campaign JSONB := public.create_campaign(p_title, p_meal, p_date, p_pickup_start,
        p_pickup_end, p_location, p_rules, p_confirmed);
BEGIN
    IF EXISTS (SELECT 1 FROM public.profiles WHERE id = p_volunteer_id AND role = 'volunteer') THEN
        PERFORM public.assign_campaign_volunteer(campaign->>'id', p_volunteer_id);
    END IF;

    RETURN campaign;
END;
$$;

REVOKE ALL ON FUNCTION public.assign_campaign_volunteer(TEXT, UUID) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.assign_campaign_volunteer(TEXT, UUID) TO authenticated;

REVOKE ALL ON FUNCTION public.create_campaign(TEXT, TEXT, DATE, TIME, TIME, TEXT, TEXT, INTEGER, UUID) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.create_campaign(TEXT, TEXT, DATE, TIME, TIME, TEXT, TEXT, INTEGER, UUID) TO authenticated;
