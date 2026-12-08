ALTER TABLE public.campaigns ADD COLUMN closed_at TIMESTAMPTZ,
    ADD CONSTRAINT campaigns_closed_archived CHECK (closed_at IS NULL OR is_archived AND NOT is_registration_open);

ALTER TABLE public.registrations DROP CONSTRAINT registrations_status_check,
    ADD CONSTRAINT registrations_status_check CHECK (status IN (
        'PENDING', 'REJECTED', 'ALLOCATED', 'WAITING', 'RECEIVED', 'CANCELLED', 'NOT_COLLECTED', 'EXPIRED'
    ));

CREATE TABLE public.campaign_reports (
    campaign_id TEXT PRIMARY KEY REFERENCES public.campaigns(id),
    closed_by UUID NOT NULL REFERENCES public.profiles(id),
    current_version INTEGER NOT NULL DEFAULT 1,
    published_version INTEGER,
    published_by UUID REFERENCES public.profiles(id),
    first_published_at TIMESTAMPTZ,
    published_at TIMESTAMPTZ
);

CREATE TABLE public.campaign_report_versions (
    campaign_id TEXT NOT NULL REFERENCES public.campaign_reports(campaign_id),
    version INTEGER NOT NULL CHECK (version > 0),
    previous_version INTEGER,
    pledged INTEGER NOT NULL CHECK (pledged >= 0),
    confirmed INTEGER NOT NULL CHECK (confirmed >= 0),
    prepared INTEGER NOT NULL CHECK (prepared BETWEEN 0 AND confirmed),
    received INTEGER NOT NULL CHECK (received BETWEEN 0 AND prepared),
    remaining INTEGER GENERATED ALWAYS AS (prepared - received) STORED,
    not_collected INTEGER NOT NULL CHECK (not_collected >= 0),
    disposition_note TEXT NOT NULL,
    public_note TEXT NOT NULL,
    change_type TEXT NOT NULL CHECK (change_type IN ('CLOSE', 'NOTES', 'RECALCULATE')),
    reason TEXT,
    request_id UUID,
    source TEXT NOT NULL DEFAULT 'CAMPAIGN_TOTALS_HANDOVERS_REGISTRATIONS',
    created_by UUID NOT NULL REFERENCES public.profiles(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (campaign_id, version),
    UNIQUE (campaign_id, request_id),
    FOREIGN KEY (campaign_id, previous_version) REFERENCES public.campaign_report_versions(campaign_id, version),
    CHECK (
        (version = 1 AND change_type = 'CLOSE' AND previous_version IS NULL AND reason IS NULL
            AND request_id IS NULL)
        OR (version > 1 AND change_type <> 'CLOSE' AND previous_version IS NOT NULL
            AND previous_version = version - 1 AND reason IS NOT NULL AND request_id IS NOT NULL)
    )
);

CREATE TABLE public.campaign_report_revision_requests (
    campaign_id TEXT NOT NULL,
    request_id UUID NOT NULL,
    payload JSONB NOT NULL,
    result_version INTEGER NOT NULL,
    changed BOOLEAN NOT NULL,
    PRIMARY KEY (campaign_id, request_id),
    FOREIGN KEY (campaign_id, result_version) REFERENCES public.campaign_report_versions(campaign_id, version)
);

ALTER TABLE public.campaign_reports
    ADD FOREIGN KEY (campaign_id, current_version) REFERENCES public.campaign_report_versions(campaign_id, version)
        DEFERRABLE INITIALLY DEFERRED,
    ADD FOREIGN KEY (campaign_id, published_version) REFERENCES public.campaign_report_versions(campaign_id, version),
    ADD CHECK (published_version IS NULL OR published_version <= current_version);

ALTER TABLE public.campaign_reports ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.campaign_report_versions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.campaign_report_revision_requests ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.campaign_reports, public.campaign_report_versions, public.campaign_report_revision_requests
    FROM PUBLIC, anon, authenticated;

DROP POLICY campaigns_by_role ON public.campaigns;
CREATE POLICY campaigns_by_role ON public.campaigns FOR SELECT TO authenticated USING (
    public.can_manage_campaign(id)
    OR (closed_at IS NULL AND (public.current_user_role() IN ('caregiver', 'donor') OR public.can_distribute(id)))
);

CREATE FUNCTION public.my_closed_campaign_metadata()
RETURNS JSONB LANGUAGE sql STABLE SECURITY DEFINER SET search_path = '' AS $$
    SELECT jsonb_build_object('campaigns', coalesce(jsonb_agg(jsonb_build_object(
        'id', c.id, 'title', c.title, 'meal', c.meal, 'event_date', c.event_date,
        'pickup_time', c.pickup_time, 'location', c.location
    ) ORDER BY c.event_date DESC, c.id), '[]'::jsonb))
    FROM public.campaigns c
    WHERE c.closed_at IS NOT NULL
        AND ((public.current_user_role() = 'caregiver' AND EXISTS (
            SELECT 1 FROM public.registrations r WHERE r.campaign_id = c.id AND r.user_id = auth.uid()
        )) OR (public.current_user_role() = 'donor' AND EXISTS (
            SELECT 1 FROM public.commitments d WHERE d.campaign_id = c.id AND d.donor_id = auth.uid()
        )));
$$;

-- Preserve summary for legacy reports and active distribution. Closed reports have their own read route.
ALTER FUNCTION public.campaign_summary(TEXT) RENAME TO legacy_campaign_summary;
REVOKE EXECUTE ON FUNCTION public.legacy_campaign_summary(TEXT) FROM PUBLIC, anon, authenticated;

CREATE FUNCTION public.campaign_summary(p_campaign_id TEXT)
RETURNS JSONB LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = '' AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM public.campaigns WHERE id = p_campaign_id AND closed_at IS NOT NULL) THEN
        RAISE EXCEPTION 'Đợt đã chuyển sang báo cáo có phiên bản.' USING ERRCODE = '42501';
    END IF;
    RETURN public.legacy_campaign_summary(p_campaign_id);
