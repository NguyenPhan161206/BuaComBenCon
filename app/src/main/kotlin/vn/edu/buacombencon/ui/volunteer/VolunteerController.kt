package vn.edu.buacombencon.ui.volunteer

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import java.io.IOException
import vn.edu.buacombencon.DemoStore
import vn.edu.buacombencon.R
import vn.edu.buacombencon.data.RepositoryProvider
import vn.edu.buacombencon.ui.shell.MealActions
import vn.edu.buacombencon.ui.shell.UiUtils
import vn.edu.buacombencon.ScreenData

internal class VolunteerController(
    private val activity: Activity,
    private val store: ScreenData,
    private val actions: MealActions,
    private val content: LinearLayout,
    private val drafts: Bundle,
    private val fields: MutableMap<String, EditText>,
    private val draftKey: () -> String,
    private val onChooseCampaign: (View, Boolean) -> String?,
    private val onScan: ((String) -> Unit)?,
    private val onRenderRequest: () -> Unit
) {
    private val ticketFormat = Regex("(?:[0-9A-Fa-f]{12}|BC[0-9]{4})")

    fun renderDistribution() {
        val page = activity.layoutInflater.inflate(R.layout.screen_distribution, content, true)
        val selected = onChooseCampaign(page, false) ?: return
        val campaign = store.campaign(selected)
        if (actions.connected) {
            UiUtils.text(page, R.id.page_subtitle, "${campaign.date()} · ${campaign.time}\n${campaign.location}")
        }
        val received = store.received(campaign)
        UiUtils.metrics(
            page, arrayOf("Thực chuẩn bị", "Đã trao", "Chưa trao"),
            intArrayOf(campaign.prepared, received, maxOf(0, campaign.prepared - received))
        )
        val codeInput = bindField(page, R.id.claim_code, "claim_code", "")
        if (onScan != null) {
            UiUtils.visible(page, R.id.scan_ticket_action, true)
            UiUtils.click(page, R.id.scan_ticket_action) { onScan.invoke(campaign.id) }
        }
        UiUtils.click(page, R.id.check_code_action) {
            val code = codeInput.text.toString().trim()
            if (code.isBlank()) {
                codeInput.error = "Nhập mã nhận suất."
            } else {
                checkRemoteCode(code, campaign, "SHORT_CODE")
            }
        }
        UiUtils.click(page, R.id.distribution_help_action) {
            UiUtils.info(
                activity, "Hỗ trợ tại điểm phát",
                "Nếu không có mã, mã sai hoặc mất kết nối, chuyển đến bàn điều phối. Dùng danh sách dự phòng theo quy trình của đơn vị; chỉ cập nhật đã giao sau khi thông tin được kiểm tra."
            )
        }
    }

    fun verifyScannedTicket(campaignId: String, code: String) {
        val campaign = store.campaigns.firstOrNull { it.id == campaignId && !it.archived } ?: return
        if (!ticketFormat.matches(code)) {
            UiUtils.info(activity, "QR không hợp lệ", "Hãy quét mã trên vé nhận suất hoặc nhập mã ngắn.")
            return
        }
        checkRemoteCode(code, campaign, "QR_SCAN")
    }

    private fun checkRemoteCode(code: String, campaign: DemoStore.Campaign, method: String) {
        val remote = checkNotNull(RepositoryProvider.remote)
        actions.run({ remote.rpc("verify_ticket", "p_ticket_code" to code, "p_campaign_id" to campaign.id) }) { result ->
            if (result.getBoolean("valid")) {
                AlertDialog.Builder(activity).setTitle("Mã hợp lệ · 1 suất ăn")
                    .setMessage("${result.getString("recipient_name")}\n${campaign.title}\n\nChỉ xác nhận sau khi đã giao suất.")
                    .setNegativeButton("Chưa giao", null)
                    .setPositiveButton("Đã giao suất") { _, _ -> confirmRemoteHandover(code, campaign.id, method) }
                    .show()
            } else {
                UiUtils.info(activity, "Cần kiểm tra lại", result.getString("error"))
            }
        }
    }

    private fun confirmRemoteHandover(code: String, campaignId: String, method: String) {
        actions.action("confirm_handover", "p_ticket_code" to code, "p_campaign_id" to campaignId,
            "p_verification_method" to method,
            onError = { error ->
                if (error is IOException) {
                    AlertDialog.Builder(activity).setTitle("Chưa xác định đã lưu giao nhận")
                        .setMessage("Giữ nguyên lượt giao. Có thể gửi lại xác nhận cho cùng mã để đối chiếu với server.")
                        .setNegativeButton("Để sau", null)
                        .setPositiveButton("Đối chiếu lại") { _, _ -> confirmRemoteHandover(code, campaignId, method) }
                        .show()
                } else {
                    actions.showError(error)
                }
            }
        ) { result ->
            UiUtils.toast(activity, if (result.getBoolean("already_recorded"))
                "Lượt giao này đã được ghi nhận trước đó." else "Đã ghi nhận giao 1 suất.")
            onRenderRequest()
        }
    }

    fun renderHandedOver() {
        val page = activity.layoutInflater.inflate(R.layout.screen_handed_over, content, true)
        val selected = onChooseCampaign(page, false) ?: return
        val campaign = store.campaign(selected)
        UiUtils.text(page, R.id.handover_total, "${store.received(campaign)} suất đã trao")
        UiUtils.text(page, R.id.handover_campaign, campaign.title)
        val list = page.findViewById<LinearLayout>(R.id.handed_over_list)
        if (actions.connected) {
            for (time in store.handoverTimes[campaign.id].orEmpty()) {
                val card = UiUtils.inflate(activity.layoutInflater, R.layout.item_handed_over, list)
                UiUtils.text(card, R.id.recipient_name, "Đã giao 1 suất")
                UiUtils.text(card, R.id.recipient_code, time)
            }
        }
        for (registration in store.inCampaign(campaign.id)) {
            if (registration.status != DemoStore.RECEIVED) continue
            val card = UiUtils.inflate(activity.layoutInflater, R.layout.item_handed_over, list)
            UiUtils.text(card, R.id.recipient_name, registration.name)
            UiUtils.text(card, R.id.recipient_code, "${registration.code} · Đã dùng · 1 suất")
        }
        if (list.childCount == 0) {
            UiUtils.empty(activity.layoutInflater, list, "Chưa có lượt giao", "Các lượt đã xác nhận sẽ xuất hiện ở đây.")
        }
    }

    fun renderHelp() {
        val page = activity.layoutInflater.inflate(R.layout.screen_help, content, true)
        UiUtils.click(page, R.id.help_contact_action) {
            UiUtils.info(
                activity, "Bàn điều phối",
                "Liên hệ bàn điều phối tại điểm phát của đợt bạn đang phụ trách."
            )
        }
    }

    private fun bindField(root: View, id: Int, key: String, fallback: String): EditText {
        val input = root.findViewById<EditText>(id)
        fields[key] = input
        input.setText(drafts.getBundle(draftKey())?.getString(key, fallback) ?: fallback)
        input.isSaveEnabled = false
        return input
    }
}
