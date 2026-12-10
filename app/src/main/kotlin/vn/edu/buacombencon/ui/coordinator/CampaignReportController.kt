package vn.edu.buacombencon.ui.coordinator

import android.app.Activity
import android.app.AlertDialog
import android.text.InputFilter
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import vn.edu.buacombencon.R
import vn.edu.buacombencon.DemoStore
import vn.edu.buacombencon.data.RepositoryProvider
import vn.edu.buacombencon.data.remote.SupabaseRepository
import vn.edu.buacombencon.domain.model.parseServerTimestamp
import vn.edu.buacombencon.ui.shell.MealActions
import vn.edu.buacombencon.ui.shell.UiUtils
import java.net.SocketTimeoutException
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

internal class CampaignReportController(
    private val activity: Activity,
    private val actions: MealActions,
    private val onClosed: () -> Unit
) {
    private val labels = linkedMapOf(
        "pledged" to "Cam kết", "confirmed" to "Đã xác nhận", "prepared" to "Thực chuẩn bị",
        "received" to "Đã trao", "remaining" to "Chưa trao", "not_collected" to "Không đến nhận"
    )
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy")
        .withZone(ZoneId.of("Asia/Ho_Chi_Minh"))

    fun open(campaign: DemoStore.Campaign) {
        if (campaign.closed) {
            loadReport(campaign)
        } else {
            read({ it.previewCampaignReport(campaign.id) }) { preview -> showClosingPreview(campaign, preview) }
        }
    }

    fun renderClosedReport(campaign: DemoStore.Campaign, container: LinearLayout) {
        fun load() {
            val remote = checkNotNull(RepositoryProvider.remote)
            actions.run({ remote.campaignReport(campaign.id) }, onError = { error ->
                if (!container.isAttachedToWindow) return@run
                container.removeAllViews()
                val retry = UiUtils.inflate(activity.layoutInflater, R.layout.item_empty, container)
                UiUtils.text(retry, R.id.empty_title, "Chưa tải được bản chốt")
                UiUtils.text(retry, R.id.empty_subtitle,
                    if (error is SocketTimeoutException) "Supabase phản hồi quá chậm." else error.message.orEmpty())
                UiUtils.visible(retry, R.id.empty_retry, true)
                UiUtils.click(retry, R.id.empty_retry, ::load)
            }) { report ->
                if (!container.isAttachedToWindow) return@run
                val current = report.getJSONArray("versions").getJSONObject(0)
                val version = current.getInt("version")
                container.removeAllViews()
                val panel = UiUtils.inflate(activity.layoutInflater, R.layout.item_closed_campaign_report, container)
                UiUtils.text(panel, R.id.closed_report_status,
                    "Bản chốt · Phiên bản $version\n${publicationStatus(report)}")
                UiUtils.text(panel, R.id.closed_report_figures, figures(current))
                UiUtils.click(panel, R.id.closed_report_view) { showVersion(campaign, current) }
                UiUtils.click(panel, R.id.closed_report_edit) { chooseRevision(campaign, report, current, ::load) }
                UiUtils.click(panel, R.id.closed_report_history) { history(campaign, report, true) }
                UiUtils.click(panel, R.id.closed_report_preview) { publishPreview(campaign, report, current, ::load) }
            }
        }
        load()
    }

    private fun read(load: (SupabaseRepository) -> JSONObject, onSuccess: (JSONObject) -> Unit) {
        val remote = checkNotNull(RepositoryProvider.remote)
        actions.run({ load(remote) }, onError = { error ->
            if (error is SocketTimeoutException) {
                AlertDialog.Builder(activity).setTitle("Chưa tải được báo cáo")
                    .setMessage("Supabase phản hồi quá chậm. Bạn có thể thử tải lại báo cáo.")
                    .setNegativeButton("Đóng", null)
                    .setPositiveButton("Thử lại") { _, _ -> read(load, onSuccess) }.show()
            } else {
                actions.showError(error)
            }
        }, onSuccess = onSuccess)
    }

    private fun figures(report: JSONObject): String =
        labels.entries.joinToString("\n") { (key, label) -> "$label · ${report.getInt(key)}" }

    private fun time(value: String): String = timeFormat.format(parseServerTimestamp(value))

    private fun showClosingPreview(campaign: DemoStore.Campaign, preview: JSONObject) {
        if (!preview.isNull("current_version")) {
            loadReport(campaign)
            return
        }
        if (!preview.getBoolean("can_close")) {
            UiUtils.info(activity, "Đối chiếu cuối đợt",
                "${campaign.title}\n\n${figures(preview)}\n\nCó thể đóng đợt từ ${time(preview.getString("pickup_ends_at"))}.")
            return
        }
        val form = form()
        form.addView(TextView(activity).apply {
            text = "${campaign.title}\n\n${figures(preview)}"
        })
        val remaining = preview.getInt("remaining")
        val disposition = field(form, if (remaining > 0) "Cách xử lý suất chưa trao · Bắt buộc" else "Ghi chú xử lý nội bộ", 2000)
        val public = field(form, "Ghi chú công khai", 2000)
        val dialog = AlertDialog.Builder(activity).setTitle("Đối chiếu cuối đợt")
            .setView(scroll(form)).setNegativeButton("Quay lại", null).setPositiveButton("Đóng đợt và chốt", null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val note = disposition.text.toString().trim()
            if (remaining > 0 && note.isEmpty()) {
                disposition.error = "Nhập cách xử lý số suất chưa trao."
            } else {
                actions.action("close_campaign", "p_campaign_id" to campaign.id,
                    "p_disposition_note" to note, "p_public_note" to public.text.toString().trim()) { report ->
                    dialog.dismiss()
                    onClosed()
                    showReport(campaign, report)
                }
            }
        }
    }

    private fun loadReport(campaign: DemoStore.Campaign) {
        read({ it.campaignReport(campaign.id) }) { report -> showReport(campaign, report) }
    }

    private fun showReport(campaign: DemoStore.Campaign, report: JSONObject) {
        val entries = report.getJSONArray("versions")
        val current = entries.getJSONObject(0)
        val version = current.getInt("version")
        val options = arrayOf("Xem bản chốt", "Xem trước báo cáo công bố", "Điều chỉnh báo cáo", "Lịch sử điều chỉnh")
        AlertDialog.Builder(activity).setTitle("Đã đối chiếu · Phiên bản $version\n${campaign.title}\n${publicationStatus(report)}")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showVersion(campaign, current) { showReport(campaign, report) }
                    1 -> publishPreview(campaign, report, current)
                    2 -> chooseRevision(campaign, report, current)
                    3 -> history(campaign, report)
                }
            }
            .setNegativeButton("Đóng", null).show()
    }

    private fun publicationStatus(report: JSONObject): String {
        val published = report.optInt("published_version", 0)
        return if (published == 0) "Chưa công bố" else "Đang công bố phiên bản $published"
    }

    private fun showVersion(campaign: DemoStore.Campaign, current: JSONObject, onBack: (() -> Unit)? = null) {
        val version = current.getInt("version")
        AlertDialog.Builder(activity).setTitle("Bản chốt · Phiên bản $version")
            .setMessage("${campaign.title}\n\n${versionDetails(current)}")
            .setPositiveButton(if (onBack == null) "Đóng" else "Quay lại") { _, _ -> onBack?.invoke() }.show()
    }

    private fun publishPreview(
        campaign: DemoStore.Campaign, report: JSONObject, current: JSONObject, reloadPanel: (() -> Unit)? = null
    ) {
        val version = current.getInt("version")
        val builder = AlertDialog.Builder(activity).setTitle("Xem trước · Phiên bản $version")
            .setMessage("${campaign.title}\n\n${figures(current)}\n\nGhi chú công khai\n${note(current, "public_note")}")
            .setNegativeButton(if (reloadPanel == null) "Quay lại" else "Đóng") { _, _ ->
                if (reloadPanel == null) showReport(campaign, report)
            }
        if (report.optInt("published_version") != version) {
            builder.setPositiveButton("Công bố báo cáo") { _, _ ->
                actions.action("publish_campaign_report", "p_campaign_id" to campaign.id, "p_expected_version" to version) {
                    UiUtils.toast(activity, "Đã công bố phiên bản $version.")
                    if (reloadPanel == null) showReport(campaign, it) else reloadPanel()
                }
            }
        }
        builder.show()
    }

    private fun chooseRevision(
        campaign: DemoStore.Campaign, report: JSONObject, current: JSONObject, reloadPanel: (() -> Unit)? = null
    ) {
        AlertDialog.Builder(activity).setTitle("Điều chỉnh báo cáo")
            .setItems(arrayOf("Sửa ghi chú", "Tính lại từ dữ liệu đã lưu")) { _, which ->
                if (which == 0) revisionForm(campaign, current, null, reloadPanel)
                else {
                    read({ it.previewCampaignReport(campaign.id) }) { preview ->
                        if (preview.getInt("current_version") == current.getInt("version")) {
                            revisionForm(campaign, current, preview, reloadPanel)
                        } else {
                            UiUtils.info(activity, "Bản chốt đã thay đổi", "Mở lại báo cáo để tải phiên bản hiện hành.")
                        }
                    }
                }
            }.setNegativeButton(if (reloadPanel == null) "Quay lại" else "Đóng") { _, _ ->
                if (reloadPanel == null) showReport(campaign, report)
            }.show()
    }

    private fun revisionForm(
        campaign: DemoStore.Campaign, current: JSONObject, recalculated: JSONObject?, reloadPanel: (() -> Unit)?
    ) {
        val form = form()
        val type = if (recalculated == null) "NOTES" else "RECALCULATE"
        val version = current.getInt("version")
        val expectedTotals = recalculated?.let { preview ->
            JSONObject().apply { for (key in labels.keys) put(key, preview.getInt(key)) }
        }
        val disposition = if (recalculated == null)
            field(form, "Ghi chú xử lý nội bộ", 2000, current.getString("disposition_note")) else null
        val public = if (recalculated == null)
            field(form, "Ghi chú công khai", 2000, current.getString("public_note")) else null
        if (recalculated != null) {
            form.addView(TextView(activity).apply { text = changes(current, recalculated) })
        }
        val reason = field(form, "Lý do điều chỉnh · Bắt buộc", 1000)
        var previousInput: List<String?>? = null
        var requestId = UUID.randomUUID().toString()
        val editor = AlertDialog.Builder(activity).setTitle("Điều chỉnh · Phiên bản $version\n${campaign.title}")
            .setView(scroll(form)).setNegativeButton("Hủy", null).setPositiveButton("Xem thay đổi", null).show()
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val why = reason.text.toString().trim()
            if (why.isEmpty()) {
                reason.error = "Nhập lý do điều chỉnh."
                return@setOnClickListener
            }
            val privateText = disposition?.text?.toString()?.trim()
            val publicText = public?.text?.toString()?.trim()
            val input = listOf(privateText, publicText, why)
            if (input != previousInput) {
                previousInput = input
                requestId = UUID.randomUUID().toString()
            }
            val difference = recalculated?.let { changes(current, it) } ?: noteChanges(current,
                JSONObject().put("disposition_note", privateText).put("public_note", publicText))
            AlertDialog.Builder(activity).setTitle("Xác nhận điều chỉnh").setMessage("$difference\n\nLý do\n$why")
                .setNegativeButton("Sửa tiếp", null)
                .setPositiveButton("Lưu điều chỉnh") { _, _ ->
                    actions.action("revise_campaign_report", "p_campaign_id" to campaign.id,
                        "p_change_type" to type, "p_disposition_note" to privateText, "p_public_note" to publicText,
                        "p_reason" to why, "p_expected_version" to version, "p_request_id" to requestId,
                        "p_expected_totals" to expectedTotals) { result ->
                        editor.dismiss()
                        UiUtils.toast(activity, if (result.getBoolean("changed"))
                            "Đã lưu phiên bản ${result.getInt("version")}." else "Bản chốt giữ nguyên.")
                        if (reloadPanel == null) loadReport(campaign) else reloadPanel()
                    }
                }.show()
        }
    }

    private fun history(campaign: DemoStore.Campaign, report: JSONObject, fromPanel: Boolean = false) {
        val entries = report.getJSONArray("versions")
        val versions = List(entries.length()) { entries.getJSONObject(it) }
        val names = versions.map { "Phiên bản ${it.getInt("version")} · ${time(it.getString("created_at"))}" }
        AlertDialog.Builder(activity).setTitle("Lịch sử điều chỉnh\n${campaign.title}").setItems(names.toTypedArray()) { _, index ->
            val entry = versions[index]
            val previous = versions.getOrNull(index + 1)
            val type = when (entry.getString("change_type")) {
                "NOTES" -> "Sửa ghi chú"
                "RECALCULATE" -> "Tính lại từ dữ liệu đã lưu"
                else -> "Chốt đợt"
            }
            val details = if (previous == null) versionDetails(entry)
                else "${entry.getString("reason")}\n\n" + if (entry.getString("change_type") == "NOTES")
                    noteChanges(previous, entry) else changes(previous, entry)
            AlertDialog.Builder(activity).setTitle(names[index])
                .setMessage("$type · ${entry.getString("author")}\n\n$details")
                .setPositiveButton("Quay lại") { _, _ -> history(campaign, report, fromPanel) }.show()
        }.setNegativeButton(if (fromPanel) "Đóng" else "Quay lại") { _, _ ->
            if (!fromPanel) showReport(campaign, report)
        }.show()
    }

    private fun changes(before: JSONObject, after: JSONObject): String =
        labels.entries.joinToString("\n") { (key, label) ->
            "$label · ${before.getInt(key)} → ${after.getInt(key)}"
        }

    private fun noteChanges(before: JSONObject, after: JSONObject): String =
        "Ghi chú xử lý nội bộ\nTrước · ${note(before, "disposition_note")}\nSau · ${note(after, "disposition_note")}" +
            "\n\nGhi chú công khai\nTrước · ${note(before, "public_note")}\nSau · ${note(after, "public_note")}"

    private fun note(report: JSONObject, key: String): String = report.getString(key).ifBlank { "Trống" }

    private fun versionDetails(report: JSONObject): String =
        "${figures(report)}\n\nGhi chú xử lý nội bộ\n${note(report, "disposition_note")}" +
            "\n\nGhi chú công khai\n${note(report, "public_note")}"

    private fun form() = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        val pad = UiUtils.dp(activity, 24).toInt()
        setPadding(pad, 0, pad, 0)
    }

    private fun scroll(form: LinearLayout) = ScrollView(activity).apply { addView(form) }

    private fun field(form: LinearLayout, label: String, limit: Int, initial: String = ""): EditText {
        val caption = TextView(activity).apply { text = label }
        form.addView(caption)
        return EditText(activity).apply {
            id = android.view.View.generateViewId()
            caption.labelFor = id
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 4
            filters = arrayOf(InputFilter.LengthFilter(limit))
            setText(initial)
            form.addView(this)
        }
    }
}