END;
$$;

CREATE OR REPLACE FUNCTION public.assign_campaign_volunteer(p_campaign_id TEXT, p_volunteer_id UUID)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
    IF public.can_manage_campaign(p_campaign_id) IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'Bạn không có quyền phân công tình nguyện viên cho đợt này.' USING ERRCODE = '42501';
    END IF;
    PERFORM public.lock_campaign(p_campaign_id);
    IF NOT EXISTS (SELECT 1 FROM public.profiles WHERE id = p_volunteer_id AND role = 'volunteer') THEN
        RAISE EXCEPTION 'Tài khoản không phải tình nguyện viên hợp lệ.';
    END IF;
    INSERT INTO public.campaign_volunteers (campaign_id, volunteer_id)
    VALUES (p_campaign_id, p_volunteer_id) ON CONFLICT DO NOTHING;
END;
$$;

CREATE FUNCTION public.campaign_report_totals(p_campaign public.campaigns)
RETURNS JSONB LANGUAGE plpgsql STABLE SET search_path = '' AS $$
DECLARE
    delivered INTEGER;
    absent INTEGER;
    arrived INTEGER;
    unfinished INTEGER;
BEGIN
    SELECT count(*) INTO delivered FROM public.handovers WHERE campaign_id = p_campaign.id;
    SELECT count(*) FILTER (WHERE status = 'RECEIVED'),
           count(*) FILTER (WHERE status = 'NOT_COLLECTED' OR p_campaign.closed_at IS NULL AND status = 'ALLOCATED'),
           count(*) FILTER (WHERE status IN ('PENDING', 'WAITING', 'ALLOCATED'))
    INTO arrived, absent, unfinished FROM public.registrations WHERE campaign_id = p_campaign.id;

    IF (p_campaign.closed_at IS NOT NULL AND unfinished > 0) OR delivered <> arrived OR delivered > p_campaign.prepared_supply
        OR p_campaign.prepared_supply > p_campaign.confirmed_supply
        OR EXISTS (
            SELECT 1 FROM public.handovers h
            JOIN public.registrations r ON r.id = h.registration_id
            LEFT JOIN public.tickets t ON t.registration_id = r.id
            WHERE h.campaign_id = p_campaign.id
                AND (r.campaign_id <> p_campaign.id OR r.status <> 'RECEIVED'
                    OR t.is_used IS DISTINCT FROM true OR t.is_revoked)
        ) THEN
        RAISE EXCEPTION 'Nguồn đối chiếu không khớp giữa hồ sơ, vé, lượt giao hoặc số suất chuẩn bị.';
    END IF;
    RETURN jsonb_build_object(
        'pledged', p_campaign.pledged_supply, 'confirmed', p_campaign.confirmed_supply,
        'prepared', p_campaign.prepared_supply, 'received', delivered,
        'remaining', p_campaign.prepared_supply - delivered, 'not_collected', absent
    );
