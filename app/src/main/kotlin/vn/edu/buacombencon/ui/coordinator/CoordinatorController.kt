package vn.edu.buacombencon.ui.coordinator

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import java.util.UUID
import vn.edu.buacombencon.DemoStore
import vn.edu.buacombencon.R
import vn.edu.buacombencon.data.RepositoryProvider
import vn.edu.buacombencon.ui.shell.MealActions
import vn.edu.buacombencon.ui.shell.UiUtils
import vn.edu.buacombencon.ScreenData

internal class CoordinatorController(
    private val activity: Activity,
    private val store: ScreenData,
    private val actions: MealActions,
    private val content: LinearLayout,
    private val drafts: Bundle,
    private val fields: MutableMap<String, EditText>,
    private val spinners: MutableMap<String, Spinner>,
    private var consentHolder: () -> CheckBox?,
    private val setConsent: (CheckBox?) -> Unit,
    private val onNavigate: (String) -> Unit,
    private val onSwitchTab: (Int) -> Unit,
    private val draftKey: () -> String,
    private val onOpenTicket: (DemoStore.Registration) -> Unit,
    private val onRenderRequest: () -> Unit
) {
    fun renderDashboard() {
        val page = activity.layoutInflater.inflate(R.layout.screen_dashboard, content, true)
        val campaign = store.campaign("c1")
        UiUtils.text(page, R.id.dashboard_campaign, campaign.title)
        UiUtils.text(page, R.id.dashboard_time, "${campaign.date()} · ${campaign.time}")
        UiUtils.metrics(
            page, arrayOf("Đã sắp xếp", "Đã trao", "Đang chờ"),
            intArrayOf(store.assigned(campaign.id), store.received(campaign), store.count(campaign.id, DemoStore.WAITING))
        )
        UiUtils.click(page, R.id.manage_action) {
            onNavigate("manage:${campaign.id}")
        }
        val pending = store.registrations.count { it.status == DemoStore.PENDING }
        UiUtils.text(page, R.id.pending_count, "$pending đăng ký đang chờ kiểm tra")
        UiUtils.text(page, R.id.waiting_count, "${store.count(campaign.id, DemoStore.WAITING)} hồ sơ trong danh sách chờ")
        UiUtils.click(page, R.id.create_action) { onNavigate("create") }
        UiUtils.click(page, R.id.campaigns_action) { onSwitchTab(1) }
    }

    fun renderCampaigns() {
        val page = activity.layoutInflater.inflate(R.layout.screen_campaigns, content, true)
        UiUtils.click(page, R.id.create_action) { onNavigate("create") }
        val list = page.findViewById<LinearLayout>(R.id.campaign_list)
        for (campaign in store.campaigns) {
            val card = UiUtils.inflate(activity.layoutInflater, R.layout.item_campaign, list)
            val date = campaign.date()
            UiUtils.text(card, R.id.campaign_day, date.substring(0, 2))
            UiUtils.text(card, R.id.campaign_month, "THÁNG ${date.substring(3, 5)}")
            UiUtils.text(card, R.id.campaign_meal, "${campaign.dayLabel()} · ${campaign.meal}")
            UiUtils.text(card, R.id.campaign_title, campaign.title)
            UiUtils.text(card, R.id.campaign_time, campaign.time)
            UiUtils.text(card, R.id.campaign_location, campaign.location)
            val status = if (campaign.archived) {
                "Đã kết thúc · ${store.received(campaign)} suất đã trao"
            } else {
                "${store.assigned(campaign.id)} / ${campaign.confirmed} suất đã sắp xếp · ${store.count(campaign.id, DemoStore.WAITING)} chờ"
            }
            UiUtils.text(card, R.id.campaign_status, status)
            val action = if (campaign.archived) "Xem báo cáo  →" else "Quản lý đợt  →"
            UiUtils.text(card, R.id.campaign_action, action)
            UiUtils.click(card, R.id.campaign_action) {
                onNavigate(if (campaign.archived) "detail:${campaign.id}" else "manage:${campaign.id}")
            }
        }
    }

    fun renderManage(campaignId: String, listFilter: String, onFilterChange: (String) -> Unit) {
        val campaign = store.campaign(campaignId)
        val page = activity.layoutInflater.inflate(R.layout.screen_manage, content, true)
        UiUtils.text(page, R.id.page_title, campaign.title)
        UiUtils.text(page, R.id.page_subtitle, "${campaign.date()} · ${campaign.time}")
        UiUtils.metrics(
            page, arrayOf("Đã xác nhận", "Đã sắp xếp", "Đã trao"),
            intArrayOf(campaign.confirmed, store.assigned(campaign.id), store.received(campaign))
        )
        UiUtils.text(page, R.id.supply_summary, "Tự chuẩn bị ${campaign.selfPrepared} · Cam kết ${campaign.pledged} · Thực chuẩn bị ${campaign.prepared}")
        val deskDraft = drafts.getBundle("1:assisted:${campaign.id}")?.getBoolean("deskSubmitted") == true
        UiUtils.visible(page, R.id.assisted_action, campaign.registrationOpen || deskDraft)
        UiUtils.click(page, R.id.assisted_action) { onNavigate("assisted") }
        UiUtils.visible(page, R.id.edit_schedule_action, actions.connected && !campaign.archived && !campaign.allocated)
        UiUtils.click(page, R.id.edit_schedule_action) { onNavigate("schedule") }
        UiUtils.visible(page, R.id.assign_volunteer_action, actions.connected && !campaign.archived && !campaign.closed)
        UiUtils.click(page, R.id.assign_volunteer_action) { assignVolunteer(campaign) }
        UiUtils.visible(page, R.id.find_appointment_action, actions.connected)
        UiUtils.click(page, R.id.find_appointment_action) { findAppointment(campaign.id) }
        UiUtils.text(
            page, R.id.toggle_registration_action,
            if (campaign.registrationOpen) "Đóng tiếp nhận đăng ký" else "Mở tiếp nhận đăng ký"
        )
        UiUtils.click(page, R.id.toggle_registration_action) {
            AlertDialog.Builder(activity)
                .setTitle("Cập nhật tiếp nhận đăng ký?")
                .setMessage(if (actions.connected) "Server vẫn kiểm tra hạn tiếp nhận đã công bố." else "Cập nhật trạng thái của đợt mẫu.")
                .setNegativeButton("Giữ nguyên", null)
                .setPositiveButton("Cập nhật") { _, _ ->
                    if (actions.connected) {
                        actions.action("set_registration_open", "p_campaign_id" to campaign.id,
                            "p_open" to !campaign.registrationOpen) { onRenderRequest() }
                    } else {
                        campaign.registrationOpen = !campaign.registrationOpen
                        (store as DemoStore).save()
                        onRenderRequest()
                    }
                }
                .show()
        }
        UiUtils.click(page, R.id.edit_supply_action) { editSupply(campaign) }
        val allocateId = if (campaign.allocated) R.id.reallocate_campaign_action else R.id.allocate_campaign_action
        UiUtils.visible(page, allocateId, true)
        UiUtils.click(page, allocateId) {
            val rpc = if (campaign.allocated) "reallocate_meal" else "allocate_campaign_meals"
            AlertDialog.Builder(activity)
                .setTitle(if (campaign.allocated) "Cấp lại cho hồ sơ đầu hàng chờ?" else "Phân bổ lần đầu?")
                .setNegativeButton("Quay lại", null)
                .setPositiveButton("Xác nhận") { _, _ ->
                    if (actions.connected) {
                        actions.action(rpc, "p_campaign_id" to campaign.id) {
                            UiUtils.toast(activity, if (campaign.allocated) "Đã cấp lại 1 suất."
                                else "Đã cấp ${it.getInt("allocated")} suất, ${it.getInt("waiting")} hồ sơ chờ.")
                            onRenderRequest()
                        }
                    } else {
                        if (campaign.allocated) {
                            val reallocated = (store as DemoStore).reallocateMeal(campaign.id)
                            UiUtils.toast(activity, if (reallocated != null) "Đã cấp lại 1 suất cho ${reallocated.name}."
                                else "Không có suất trống hoặc không có hồ sơ trong hàng chờ.")
                        } else {
                            val (allocated, waiting) = (store as DemoStore).allocateCampaign(campaign.id)
                            UiUtils.toast(activity, "Đã cấp $allocated suất, $waiting hồ sơ chờ.")
                        }
                        onRenderRequest()
                    }
                }.show()
        }
        val filters = page.findViewById<LinearLayout>(R.id.manage_filters)
        val list = page.findViewById<LinearLayout>(R.id.managed_registration_list)
        val options = linkedMapOf(
            "Tất cả" to null,
            "Cần sắp xếp" to DemoStore.PENDING,
            "Danh sách chờ" to DemoStore.WAITING,
            "Được nhận" to DemoStore.ALLOCATED,
            "Đã nhận" to DemoStore.RECEIVED
        )
        for (title in options.keys) {
            UiUtils.chip(activity.layoutInflater, filters, title, listFilter == title) {
                onFilterChange(title)
            }
        }
        val statusFilter = options[listFilter]
        for (registration in store.inCampaign(campaign.id)) {
            if (statusFilter != null && registration.status != statusFilter) continue
            val card = UiUtils.inflate(activity.layoutInflater, R.layout.item_managed_registration, list)
            UiUtils.text(card, R.id.registration_name, registration.name)
            val source = when {
                registration.appointmentCode.isNotEmpty() -> "Hẹn tại bàn · ${registration.appointmentCode}"
                registration.assisted -> "Đăng ký hộ · Điện thoại"
                else -> "Tự đăng ký"
            }
            UiUtils.text(card, R.id.registration_meta, "${registration.id} · $source")
            UiUtils.status(card, R.id.registration_status, registration.status)
            val notes = listOfNotNull(
                registration.appointmentNote.takeIf { it.isNotBlank() }?.let { "Hẹn: $it" },
                registration.note.takeIf { it.isNotBlank() }
            )
            if (notes.isNotEmpty()) {
                UiUtils.visible(card, R.id.registration_note, true)
                UiUtils.text(card, R.id.registration_note, notes.joinToString("\n"))
            }
            if (registration.status == DemoStore.PENDING && !registration.reviewed) {
                if (!registration.complete) {
                    UiUtils.visible(card, R.id.complete_registration_action, true)
                    UiUtils.click(card, R.id.complete_registration_action) {
                        if (actions.connected) {
                            actions.action("complete_registration", "p_registration_id" to registration.id,
                                "p_note" to registration.note) { onRenderRequest() }
                        } else {
                            (store as DemoStore).completeRegistration(registration.id, registration.note)
                            onRenderRequest()
                        }
                    }
                }
                UiUtils.visible(card, R.id.allocate_action, true)
                UiUtils.text(card, R.id.allocate_action, "Xét điều kiện")
                UiUtils.click(card, R.id.allocate_action) { reviewRegistration(registration) }
            }
            if (registration.status == DemoStore.ALLOCATED) {
                UiUtils.visible(card, R.id.ticket_action, true)
                UiUtils.click(card, R.id.ticket_action) { onOpenTicket(registration) }
            }
        }
        if (list.childCount == 0) {
            UiUtils.empty(
                activity.layoutInflater, list, "Không có hồ sơ ở trạng thái này",
                "Danh sách sẽ cập nhật khi có đăng ký hoặc thay đổi kết quả."
            )
        }
        CommitmentReviewSection.render(activity, store, actions, content, campaign, onRenderRequest)
    }

    private fun assignVolunteer(campaign: DemoStore.Campaign) {
        val remote = RepositoryProvider.remote ?: return
        actions.run(remote::volunteerChoices) { choices ->
            if (choices.isEmpty()) {
                UiUtils.info(activity, activity.getString(R.string.assign_volunteer_action),
                    activity.getString(R.string.assign_volunteer_empty))
                return@run
            }
            AlertDialog.Builder(activity)
                .setTitle(R.string.assign_volunteer_action)
                .setItems(choices.map { it.name }.toTypedArray()) { _, index ->
                    val volunteer = choices[index]
                    AlertDialog.Builder(activity)
                        .setTitle(R.string.assign_volunteer_action)
                        .setMessage(activity.getString(R.string.assign_volunteer_confirm, volunteer.name, campaign.title))
                        .setNegativeButton(R.string.assign_volunteer_cancel, null)
                        .setPositiveButton(R.string.assign_volunteer_confirm_action) { _, _ ->
                            actions.action("assign_campaign_volunteer",
                                "p_campaign_id" to campaign.id, "p_volunteer_id" to volunteer.id) {
                                UiUtils.toast(activity, activity.getString(R.string.assign_volunteer_success, volunteer.name))
                            }
                        }
                        .show()
                }
                .setNegativeButton(R.string.assign_volunteer_cancel, null)
                .show()
        }
    }

    private fun findAppointment(campaignId: String) {
        val remote = RepositoryProvider.remote ?: return
        val input = EditText(activity).apply {
            hint = "Mã HEN-… hoặc họ tên"
            isSingleLine = true
        }
        val dialog = AlertDialog.Builder(activity).setTitle("Tra hồ sơ tại bàn")
            .setView(input).setNegativeButton("Đóng", null).setPositiveButton("Tra cứu", null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val query = input.text.toString().trim()
            if (query.isBlank()) {
                input.error = "Nhập mã hẹn hoặc họ tên."
                return@setOnClickListener
            }
            actions.run({ remote.findDeskAppointments(campaignId, query) }) { results ->
                when (results.size) {
                    0 -> input.error = "Không tìm thấy hồ sơ tại bàn trong đợt này."
                    1 -> {
                        dialog.dismiss()
                        openAppointment(results.single())
                    }
                    else -> {
                        dialog.dismiss()
                        AlertDialog.Builder(activity).setTitle("Chọn hồ sơ theo mã hẹn")
                            .setItems(results.map { "${it.name} · ${it.appointmentCode}" }.toTypedArray()) { _, position ->
                                openAppointment(results[position])
                            }.setNegativeButton("Đóng", null).show()
                    }
                }
            }
        }
    }

    private fun openAppointment(registration: DemoStore.Registration) {
        val dialog = AlertDialog.Builder(activity).setTitle(registration.name)
            .setMessage("${registration.appointmentCode}\n${DemoStore.statusLabel(registration.status)}\n\n${registration.appointmentNote}")
            .setNegativeButton("Đóng", null)
        if (registration.status == DemoStore.ALLOCATED && registration.code.isNotBlank()) {
            dialog.setPositiveButton("Xem mã nhận suất") { _, _ -> onOpenTicket(registration) }
        }
        dialog.show()
    }

    private fun reviewRegistration(registration: DemoStore.Registration) {
        fun review(approved: Boolean) {
            if (actions.connected) {
                actions.action("review_registration", "p_registration_id" to registration.id, "p_is_approved" to approved) {
                    onRenderRequest()
                }
            } else {
                val msg = (store as DemoStore).review(registration, approved)
                UiUtils.toast(activity, msg)
                onRenderRequest()
            }
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(registration.name).setMessage("Xét hồ sơ theo điều kiện đã công bố của đợt.")
            .setNeutralButton("Quay lại", null)
            .setNegativeButton("Không đạt") { _, _ -> review(false) }
            .setPositiveButton("Đạt") { _, _ -> review(true) }
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = registration.complete
    }

    private fun editSupply(campaign: DemoStore.Campaign) {
    val form = activity.layoutInflater.inflate(R.layout.dialog_supply, null, false)
    val infoView = form.findViewById<android.widget.TextView>(R.id.supply_commitments_info)
    val confirmed = form.findViewById<EditText>(R.id.supply_confirmed)
    val prepared = form.findViewById<EditText>(R.id.supply_prepared)
    val note = form.findViewById<EditText>(R.id.supply_note)
    val fromCommitments = if (actions.connected) maxOf(0, campaign.confirmed - campaign.selfPrepared) else 0
    if (actions.connected) {
        infoView.visibility = android.view.View.VISIBLE
        infoView.text = "Từ cam kết đã xác nhận: $fromCommitments suất · Tổng xác nhận = tự chuẩn bị + $fromCommitments"
        confirmed.setText(campaign.selfPrepared.toString())
    } else {
        infoView.visibility = android.view.View.GONE
        confirmed.setText(campaign.confirmed.toString())
    }
    prepared.setText(campaign.prepared.toString())
    note.setText(campaign.note)
    val dialog = AlertDialog.Builder(activity)
        .setTitle("Cập nhật nguồn đợt hỗ trợ")
        .setView(form)
        .setNegativeButton("Hủy", null)
        .setPositiveButton("Lưu", null)
        .create()
    dialog.setOnShowListener {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val selfCount = confirmed.text.toString().trim().toIntOrNull() ?: -1
            val preparedCount = prepared.text.toString().trim().toIntOrNull() ?: -1
            val receivedCount = store.received(campaign)
            val totalConfirmed = selfCount + fromCommitments
            val minimumTotal = maxOf(store.assigned(campaign.id), receivedCount)
            val minimumSelf = maxOf(if (actions.connected) 0 else 1, minimumTotal - fromCommitments)
            val maxSelf = maxOf(0, 1000 - fromCommitments)
            if (selfCount !in minimumSelf..maxSelf) {
                confirmed.error = "Từ $minimumSelf đến $maxSelf suất"
                return@setOnClickListener
            }
            if (preparedCount !in receivedCount..totalConfirmed) {
                prepared.error = "Từ $receivedCount đến $totalConfirmed suất"
                return@setOnClickListener
            }
            actions.updateSelfSupply(campaign, selfCount, preparedCount, note.text.toString().trim()) {
                dialog.dismiss()
                onRenderRequest()
            }
        }
    }
    dialog.show()
}

    fun renderCreateCampaign(onCreated: (String) -> Unit) {
        if (actions.connected) {
            renderSchedule(null, onCreated)
            return
        }
        val page = activity.layoutInflater.inflate(R.layout.screen_create, content, true)
        val title = bindField(page, R.id.create_title, "title", "")
        val offset = bindField(page, R.id.create_day, "day", "1")
        val time = bindField(page, R.id.create_time, "time", "11:00 – 12:00")
        val capacity = bindField(page, R.id.create_capacity, "capacity", "30")
        val deadline = bindField(page, R.id.create_deadline, "deadline", "18:00 ngày trước buổi phát")
        val rules = bindField(
            page, R.id.create_rules, "rules",
            "Mỗi người chăm sóc 1 suất; hồ sơ đủ điều kiện được sắp xếp theo thứ tự đăng ký."
        )
        val meal = bindSpinner(page, R.id.create_meal, "meal", arrayOf("Bữa trưa", "Bữa chiều"))
        UiUtils.click(page, R.id.submit_create) {
            if (title.text.toString().trim().length < 3) {
                title.error = "Nhập tên đợt hỗ trợ"
                return@click
            }
            val day = offset.text.toString().trim().toIntOrNull() ?: -1
            val quantity = capacity.text.toString().trim().toIntOrNull() ?: -1
            if (day !in 0..365) {
                offset.error = "Nhập số từ 0 đến 365"
                return@click
            }
            if (quantity !in 1..1000) {
                capacity.error = "Nhập số từ 1 đến 1.000"
                return@click
            }
            if (time.text.toString().trim().isEmpty() || deadline.text.toString().trim().isEmpty() || rules.text.toString().trim().isEmpty()) {
                UiUtils.info(activity, "Thiếu thông tin", "Điền thời gian, thời hạn và tiêu chí trước khi tạo đợt.")
                return@click
            }
            val campaign = DemoStore.Campaign(
                "c${System.currentTimeMillis()}", title.text.toString().trim(),
                meal.selectedItem.toString(), day, quantity, time.text.toString().trim()
            )
            campaign.prepared = 0
            campaign.pledged = quantity
            campaign.registrationOpen = true
            campaign.deadline = deadline.text.toString().trim()
            campaign.rules = rules.text.toString().trim()
            store.campaigns.add(0, campaign)
            (store as DemoStore).save()
            clearDraft()
            onCreated(campaign.id)
        }
    }

    fun renderSchedule(campaignId: String?, onSaved: (String) -> Unit) {
        val key = draftKey()
        val draft = drafts.getBundle(key) ?: Bundle().also { drafts.putBundle(key, it) }
        CampaignScheduleForm(activity, actions, content, draft, fields, spinners)
            .render(campaignId?.let(store::campaign), onReload = {
                clearDraft()
                onRenderRequest()
            }) { id ->
                clearDraft()
                onSaved(id)
            }
    }

    private fun clearDraft() {
        drafts.remove(draftKey())
        fields.clear()
        spinners.clear()
        setConsent(null)
    }

    fun renderAssistedForm(campaignId: String, onRegistered: (String) -> Unit) {
        val campaign = store.campaign(campaignId)
        val form = activity.layoutInflater.inflate(R.layout.screen_form, content, true)
        UiUtils.text(form, R.id.form_title, "Đăng ký hộ gia đình")
        UiUtils.text(form, R.id.form_context, "${campaign.title}\n${campaign.date()} · ${campaign.time}\n1 suất / người chăm sóc")
        val name = bindField(form, R.id.input_name, "name", "")
        val phone = bindField(form, R.id.input_phone, "phone", "")
        val note = bindField(form, R.id.input_note, "note", "")
        val draft = drafts.getBundle(draftKey()) ?: Bundle().also { drafts.putBundle(draftKey(), it) }
        val desk = form.findViewById<CheckBox>(R.id.desk_pickup)
        UiUtils.visible(form, R.id.desk_pickup, actions.connected)
        desk.isChecked = actions.connected && draft.getBoolean("deskPickup")
        val consentBox = form.findViewById<CheckBox>(R.id.consent)
        setConsent(consentBox)
        val phonePrivacy = form.findViewById<TextView>(R.id.form_privacy).text
        fun updateMethod(atDesk: Boolean) {
            UiUtils.visible(form, R.id.phone_label, !atDesk)
            UiUtils.visible(form, R.id.input_phone, !atDesk)
            UiUtils.text(form, R.id.form_note_label, if (atDesk) "Nơi và giờ hẹn tại bàn *" else "Ghi chú cho người tổ chức")
            note.hint = if (atDesk) "Nhập tên bàn, ngày và giờ hẹn" else "Không nhập thông tin bệnh án của trẻ"
            form.findViewById<TextView>(R.id.form_privacy).text = if (atDesk)
                "Dặn người nhận giữ mã hẹn và quay lại bàn hỗ trợ để nhận kết quả và mã nhận suất." else phonePrivacy
            consentBox.text = if (atDesk) "Người nhận đồng ý ghi hồ sơ và quay lại bàn hỗ trợ theo hẹn."
                else "Tôi đã trao đổi với người chăm sóc và được đồng ý ghi nhận thông tin liên hệ."
        }
        consentBox.isChecked = draft.getBoolean("consent")
        updateMethod(desk.isChecked)
        desk.setOnCheckedChangeListener { _, checked ->
            draft.putBoolean("deskPickup", checked)
            consentBox.isChecked = false
            updateMethod(checked)
        }
        val incomplete = form.findViewById<CheckBox>(R.id.incomplete_registration)
        UiUtils.visible(form, R.id.incomplete_registration, true)
        incomplete.isChecked = draft.getBoolean("incomplete")
        incomplete.setOnCheckedChangeListener { _, checked -> draft.putBoolean("incomplete", checked) }
        val requestId = draft.getString("deskRequestId") ?: UUID.randomUUID().toString()
        draft.putString("deskRequestId", requestId)

        UiUtils.click(form, R.id.submit_form) {
            val nameVal = name.text.toString().trim()
            val phoneVal = phone.text.toString().trim()
            if (nameVal.length < 2) {
                name.error = "Nhập tên có ít nhất 2 ký tự"
                return@click
            }
            val cleanPhone = phoneVal.replace(Regex("[\\s.-]"), "")
            if (!desk.isChecked && !cleanPhone.matches(Regex("(0[0-9]{9}|\\+84[0-9]{9})"))) {
                phone.error = "Nhập số gồm 10 chữ số bắt đầu bằng 0 hoặc +84"
                return@click
            }
            if (!consentBox.isChecked) {
                UiUtils.info(activity, "Cần sự đồng ý", "Vui lòng đọc và đồng ý phần cung cấp thông tin trước khi gửi.")
                return@click
            }
            val noteValue = note.text.toString().trim()
            fun done(id: String) {
                clearDraft()
                onRegistered(id)
            }
            if (desk.isChecked) {
                if (noteValue.isBlank()) {
                    note.error = "Nhập địa điểm và thời gian hẹn."
                    note.requestFocus()
                    return@click
                }
                draft.putBoolean("deskSubmitted", true)
                actions.action("create_assisted_desk_registration", "p_campaign_id" to campaign.id,
                    "p_recipient_name" to nameVal, "p_appointment_note" to noteValue, "p_consent" to true,
                    "p_is_complete" to !incomplete.isChecked, "p_request_id" to requestId) {
                    done(it.getString("id"))
                    UiUtils.info(activity, "Mã hẹn: ${it.getString("appointment_code")}",
                        "Hẹn người nhận quay lại bàn hỗ trợ.\n$noteValue")
                }
            } else {
                actions.register(campaign.id, nameVal, cleanPhone, noteValue,
                    assisted = true, complete = !incomplete.isChecked, onRegistered = ::done)
            }
        }
    }

    private fun bindField(root: View, id: Int, key: String, fallback: String): EditText {
        val input = root.findViewById<EditText>(id)
        fields[key] = input
        input.setText(drafts.getBundle(draftKey())?.getString(key, fallback) ?: fallback)
        input.isSaveEnabled = false
        return input
    }

    private fun bindSpinner(root: View, id: Int, key: String, options: Array<String>): Spinner {
        val menu = root.findViewById<Spinner>(id)
        menu.adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, options)
        spinners[key] = menu
        drafts.getBundle(draftKey())?.let { menu.setSelection(it.getInt("spinner:$key", 0)) }
        return menu
    }
}
