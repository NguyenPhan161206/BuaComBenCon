package vn.edu.buacombencon.ui.caregiver

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import vn.edu.buacombencon.DemoStore
import vn.edu.buacombencon.QrView
import vn.edu.buacombencon.R
import vn.edu.buacombencon.domain.model.Campaign
import vn.edu.buacombencon.domain.model.Registration
import vn.edu.buacombencon.domain.model.RegistrationStatus
import vn.edu.buacombencon.ui.shell.MealActions
import vn.edu.buacombencon.ui.shell.UiUtils
import vn.edu.buacombencon.ScreenData
import java.util.Locale

internal class CaregiverController(
    private val activity: Activity,
    private val store: ScreenData,
    private val actions: MealActions,
    private val content: LinearLayout,
    private val scroll: ScrollView,
    private val drafts: Bundle,
    private val fields: MutableMap<String, EditText>,
    private var consentHolder: () -> CheckBox?,
    private val setConsent: (CheckBox?) -> Unit,
    private val onNavigate: (String) -> Unit,
    private val onSwitchTab: (Int) -> Unit,
    private val onOpenTicket: (DemoStore.Registration) -> Unit,
    private val onRenderRequest: () -> Unit
) {
    private fun draftKey(campaignId: String) = "0:form:$campaignId"

    fun renderHome(filter: Int, onFilterChange: (Int) -> Unit) {
        val page = activity.layoutInflater.inflate(R.layout.screen_home, content, true)
        val list = page.findViewById<LinearLayout>(R.id.campaign_list)
        if (activity.resources.configuration.screenWidthDp < 360) {
            page.findViewById<View>(R.id.hero_art).translationX = UiUtils.dp(activity, 68)
        }
        UiUtils.click(page, R.id.find_meal) {
            scroll.smoothScrollTo(0, list.top + page.top - UiUtils.dp(activity, 20).toInt())
        }
        store.registrations.firstOrNull { it.mine && it.status == DemoStore.ALLOCATED }?.let { reg ->
            val camp = store.campaign(reg.campaignId)
            val card = activity.layoutInflater.inflate(R.layout.item_pickup, page.findViewById(R.id.home_pickup), true)
            UiUtils.text(card, R.id.pickup_time, "${camp.dayLabel()} · ${camp.time}")
            UiUtils.text(card, R.id.pickup_title, "${camp.title} · 1 suất")
            UiUtils.click(card, R.id.pickup_action) { onOpenTicket(reg) }
        }
        val filters = page.findViewById<LinearLayout>(R.id.filter_row)
        val options = arrayOf("Tất cả", "Hôm nay", "Ngày mai", "Bữa chiều")
        for ((index, title) in options.withIndex()) {
            UiUtils.chip(activity.layoutInflater, filters, title, filter == index) {
                onFilterChange(index)
            }
        }
        val available = store.campaigns.filter { c ->
            !c.archived && when (filter) {
                0 -> true
                1 -> c.day == 0
                2 -> c.day == 1
                3 -> c.meal == "Bữa chiều"
                else -> false
            }
        }
        for (c in available) renderCampaignCard(list, c)
        if (available.isEmpty()) {
            UiUtils.empty(activity.layoutInflater, list, "Chưa có đợt phù hợp", "Bạn có thể chọn bộ lọc khác.")
        }
        activity.layoutInflater.inflate(R.layout.item_notice, list, true)
    }

    private fun renderCampaignCard(parent: LinearLayout, campaign: DemoStore.Campaign) {
        val card = UiUtils.inflate(activity.layoutInflater, R.layout.item_campaign, parent)
        val date = campaign.date()
        UiUtils.text(card, R.id.campaign_day, date.substring(0, 2))
        UiUtils.text(card, R.id.campaign_month, "THÁNG ${date.substring(3, 5)}")
        UiUtils.text(card, R.id.campaign_meal, "${campaign.dayLabel()} · ${campaign.meal}")
        UiUtils.text(card, R.id.campaign_title, campaign.title)
        UiUtils.text(card, R.id.campaign_time, campaign.time)
        UiUtils.text(card, R.id.campaign_location, campaign.location)
        val reg = store.mine(campaign.id)
        val status = when {
            reg != null -> DemoStore.statusLabel(reg.status)
            campaign.registrationOpen -> "Tiếp nhận đăng ký · Kết quả do đơn vị xác nhận"
            else -> "Đã đóng đăng ký"
        }
        UiUtils.text(card, R.id.campaign_status, status)
        UiUtils.text(card, R.id.campaign_action, "Xem chi tiết  →")
        UiUtils.click(card, R.id.campaign_action) {
            onNavigate("detail:${campaign.id}")
        }
    }

    fun renderDetail(campaignId: String) {
        val campaign = store.campaign(campaignId)
        val page = activity.layoutInflater.inflate(R.layout.screen_detail, content, true)
        val status = if (campaign.archived) "ĐÃ KẾT THÚC"
        else "ĐỢT HỖ TRỢ · ${campaign.meal.uppercase(Locale.forLanguageTag("vi"))}"
        UiUtils.text(page, R.id.detail_status, status)
        UiUtils.text(page, R.id.page_title, campaign.title)
        UiUtils.text(page, R.id.detail_date, "${campaign.dayLabel()} · ${campaign.date()}")
        UiUtils.text(page, R.id.detail_time, campaign.time)
        UiUtils.text(page, R.id.detail_location, campaign.location)
        val schedule = campaign.schedule?.display() ?: "Hạn đăng ký: ${campaign.deadline}"
        val contact = listOf(campaign.contactName, campaign.contactDetails)
            .filter { it.isNotBlank() }.joinToString("\n").ifBlank { "Chưa có thông tin đầu mối." }
        UiUtils.text(page, R.id.detail_registration_info,
            "$schedule\n\nĐầu mối: $contact\nSố suất xác nhận cung cấp: ${campaign.confirmed}.")
        UiUtils.text(page, R.id.detail_rules, campaign.rules)
        UiUtils.click(page, R.id.contact_action) {
            UiUtils.info(activity, "Đầu mối hỗ trợ", contact)
        }
        val reg = store.mine(campaign.id)
        when {
            reg != null -> {
                UiUtils.visible(page, R.id.detail_registered, true)
                UiUtils.text(page, R.id.detail_my_status, DemoStore.statusLabel(reg.status))
                UiUtils.text(
                    page, R.id.detail_ticket_action,
                    if (reg.status == DemoStore.ALLOCATED) "Xem mã nhận suất" else "Xem đăng ký của tôi"
                )
                UiUtils.click(page, R.id.detail_ticket_action) { onOpenTicket(reg) }
            }
            campaign.registrationOpen -> {
                UiUtils.visible(page, R.id.detail_open, true)
                UiUtils.click(page, R.id.register_action) { onNavigate("form") }
            }
            else -> UiUtils.visible(page, R.id.detail_closed, true)
        }
    }

    fun renderForm(campaignId: String, onRegistered: (String) -> Unit) {
        val campaign = store.campaign(campaignId)
        val form = activity.layoutInflater.inflate(R.layout.screen_form, content, true)
        UiUtils.text(form, R.id.form_title, "Đăng ký nhận suất")
        UiUtils.text(form, R.id.form_context, "${campaign.title}\n${campaign.date()} · ${campaign.time}\n1 suất / người chăm sóc")
        val name = bindField(form, R.id.input_name, "name", "", campaignId)
        val phone = bindField(form, R.id.input_phone, "phone", "", campaignId)
        val note = bindField(form, R.id.input_note, "note", "", campaignId)
        val consentBox = bindConsent(form, R.id.consent, campaignId)

        UiUtils.click(form, R.id.submit_form) {
            if (!validName(name) || !validPhone(phone)) return@click
            if (!consentBox.isChecked) {
                UiUtils.info(activity, "Cần sự đồng ý", "Vui lòng đọc và đồng ý phần cung cấp thông tin trước khi gửi.")
                return@click
            }
            actions.register(campaign.id, name.text.toString().trim(), phone.text.toString().trim(),
                note.text.toString().trim(), assisted = false) { id ->
                drafts.remove(draftKey(campaignId))
                fields.clear()
                setConsent(null)
                onRegistered(id)
            }
        }
    }

    fun renderMyRegistrations(filter: Int, onFilterChange: (Int) -> Unit) {
        val page = activity.layoutInflater.inflate(R.layout.screen_my_registrations, content, true)
        UiUtils.visible(page, R.id.open_notifications, actions.connected)
        UiUtils.click(page, R.id.open_notifications) { onNavigate("notifications") }
        val filters = page.findViewById<LinearLayout>(R.id.registration_filters)
        val list = page.findViewById<LinearLayout>(R.id.registration_list)
        UiUtils.chip(activity.layoutInflater, filters, "Hiện tại", filter != 9) { onFilterChange(0) }
        UiUtils.chip(activity.layoutInflater, filters, "Lịch sử", filter == 9) { onFilterChange(9) }

        for (registration in store.registrations) {
            if (!registration.mine) continue
            val campaign = store.campaignOrNull(registration.campaignId)
            val history = campaign?.archived == true || registration.status in setOf(
                DemoStore.RECEIVED, DemoStore.CANCELLED, DemoStore.NOT_COLLECTED, DemoStore.EXPIRED
            )
            if ((filter == 9) != history) continue
            val card = UiUtils.inflate(activity.layoutInflater, R.layout.item_my_registration, list)
            UiUtils.status(card, R.id.registration_status, registration.status)
            UiUtils.text(card, R.id.registration_title, campaign?.title ?: "Đợt hỗ trợ")
            UiUtils.text(card, R.id.registration_time, campaign?.let { "${it.date()} · ${it.time}" }.orEmpty())
            val source = if (registration.assisted) "Được đăng ký hộ" else "Tự đăng ký"
            UiUtils.text(card, R.id.registration_source, "1 suất · $source")
            UiUtils.text(
                card, R.id.registration_action,
                if (registration.status == DemoStore.ALLOCATED) "Mở mã nhận suất  →" else "Xem trạng thái  →"
            )
            UiUtils.click(card, R.id.registration_action) { onOpenTicket(registration) }
        }
        if (list.childCount == 0) {
            UiUtils.empty(activity.layoutInflater, list, "Chưa có đăng ký", "Chọn một đợt hỗ trợ phù hợp để gửi đăng ký nhận suất.")
            UiUtils.visible(page, R.id.find_campaign_action, true)
            UiUtils.click(page, R.id.find_campaign_action) {
                onFilterChange(0)
                onSwitchTab(0)
            }
        }
    }

    fun renderTicket(registrationId: String) {
        val registration = store.registration(registrationId)
        if (registration == null) {
            val msg = activity.layoutInflater.inflate(R.layout.item_message, content, true)
            UiUtils.text(msg, R.id.message_text, "Không tìm thấy đăng ký.")
            return
        }
        val campaign = store.campaignOrNull(registration.campaignId)
        val page = activity.layoutInflater.inflate(R.layout.screen_ticket, content, true)
        val label = DemoStore.statusLabel(registration.status)
        UiUtils.text(page, R.id.page_title, if (registration.status == DemoStore.ALLOCATED) "Suất ăn đã sẵn sàng" else label)
        UiUtils.text(page, R.id.page_subtitle, campaign?.title ?: "Đợt hỗ trợ")
        UiUtils.text(page, R.id.ticket_status, label)
        val ticketContent = page.findViewById<LinearLayout>(R.id.ticket_content)
        when (registration.status) {
            DemoStore.ALLOCATED -> {
                if (registration.code.isEmpty()) {
                    UiUtils.empty(activity.layoutInflater, ticketContent, "Mã chưa tải được", "Làm mới dữ liệu để lấy mã nhận.")
                    return
                }
                activity.layoutInflater.inflate(R.layout.ticket_allocated, ticketContent, true)
                ticketContent.findViewById<QrView>(R.id.ticket_qr).setPayload(registration.code)
                UiUtils.text(ticketContent, R.id.ticket_code, registration.code)
                UiUtils.click(ticketContent, R.id.copy_code_action) {
                    activity.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("Mã nhận suất", registration.code))
                    UiUtils.toast(activity, "Đã sao chép mã nhận.")
                }
            }
            DemoStore.PENDING, DemoStore.WAITING -> {
                activity.layoutInflater.inflate(R.layout.ticket_pending, ticketContent, true)
                UiUtils.text(
                    page, R.id.pending_title,
                    when {
                        registration.status == DemoStore.WAITING -> "Bạn đang ở danh sách chờ"
                        registration.reviewed -> "Hồ sơ đã xét đạt, đang chờ phân bổ"
                        !registration.complete -> "Hồ sơ còn cần bổ sung"
                        else -> "Đăng ký đang được kiểm tra"
                    }
                )
            }
            else -> {
                activity.layoutInflater.inflate(R.layout.ticket_inactive, ticketContent, true)
                UiUtils.text(
                    page, R.id.inactive_text,
                    when (registration.status) {
                        DemoStore.RECEIVED -> "Suất ăn đã được ghi nhận giao. Mã không còn hiệu lực."
                        DemoStore.REJECTED -> "Hồ sơ không đủ điều kiện nhận suất."
                        DemoStore.NOT_COLLECTED -> "Đợt đã đóng và suất đã cấp chưa được nhận. Mã đã hết hiệu lực."
                        DemoStore.EXPIRED -> "Đợt đã đóng trước khi hồ sơ được cấp suất."
                        else -> "Đăng ký đã hủy. Mã không còn hiệu lực."
                    }
                )
            }
        }
        UiUtils.text(page, R.id.ticket_time, campaign?.let { "${it.date()} · ${it.time}" }.orEmpty())
        UiUtils.text(page, R.id.ticket_location, campaign?.location.orEmpty())
        if (actions.connected && registration.status == DemoStore.PENDING && !registration.complete && registration.mine) {
            UiUtils.visible(page, R.id.complete_registration_action, true)
            UiUtils.click(page, R.id.complete_registration_action) {
                AlertDialog.Builder(activity).setTitle("Xác nhận đã bổ sung đủ thông tin?")
                    .setNegativeButton("Quay lại", null)
                    .setPositiveButton("Xác nhận") { _, _ ->
                        actions.action("complete_registration", "p_registration_id" to registration.id,
                            "p_note" to registration.note) { onRenderRequest() }
                    }.show()
            }
        }
        if (registration.status in setOf(DemoStore.PENDING, DemoStore.WAITING, DemoStore.ALLOCATED)) {
            UiUtils.visible(page, R.id.cancel_registration_action, true)
            UiUtils.click(page, R.id.cancel_registration_action) {
                AlertDialog.Builder(activity)
                    .setTitle("Hủy đăng ký suất ăn?")
                    .setMessage("Đơn vị tổ chức có thể sắp xếp suất cho người đang chờ. Mã nhận của bạn sẽ hết hiệu lực.")
                    .setNegativeButton("Giữ đăng ký", null)
                    .setPositiveButton("Xác nhận hủy") { _, _ ->
                        if (actions.connected) {
                            actions.action("cancel_registration", "p_registration_id" to registration.id) { onRenderRequest() }
                        } else {
                            registration.status = DemoStore.CANCELLED
                            (store as DemoStore).save()
                            onRenderRequest()
                        }
                    }
                    .show()
            }
        }
    }

    private fun bindField(root: View, id: Int, key: String, fallback: String, campaignId: String): EditText {
        val input = root.findViewById<EditText>(id)
        fields[key] = input
        input.setText(drafts.getBundle(draftKey(campaignId))?.getString(key, fallback) ?: fallback)
        input.isSaveEnabled = false
        return input
    }

    private fun bindConsent(root: View, id: Int, campaignId: String): CheckBox {
        val box = root.findViewById<CheckBox>(id)
        setConsent(box)
        drafts.getBundle(draftKey(campaignId))?.let { box.isChecked = it.getBoolean("consent") }
        return box
    }

    private fun validName(input: EditText): Boolean {
        if (input.text.toString().trim().length >= 2) return true
        input.error = "Nhập tên có ít nhất 2 ký tự"
        input.requestFocus()
        return false
    }

    private fun validPhone(input: EditText): Boolean {
        val value = input.text.toString().replace(Regex("[\\s.-]"), "")
        if (value.matches(Regex("(0[0-9]{9}|\\+84[0-9]{9})"))) return true
        input.error = "Nhập số gồm 10 chữ số bắt đầu bằng 0 hoặc +84"
        input.requestFocus()
        return false
    }
}