END;
$$;

CREATE FUNCTION public.get_campaign_report(p_campaign_id TEXT)
RETURNS JSONB LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    report JSONB;
BEGIN
    IF public.can_manage_campaign(p_campaign_id) IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'Bạn không có quyền xem bản chốt của đợt này.' USING ERRCODE = '42501';
    END IF;
    SELECT jsonb_build_object(
        'current_version', r.current_version, 'published_version', r.published_version,
        'published_at', r.published_at,
        'versions', (
            SELECT jsonb_agg((to_jsonb(v) - 'request_id')
                || jsonb_build_object('author', p.full_name) ORDER BY v.version DESC)
            FROM public.campaign_report_versions v JOIN public.profiles p ON p.id = v.created_by
            WHERE v.campaign_id = r.campaign_id
        )
    ) INTO report FROM public.campaign_reports r WHERE r.campaign_id = p_campaign_id;
    RETURN coalesce(report, '{}'::jsonb);
END;
$$;

CREATE FUNCTION public.preview_campaign_report(p_campaign_id TEXT)
RETURNS JSONB LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    campaign public.campaigns;
    version INTEGER;
BEGIN
    IF public.can_manage_campaign(p_campaign_id) IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'Bạn không có quyền đối chiếu đợt này.' USING ERRCODE = '42501';
    END IF;
    SELECT * INTO campaign FROM public.campaigns WHERE id = p_campaign_id;
    IF campaign.is_archived AND campaign.closed_at IS NULL THEN
        RAISE EXCEPTION 'Đợt lịch sử đã được lưu trữ.';
    END IF;
    SELECT current_version INTO version FROM public.campaign_reports WHERE campaign_id = p_campaign_id;
    RETURN public.campaign_report_totals(campaign) || jsonb_build_object(
        'current_version', version, 'can_close', campaign.closed_at IS NULL AND now() >= campaign.pickup_ends_at,
        'pickup_ends_at', campaign.pickup_ends_at
    );
END;
$$;

CREATE FUNCTION public.close_campaign(p_campaign_id TEXT, p_disposition_note TEXT, p_public_note TEXT)
RETURNS JSONB LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    campaign public.campaigns;
    totals JSONB;
    disposition TEXT := btrim(coalesce(p_disposition_note, ''));
    public_note TEXT := btrim(coalesce(p_public_note, ''));
    closed TIMESTAMPTZ;
