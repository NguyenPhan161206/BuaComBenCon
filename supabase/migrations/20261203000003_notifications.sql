CREATE TABLE public.notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    campaign_id TEXT NOT NULL REFERENCES public.campaigns(id) ON DELETE CASCADE,
    registration_id TEXT NOT NULL REFERENCES public.registrations(id) ON DELETE CASCADE,
    event_type TEXT NOT NULL CHECK (event_type IN ('APPROVED', 'REJECTED', 'ALLOCATED',
        'WAITING', 'REALLOCATED', 'CANCELLED', 'SCHEDULE_CHANGED')),
    campaign_title TEXT NOT NULL,
    schedule JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    read_at TIMESTAMPTZ
);

CREATE INDEX notifications_user_time_idx ON public.notifications (user_id, created_at DESC, id DESC);
CREATE INDEX notifications_unread_idx ON public.notifications (user_id) WHERE read_at IS NULL;

ALTER TABLE public.notifications ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.notifications FROM PUBLIC, anon, authenticated;
GRANT SELECT ON public.notifications TO authenticated;
CREATE POLICY notifications_own ON public.notifications FOR SELECT TO authenticated USING (user_id = auth.uid());

CREATE FUNCTION public.mark_notification_read(p_notification_id UUID)
RETURNS JSONB LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    v_read_at TIMESTAMPTZ;
BEGIN
    UPDATE public.notifications SET read_at = clock_timestamp()
    WHERE id = p_notification_id AND user_id = auth.uid() AND read_at IS NULL
    RETURNING read_at INTO v_read_at;
    IF NOT FOUND THEN
        SELECT read_at INTO v_read_at FROM public.notifications
        WHERE id = p_notification_id AND user_id = auth.uid();
        IF NOT FOUND THEN
            RAISE EXCEPTION 'Không tìm thấy thông báo trong tài khoản này.' USING ERRCODE = '42501';
        END IF;
    END IF;
    RETURN jsonb_build_object('read_at', v_read_at);
END;
$$;

CREATE FUNCTION public.notification_unread_count()
RETURNS JSONB LANGUAGE sql STABLE SET search_path = '' AS $$
    SELECT jsonb_build_object('count', count(*)) FROM public.notifications WHERE read_at IS NULL;
$$;

CREATE FUNCTION public.notify_registration_change()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    v_event TEXT;
BEGIN
    IF NEW.user_id IS NULL THEN RETURN NEW; END IF;

    IF NEW.status IS DISTINCT FROM OLD.status THEN
        v_event := CASE NEW.status
            WHEN 'ALLOCATED' THEN CASE WHEN OLD.status = 'WAITING' THEN 'REALLOCATED' ELSE 'ALLOCATED' END
            WHEN 'REJECTED' THEN 'REJECTED'
            WHEN 'WAITING' THEN 'WAITING'
            WHEN 'CANCELLED' THEN 'CANCELLED'
        END;
    ELSIF NEW.status = 'PENDING' AND NEW.is_approved IS TRUE AND OLD.is_approved IS DISTINCT FROM true THEN
        v_event := 'APPROVED';
    END IF;

    IF v_event IS NOT NULL THEN
        INSERT INTO public.notifications (user_id, campaign_id, registration_id, event_type, campaign_title)
        SELECT NEW.user_id, NEW.campaign_id, NEW.id, v_event, c.title
        FROM public.campaigns c WHERE c.id = NEW.campaign_id;
    END IF;
    RETURN NEW;
END;
$$;

CREATE FUNCTION public.notify_campaign_schedule_change()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
    INSERT INTO public.notifications (user_id, campaign_id, registration_id, event_type, campaign_title, schedule)
    SELECT r.user_id, NEW.id, r.id, 'SCHEDULE_CHANGED', NEW.title,
        jsonb_build_object('location', NEW.location,
            'registration_closes_at', NEW.registration_closes_at, 'completion_closes_at', NEW.completion_closes_at,
            'allocation_at', NEW.allocation_at, 'cancellation_closes_at', NEW.cancellation_closes_at,
            'reallocation_closes_at', NEW.reallocation_closes_at, 'pickup_starts_at', NEW.pickup_starts_at,
            'pickup_ends_at', NEW.pickup_ends_at)
    FROM public.registrations r
    WHERE r.campaign_id = NEW.id AND r.user_id IS NOT NULL AND r.status IN ('PENDING', 'WAITING', 'ALLOCATED');
    RETURN NEW;
END;
$$;

CREATE TRIGGER registration_result_notification AFTER UPDATE OF status, is_approved ON public.registrations
FOR EACH ROW EXECUTE FUNCTION public.notify_registration_change();

CREATE TRIGGER campaign_schedule_notification AFTER UPDATE ON public.campaigns FOR EACH ROW
WHEN (ROW(OLD.location, OLD.registration_closes_at, OLD.completion_closes_at, OLD.allocation_at,
    OLD.cancellation_closes_at, OLD.reallocation_closes_at, OLD.pickup_starts_at, OLD.pickup_ends_at)
    IS DISTINCT FROM ROW(NEW.location, NEW.registration_closes_at, NEW.completion_closes_at, NEW.allocation_at,
    NEW.cancellation_closes_at, NEW.reallocation_closes_at, NEW.pickup_starts_at, NEW.pickup_ends_at))
EXECUTE FUNCTION public.notify_campaign_schedule_change();

REVOKE ALL ON FUNCTION public.mark_notification_read(UUID), public.notification_unread_count(),
    public.notify_registration_change(), public.notify_campaign_schedule_change() FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.mark_notification_read(UUID), public.notification_unread_count() TO authenticated;
