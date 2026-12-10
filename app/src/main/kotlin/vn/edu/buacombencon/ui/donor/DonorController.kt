package vn.edu.buacombencon.ui.donor

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import org.json.JSONObject
import vn.edu.buacombencon.DemoStore
import vn.edu.buacombencon.R
import vn.edu.buacombencon.ScreenData
import vn.edu.buacombencon.data.RepositoryProvider
import vn.edu.buacombencon.ui.shell.MealActions
import vn.edu.buacombencon.ui.shell.UiUtils
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

internal class DonorController(
    private val activity: Activity,
    private val store: ScreenData,
    private val actions: MealActions,
    private val content: LinearLayout,
    private val drafts: Bundle,
    private val fields: MutableMap<String, EditText>,
    private val spinners: MutableMap<String, Spinner>,
    private val setConsent: (CheckBox?) -> Unit,
    private val onNavigate: (String) -> Unit,
    private val onSwitchTab: (Int) -> Unit,
    private val onChooseCampaign: (View, Boolean) -> String?,
    private val draftKey: () -> String,
    private val onEditProfile: () -> Unit = {}
) {
    fun renderDonorHome() {
        val page = activity.layoutInflater.inflate(R.layout.screen_donor_home, content, true)
        val list = page.findViewById<LinearLayout>(R.id.donor_campaign_list)
        for (campaign in store.campaigns) {
            if (campaign.archived) continue
            val card = UiUtils.inflate(activity.layoutInflater, R.layout.item_donor_campaign, list)
            UiUtils.text(card, R.id.campaign_title, campaign.title)
            UiUtils.text(card, R.id.campaign_time, "${campaign.date()} · ${campaign.meal}")
            UiUtils.metrics(card, arrayOf("Cam kết", "Đã xác nhận"), intArrayOf(campaign.pledged, campaign.confirmed))
            UiUtils.click(card, R.id.pledge_action) {
                onNavigate("pledge:${campaign.id}")
            }
        }
    }

    fun renderPledge(campaignId: String) {
        val campaign = store.campaign(campaignId)
        val page = activity.layoutInflater.inflate(R.layout.screen_pledge, content, true)
        UiUtils.text(page, R.id.page_subtitle, "${campaign.title} · ${campaign.date()}")
        val name = bindField(page, R.id.donor_name, "donor_name", "")
        val phone = bindField(page, R.id.donor_phone, "donor_phone", "")
        if (actions.connected) {
            name.setText(store.profileName)
            phone.setText(store.profilePhone)
            name.isEnabled = false
            phone.isEnabled = false
        }
        val quantity = bindField(page, R.id.pledge_quantity, "quantity", "10")
        val cadence = bindSpinner(
            page, R.id.pledge_cadence, "cadence",
            arrayOf("Theo đợt", "Mong muốn theo tuần", "Mong muốn theo tháng")
        )
        val consentBox = bindConsent(page, R.id.pledge_consent)
        UiUtils.click(page, R.id.submit_pledge) {
            val nameVal = name.text.toString().trim()
            val phoneVal = phone.text.toString().trim()
            val cleanPhone = phoneVal.replace(Regex("[\\s.-]"), "")
            val validPhone = cleanPhone.matches(Regex("(0[0-9]{9}|\\+84[0-9]{9})"))

            if (actions.connected && (nameVal.length < 2 || !validPhone)) {
                AlertDialog.Builder(activity)
                    .setTitle("Cần bổ sung thông tin liên hệ")
                    .setMessage("Tài khoản Nhà hảo tâm cần tên hiển thị và số điện thoại hợp lệ để điều phối viên liên hệ xác nhận cam kết.")
                    .setNegativeButton("Để sau", null)
                    .setPositiveButton("Cập nhật liên hệ") { _, _ -> onEditProfile() }
                    .show()
                return@click
            }

            if (nameVal.length < 2) {
                name.error = "Nhập tên có ít nhất 2 ký tự"
                return@click
            }
            if (!validPhone) {
                phone.error = "Nhập số gồm 10 chữ số bắt đầu bằng 0 hoặc +84"
                return@click
            }
            val count = quantity.text.toString().trim().toIntOrNull() ?: -1
            if (count !in 1..1000) {
                quantity.error = "Nhập từ 1 đến 1.000 suất"
                return@click
            }
            if (!consentBox.isChecked) {
                UiUtils.info(activity, "Cần sự đồng ý", "Vui lòng đồng ý để đơn vị liên hệ về đăng ký.")
                return@click
            }

            val currentDraft = drafts.getBundle(draftKey()) ?: Bundle()
            val requestId = currentDraft.getString("request_id")?.takeIf { it.isNotBlank() }
                ?: UUID.randomUUID().toString().also { generated ->
                    currentDraft.putString("request_id", generated)
                    drafts.putBundle(draftKey(), currentDraft)
                }

            fun done() {
                drafts.remove(draftKey())
                fields.clear()
                spinners.clear()
                setConsent(null)
                onSwitchTab(1)
                UiUtils.info(
                    activity, "Đã ghi nhận cam kết",
                    "Cam kết đang chờ điều phối viên xác nhận. Số suất xác nhận cung cấp chỉ tăng khi điều phối viên duyệt."
                )
            }

            val frequency = cadence.selectedItem.toString()
            if (actions.connected) {
                actions.saveCommitment(campaign.id, count, frequency, requestId) { done() }
            } else {
                if (store.donorPledged > 0) {
                    val old = store.campaign(store.donorCampaign)
                    old.pledged = maxOf(0, old.pledged - store.donorPledged)
                }
                campaign.pledged += count
                store.donorPledged = count
                store.donorCampaign = campaign.id
                store.donorCadence = frequency
                (store as DemoStore).save()
                done()
            }
        }
    }

    fun renderCommitments() {
        val page = activity.layoutInflater.inflate(R.layout.screen_commitments, content, true)
        if (actions.connected) {
            if (store.commitments.isEmpty()) {
                UiUtils.empty(
                    activity.layoutInflater, page.findViewById(R.id.commitment_empty), "Bắt đầu từ một bữa ăn",
                    "Chọn một đợt phù hợp và gửi mong muốn đồng hành."
                )
                UiUtils.visible(page, R.id.commitment_browse_action, true)
                UiUtils.click(page, R.id.commitment_browse_action) { onSwitchTab(0) }
                return
            }
            UiUtils.visible(page, R.id.commitment_details, true)
            UiUtils.visible(page, R.id.commitment_demo_card, false)
            val listContainer = page.findViewById<LinearLayout>(R.id.commitment_list)
            listContainer.visibility = View.VISIBLE
            listContainer.removeAllViews()

            val dp = activity.resources.displayMetrics.density
            for (item in store.commitments) {
                val campaign = store.campaignOrNull(item.campaignId)
                val card = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundResource(R.drawable.card_white)
                    val pad = (18 * dp).toInt()
                    setPadding(pad, pad, pad, pad)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = (12 * dp).toInt() }
                }

                val statusView = TextView(activity).apply {
                    text = item.statusLabel().uppercase()
                    textSize = 11f
                    setTextColor(
                        when (item.status) {
                            "CONFIRMED" -> activity.getColor(R.color.green)
                            "REJECTED", "CANCELLED" -> 0xFFB42318.toInt()
                            else -> activity.getColor(R.color.ui_orange)
                        }
                    )
                    typeface = UiUtils.typeface(true)
                }

                val qtyView = TextView(activity).apply {
                    text = if (item.confirmedQuantity > 0) {
                        "Đề nghị ${item.quantity} suất · Đã xác nhận ${item.confirmedQuantity} suất"
                    } else {
                        "Đề nghị ${item.quantity} suất"
                    }
                    textSize = 17f
                    setTextColor(activity.getColor(R.color.ink))
                    typeface = UiUtils.typeface(true)
                    setPadding(0, (8 * dp).toInt(), 0, 0)
                }

                val titleView = TextView(activity).apply {
                    val datePart = campaign?.date()?.let { " · $it" }.orEmpty()
                    text = "${campaign?.title ?: item.campaignId}$datePart · ${item.cadence}"
                    textSize = 13f
                    setTextColor(activity.getColor(R.color.muted))
                    setPadding(0, (4 * dp).toInt(), 0, 0)
                }

                card.addView(statusView)
                card.addView(qtyView)
                card.addView(titleView)

                if (item.reviewNote.isNotBlank()) {
                    val noteView = TextView(activity).apply {
                        text = "Ghi chú điều phối: ${item.reviewNote}"
                        textSize = 13f
                        setTextColor(activity.getColor(R.color.ink))
                        setPadding(0, (6 * dp).toInt(), 0, 0)
                    }
                    card.addView(noteView)
                }
                listContainer.addView(card)
            }

            UiUtils.visible(page, R.id.commitment_browse_action, true)
            UiUtils.text(page, R.id.commitment_browse_action, "Gửi cam kết mới")
            UiUtils.click(page, R.id.commitment_browse_action) { onSwitchTab(0) }
            UiUtils.click(page, R.id.commitment_report_action) { onSwitchTab(2) }
            return
        }

        if (store.donorPledged == 0) {
            UiUtils.empty(
                activity.layoutInflater, page.findViewById(R.id.commitment_empty), "Bắt đầu từ một bữa ăn",
                "Chọn một đợt phù hợp và gửi mong muốn đồng hành."
            )
            UiUtils.visible(page, R.id.commitment_browse_action, true)
            UiUtils.click(page, R.id.commitment_browse_action) { onSwitchTab(0) }
            return
        }
        UiUtils.visible(page, R.id.commitment_details, true)
        UiUtils.visible(page, R.id.commitment_demo_card, true)
        val campaign = store.campaign(store.donorCampaign)
        UiUtils.text(page, R.id.commitment_quantity, "${store.donorPledged} suất ăn")
        UiUtils.text(page, R.id.commitment_title, campaign.title)
        UiUtils.text(page, R.id.commitment_time, "${campaign.date()} · ${store.donorCadence}")
        UiUtils.click(page, R.id.commitment_edit_action) {
            onNavigate("pledge:${campaign.id}")
        }
        UiUtils.click(page, R.id.commitment_report_action) { onSwitchTab(2) }
    }

    fun renderReports(
        onEditSupply: ((DemoStore.Campaign) -> Unit)?,
        onReport: ((DemoStore.Campaign) -> Unit)? = null,
        onClosedReport: ((DemoStore.Campaign, LinearLayout) -> Unit)? = null
    ) {
        val page = activity.layoutInflater.inflate(R.layout.screen_reports, content, true)
        val container = page.findViewById<LinearLayout>(R.id.report_container)
        if (actions.connected && onEditSupply == null) {
            UiUtils.text(page, R.id.page_subtitle, "Báo cáo tổng hợp đã công bố")
            UiUtils.visible(page, R.id.campaign_picker, false)
            bindPublishedReports(page, container)
            return
        }
        if (actions.connected) {
            UiUtils.text(page, R.id.page_subtitle, "Chọn đợt để xem số liệu, bản chốt và lịch sử điều chỉnh.")
        }
        val selected = onChooseCampaign(page, true)
        if (selected == null) {
            UiUtils.empty(activity.layoutInflater, container, "Chưa có báo cáo công bố", "Báo cáo xuất hiện sau khi đối chiếu đợt.")
            return
        }
        val campaign = store.campaign(selected)
        if (actions.connected && campaign.closed && onClosedReport != null) {
            onClosedReport(campaign, container)
            return
        }
        if (!campaign.closed) renderReportCard(container, campaign)
        if (onEditSupply != null && (!actions.connected || !campaign.archived)) {
            UiUtils.visible(page, R.id.report_edit_action, true)
            UiUtils.click(page, R.id.report_edit_action) { onEditSupply(campaign) }
        }
        if (actions.connected && onReport != null && (!campaign.archived || campaign.closed)) {
            UiUtils.visible(page, R.id.report_workflow_action, true)
            UiUtils.text(page, R.id.report_workflow_action,
                if (campaign.closed) "Xem bản chốt và công bố" else "Đối chiếu cuối đợt")
            UiUtils.click(page, R.id.report_workflow_action) { onReport(campaign) }
        }
    }

    fun renderImpact() {
        val page = activity.layoutInflater.inflate(R.layout.screen_impact, content, true)
        UiUtils.visible(page, R.id.impact_preview, !actions.connected)
        val container = page.findViewById<LinearLayout>(R.id.impact_report)
        if (actions.connected) bindPublishedReports(page, container)
        else renderReportCard(container, store.campaign("c0"))
    }

    private var publishedReportsContainer: LinearLayout? = null
    private var publishedReportsKey: String? = null

    private fun bindPublishedReports(page: View, container: LinearLayout) {
        publishedReportsContainer = container
        publishedReportsKey = null
        UiUtils.visible(page, R.id.refresh_reports_action, true)
        UiUtils.click(page, R.id.refresh_reports_action) { loadPublishedReports(container) }
        loadPublishedReports(container)
    }

    private fun loadPublishedReports(container: LinearLayout) {
        val remote = checkNotNull(RepositoryProvider.remote)
        actions.run(remote::publishedCampaignReports, onError = { error ->
            if (!container.isAttachedToWindow) return@run
            publishedReportsKey = null
            container.removeAllViews()
            val retry = UiUtils.inflate(activity.layoutInflater, R.layout.item_empty, container)
            UiUtils.text(retry, R.id.empty_title, "Chưa tải được báo cáo")
            val message = if (error is java.net.SocketTimeoutException) {
                "Supabase phản hồi quá chậm. Bạn có thể thử tải lại báo cáo."
            } else error.message.orEmpty()
            UiUtils.text(retry, R.id.empty_subtitle, message)
            UiUtils.visible(retry, R.id.empty_retry, true)
            UiUtils.click(retry, R.id.empty_retry) {
                container.removeAllViews()
                loadPublishedReports(container)
            }
        }) { reports ->
            showPublishedReports(container, reports)
        }
    }

    fun pollPublishedReports() {
        val remote = RepositoryProvider.remote ?: return
        val container = publishedReportsContainer?.takeIf { it.isAttachedToWindow } ?: return
        actions.poll(remote::publishedCampaignReports) { reports -> showPublishedReports(container, reports) }
    }

    private fun showPublishedReports(container: LinearLayout, reports: org.json.JSONArray) {
        if (!container.isAttachedToWindow) return
        val key = reports.toString()
        if (key == publishedReportsKey) return
        publishedReportsKey = key
        container.removeAllViews()
        if (reports.length() == 0) {
            UiUtils.empty(activity.layoutInflater, container, "Chưa có báo cáo công bố", "Báo cáo xuất hiện sau khi đơn vị công bố.")
        }
        for (index in 0 until reports.length()) renderPublishedCard(container, reports.getJSONObject(index))
    }

    private fun renderPublishedCard(parent: LinearLayout, report: JSONObject) {
        val card = UiUtils.inflate(activity.layoutInflater, R.layout.item_report, parent)
        val historical = report.getBoolean("historical")
        val status = if (historical) "BÁO CÁO LỊCH SỬ" else "ĐÃ CÔNG BỐ · PHIÊN BẢN ${report.getInt("version")}"
        val date = LocalDate.parse(report.getString("event_date")).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
        UiUtils.text(card, R.id.report_status, status)
        UiUtils.text(card, R.id.report_title, report.getString("title"))
        UiUtils.text(card, R.id.report_time, "$date · ${report.getString("meal")}")
        fillFigures(card, intArrayOf(report.getInt("pledged"), report.getInt("confirmed"), report.getInt("prepared"),
            report.getInt("received"), report.getInt("remaining")))
        UiUtils.text(card, R.id.report_uncollected, if (report.isNull("not_collected")) "Không đến nhận · Chưa có dữ liệu"
            else "Không đến nhận · ${report.getInt("not_collected")}")
        UiUtils.visible(card, R.id.report_uncollected, true)
        val note = report.getString("public_note")
        UiUtils.visible(card, R.id.report_note_title, note.isNotEmpty())
        UiUtils.visible(card, R.id.report_note, note.isNotEmpty())
        UiUtils.text(card, R.id.report_note_title, "Ghi chú của đơn vị")
        UiUtils.text(card, R.id.report_note, note)
        UiUtils.visible(card, R.id.report_live_note, false)
    }

    fun renderReportCard(parent: LinearLayout, campaign: DemoStore.Campaign) {
        val card = activity.layoutInflater.inflate(R.layout.item_report, parent, true)
        UiUtils.text(card, R.id.report_status, (if (campaign.archived) "ĐÃ ĐỐI CHIẾU" else "ĐANG CẬP NHẬT") + if (actions.connected) "" else " · MẪU")
        UiUtils.text(card, R.id.report_title, campaign.title)
        UiUtils.text(card, R.id.report_time, "${campaign.date()} · ${campaign.meal}")
        val received = store.received(campaign)
        fillFigures(card, intArrayOf(
            campaign.pledged, campaign.confirmed, campaign.prepared, received,
            maxOf(0, campaign.prepared - received)
        ))
        UiUtils.text(card, R.id.report_note_title, if (campaign.archived) "Ghi chú sau buổi phát" else "Ghi chú của đơn vị")
        UiUtils.text(card, R.id.report_note, campaign.note)
        UiUtils.visible(card, R.id.report_live_note, !campaign.archived)
    }

    private fun fillFigures(card: View, values: IntArray) {
        val ids = intArrayOf(R.id.stat_0, R.id.stat_1, R.id.stat_2, R.id.stat_3, R.id.stat_4)
        for (index in ids.indices) UiUtils.text(card, ids[index], values[index].toString())
        val progress = card.findViewById<ProgressBar>(R.id.report_progress)
        progress.max = maxOf(1, values[2])
        progress.progress = values[3]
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

    private fun bindConsent(root: View, id: Int): CheckBox {
        val box = root.findViewById<CheckBox>(id)
        setConsent(box)
        drafts.getBundle(draftKey())?.let { box.isChecked = it.getBoolean("consent") }
        return box
    }
}