BEGIN
    IF public.can_manage_campaign(p_campaign_id) IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'Bạn không có quyền đóng đợt này.' USING ERRCODE = '42501';
    END IF;
    SELECT * INTO campaign FROM public.campaigns WHERE id = p_campaign_id FOR UPDATE;
    IF campaign.closed_at IS NOT NULL THEN RETURN public.get_campaign_report(p_campaign_id); END IF;
    closed := clock_timestamp();
    IF campaign.is_archived OR closed < campaign.pickup_ends_at THEN
        RAISE EXCEPTION 'Chỉ đóng đợt đang hoạt động sau khi khung phát kết thúc.';
    END IF;
    totals := public.campaign_report_totals(campaign);
    IF (totals->>'remaining')::INTEGER > 0 AND disposition = '' THEN
        RAISE EXCEPTION 'Cần ghi cách xử lý số suất chưa trao.';
    END IF;
    IF length(disposition) > 2000 OR length(public_note) > 2000 THEN
        RAISE EXCEPTION 'Ghi chú tối đa 2000 ký tự.';
    END IF;

    UPDATE public.registrations
    SET status = CASE WHEN status = 'ALLOCATED' THEN 'NOT_COLLECTED' ELSE 'EXPIRED' END, updated_at = closed
    WHERE campaign_id = p_campaign_id AND status IN ('ALLOCATED', 'PENDING', 'WAITING');
    UPDATE public.tickets t SET is_revoked = true
    FROM public.registrations r WHERE r.id = t.registration_id AND r.campaign_id = p_campaign_id
        AND r.status IN ('NOT_COLLECTED', 'EXPIRED') AND NOT t.is_used;
    INSERT INTO public.campaign_reports (campaign_id, closed_by) VALUES (p_campaign_id, auth.uid());
    INSERT INTO public.campaign_report_versions (
        campaign_id, version, pledged, confirmed, prepared, received, not_collected,
        disposition_note, public_note, change_type, created_by
    ) VALUES (
        p_campaign_id, 1, (totals->>'pledged')::INTEGER, (totals->>'confirmed')::INTEGER,
        (totals->>'prepared')::INTEGER, (totals->>'received')::INTEGER, (totals->>'not_collected')::INTEGER,
        disposition, public_note, 'CLOSE', auth.uid()
    );
    UPDATE public.campaigns SET is_archived = true, is_registration_open = false, closed_at = closed,
        archived_received = (totals->>'received')::INTEGER, updated_at = closed WHERE id = p_campaign_id;
    INSERT INTO public.audit_logs (entity_name, entity_id, action, actor_id, details)
    VALUES ('campaign_reports', p_campaign_id, 'CLOSE', auth.uid(), jsonb_build_object('version', 1));
    RETURN public.get_campaign_report(p_campaign_id);
END;
$$;

CREATE FUNCTION public.publish_campaign_report(p_campaign_id TEXT, p_expected_version INTEGER)
RETURNS JSONB LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    report public.campaign_reports;
    published TIMESTAMPTZ;
BEGIN
    IF public.can_manage_campaign(p_campaign_id) IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'Bạn không có quyền công bố báo cáo này.' USING ERRCODE = '42501';
    END IF;
    PERFORM 1 FROM public.campaigns WHERE id = p_campaign_id FOR UPDATE;
    SELECT * INTO report FROM public.campaign_reports WHERE campaign_id = p_campaign_id FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Đợt chưa có bản chốt.'; END IF;
    IF report.current_version IS DISTINCT FROM p_expected_version THEN
        RAISE EXCEPTION 'Bản chốt đã thay đổi. Hãy tải lại và xem trước.' USING ERRCODE = '40001';
    END IF;
    IF report.published_version IS DISTINCT FROM p_expected_version THEN
        published := clock_timestamp();
        UPDATE public.campaign_reports SET published_version = p_expected_version, published_by = auth.uid(),
            first_published_at = coalesce(first_published_at, published), published_at = published
        WHERE campaign_id = p_campaign_id;
        INSERT INTO public.audit_logs (entity_name, entity_id, action, actor_id, details)
        VALUES ('campaign_reports', p_campaign_id, 'PUBLISH', auth.uid(),
            jsonb_build_object('version', p_expected_version));
    END IF;
    RETURN public.get_campaign_report(p_campaign_id);
END;
$$;

CREATE FUNCTION public.list_published_campaign_reports()
RETURNS JSONB LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = '' AS $$
BEGIN
    IF coalesce(public.current_user_role(), '') NOT IN ('caregiver', 'donor') THEN
        RAISE EXCEPTION 'Báo cáo công bố dành cho nhà hảo tâm và người chăm sóc.' USING ERRCODE = '42501';
    END IF;
    RETURN (
        SELECT jsonb_build_object('reports', coalesce(jsonb_agg(jsonb_build_object(
            'campaign_id', m.id, 'title', m.title, 'event_date', m.event_date, 'meal', m.meal,
            'pledged', m.pledged, 'confirmed', m.confirmed, 'prepared', m.prepared,
            'received', m.received, 'remaining', m.remaining, 'not_collected', m.not_collected,
            'public_note', m.public_note, 'version', m.version, 'historical', m.historical
        ) ORDER BY m.event_date DESC, m.id), '[]'::jsonb))
        FROM (
            SELECT c.id, c.title, c.event_date, c.meal, v.pledged, v.confirmed, v.prepared, v.received,
                v.remaining, v.not_collected, v.public_note, v.version, false AS historical
            FROM public.campaign_reports r JOIN public.campaigns c ON c.id = r.campaign_id
            JOIN public.campaign_report_versions v ON (v.campaign_id, v.version) = (r.campaign_id, r.published_version)
            UNION ALL
            SELECT id, title, event_date, meal, pledged_supply, confirmed_supply, prepared_supply,
                archived_received, greatest(0, prepared_supply - archived_received), NULL, note, NULL, true
            FROM public.campaigns WHERE is_archived AND closed_at IS NULL
        ) m
    );
END;
$$;

CREATE FUNCTION public.revise_campaign_report(
    p_campaign_id TEXT, p_change_type TEXT, p_disposition_note TEXT, p_public_note TEXT,
    p_reason TEXT, p_expected_version INTEGER, p_request_id UUID, p_expected_totals JSONB DEFAULT NULL
) RETURNS JSONB LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    campaign public.campaigns;
    report public.campaign_reports;
    old_version public.campaign_report_versions;
    retry public.campaign_report_revision_requests;
    totals JSONB;
    disposition TEXT;
    public_note TEXT;
    reason TEXT := btrim(coalesce(p_reason, ''));
    request JSONB := jsonb_build_object('type', p_change_type, 'reason', reason,
        'disposition', btrim(p_disposition_note), 'public', btrim(p_public_note),
        'expected_version', p_expected_version, 'expected_totals', p_expected_totals);
    new_version INTEGER;
BEGIN
    IF public.can_manage_campaign(p_campaign_id) IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'Bạn không có quyền điều chỉnh báo cáo này.' USING ERRCODE = '42501';
    END IF;
    SELECT * INTO campaign FROM public.campaigns WHERE id = p_campaign_id FOR UPDATE;
    SELECT * INTO report FROM public.campaign_reports WHERE campaign_id = p_campaign_id FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Đợt chưa có bản chốt để điều chỉnh.'; END IF;
    IF p_request_id IS NULL OR p_change_type IS NULL OR p_change_type NOT IN ('NOTES', 'RECALCULATE')
        OR length(reason) NOT BETWEEN 1 AND 1000
        OR length(p_disposition_note) > 2000 OR length(p_public_note) > 2000 THEN
        RAISE EXCEPTION 'Chọn loại điều chỉnh, nhập lý do và kiểm tra độ dài ghi chú.';
    END IF;
    SELECT * INTO retry FROM public.campaign_report_revision_requests
    WHERE campaign_id = p_campaign_id AND request_id = p_request_id;
    IF FOUND THEN
        IF retry.payload IS DISTINCT FROM request THEN
            RAISE EXCEPTION 'Mã yêu cầu đã dùng cho nội dung khác.';
        END IF;
        RETURN jsonb_build_object('version', retry.result_version, 'changed', retry.changed);
    END IF;
    IF report.current_version IS DISTINCT FROM p_expected_version THEN
        RAISE EXCEPTION 'Bản chốt đã thay đổi. Hãy tải lại trước khi điều chỉnh.' USING ERRCODE = '40001';
    END IF;
    SELECT * INTO old_version FROM public.campaign_report_versions
    WHERE campaign_id = p_campaign_id AND version = report.current_version;
    IF p_change_type = 'NOTES' THEN
        totals := to_jsonb(old_version);
        disposition := coalesce(btrim(p_disposition_note), old_version.disposition_note);
        public_note := coalesce(btrim(p_public_note), old_version.public_note);
    ELSE
        IF p_disposition_note IS NOT NULL OR p_public_note IS NOT NULL THEN
            RAISE EXCEPTION 'Dùng mục sửa ghi chú để thay đổi nội dung.';
        END IF;
        totals := public.campaign_report_totals(campaign);
        IF p_expected_totals IS NOT NULL AND totals IS DISTINCT FROM p_expected_totals THEN
            RAISE EXCEPTION 'Dữ liệu nguồn đã thay đổi. Hãy tải lại bản xem trước.' USING ERRCODE = '40001';
        END IF;
        disposition := old_version.disposition_note;
        public_note := old_version.public_note;
    END IF;
    IF (totals->>'remaining')::INTEGER > 0 AND disposition = '' THEN
        RAISE EXCEPTION 'Cần ghi cách xử lý số suất chưa trao.';
    END IF;
    IF ROW((totals->>'pledged')::INTEGER, (totals->>'confirmed')::INTEGER, (totals->>'prepared')::INTEGER,
            (totals->>'received')::INTEGER, (totals->>'not_collected')::INTEGER, disposition, public_note)
        IS NOT DISTINCT FROM ROW(old_version.pledged, old_version.confirmed, old_version.prepared,
            old_version.received, old_version.not_collected, old_version.disposition_note, old_version.public_note) THEN
        INSERT INTO public.campaign_report_revision_requests VALUES (p_campaign_id, p_request_id, request, old_version.version, false);
        RETURN jsonb_build_object('version', old_version.version, 'changed', false);
    END IF;
    new_version := old_version.version + 1;
    INSERT INTO public.campaign_report_versions (
        campaign_id, version, previous_version, pledged, confirmed, prepared, received, not_collected,
        disposition_note, public_note, change_type, reason, request_id, created_by
    ) VALUES (
        p_campaign_id, new_version, old_version.version, (totals->>'pledged')::INTEGER,
        (totals->>'confirmed')::INTEGER, (totals->>'prepared')::INTEGER, (totals->>'received')::INTEGER,
        (totals->>'not_collected')::INTEGER, disposition, public_note, p_change_type, reason, p_request_id, auth.uid()
    );
    INSERT INTO public.campaign_report_revision_requests VALUES (p_campaign_id, p_request_id, request, new_version, true);
    UPDATE public.campaign_reports SET current_version = new_version WHERE campaign_id = p_campaign_id;
    INSERT INTO public.audit_logs (entity_name, entity_id, action, actor_id, details)
    VALUES ('campaign_reports', p_campaign_id, 'REVISE', auth.uid(),
        jsonb_build_object('version', new_version, 'previous_version', old_version.version, 'type', p_change_type));
    RETURN jsonb_build_object('version', new_version, 'changed', true);
END;
$$;

REVOKE EXECUTE ON FUNCTION public.campaign_report_totals(public.campaigns), public.campaign_summary(TEXT),
    public.my_closed_campaign_metadata(), public.get_campaign_report(TEXT), public.preview_campaign_report(TEXT),
    public.close_campaign(TEXT, TEXT, TEXT), public.publish_campaign_report(TEXT, INTEGER),
    public.list_published_campaign_reports(), public.revise_campaign_report(TEXT, TEXT, TEXT, TEXT, TEXT, INTEGER, UUID, JSONB)
    FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.campaign_summary(TEXT), public.my_closed_campaign_metadata(),
    public.get_campaign_report(TEXT), public.preview_campaign_report(TEXT), public.close_campaign(TEXT, TEXT, TEXT),
    public.publish_campaign_report(TEXT, INTEGER), public.list_published_campaign_reports(),
    public.revise_campaign_report(TEXT, TEXT, TEXT, TEXT, TEXT, INTEGER, UUID, JSONB) TO authenticated;
