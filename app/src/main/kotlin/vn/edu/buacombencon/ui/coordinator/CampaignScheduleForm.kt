package vn.edu.buacombencon.ui.coordinator

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Rect
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import org.json.JSONObject
import vn.edu.buacombencon.DemoStore
import vn.edu.buacombencon.R
import vn.edu.buacombencon.data.RepositoryProvider
import vn.edu.buacombencon.domain.model.ScheduleMilestone
import vn.edu.buacombencon.domain.model.formatVietnamTime
import vn.edu.buacombencon.domain.model.vietnamZone
import vn.edu.buacombencon.ui.shell.MealActions
import vn.edu.buacombencon.ui.shell.UiUtils
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

internal class CampaignScheduleForm(
    private val activity: Activity,
    private val actions: MealActions,
    private val content: LinearLayout,
    private val draft: Bundle,
    private val fields: MutableMap<String, EditText>,
    private val spinners: MutableMap<String, Spinner>
) {
    fun render(campaign: DemoStore.Campaign?, onReload: () -> Unit, onSaved: (String) -> Unit) {
        val page = UiUtils.inflate(activity.layoutInflater, R.layout.screen_campaign_schedule, content)
        val editing = campaign != null
        UiUtils.text(page, R.id.page_title, if (editing) "Sửa lịch và điểm phát" else "Thêm đợt hỗ trợ")
        UiUtils.text(page, R.id.submit_create, if (editing) "Lưu lịch" else "Tạo đợt hỗ trợ")
        UiUtils.visible(page, R.id.campaign_identity_fields, !editing)
        val expected = draft.getString("expectedUpdatedAt") ?: campaign?.updatedAt
        draft.putString("expectedUpdatedAt", expected)

        val identity = page.findViewById<LinearLayout>(R.id.campaign_identity_inputs)
        val meal = page.findViewById<Spinner>(R.id.create_meal)
        val createInputs = if (editing) emptyList() else {
            meal.adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, listOf("Bữa trưa", "Bữa chiều"))
            meal.setSelection(draft.getInt("spinner:meal"))
            spinners["meal"] = meal
            listOf(
                field(identity, "title", "Tên đợt hỗ trợ"),
                field(identity, "capacity", "Số suất xác nhận", "30", InputType.TYPE_CLASS_NUMBER),
                field(identity, "rules", "Tiêu chí và quy tắc sắp xếp", inputType =
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
            )
        }
        if (!editing) bindVolunteerChoice(page)
        val scheduleRoot = page.findViewById<LinearLayout>(R.id.schedule_fields)
        val location = field(scheduleRoot, "location", "Điểm phát", campaign?.location.orEmpty())
        val contact = field(scheduleRoot, "contactName", "Tên đầu mối", campaign?.contactName.orEmpty())
        val details = field(scheduleRoot, "contactDetails", "Liên hệ công khai", campaign?.contactDetails.orEmpty())
        val times = ScheduleMilestone.entries.associateWith { milestone ->
            val key = milestone.column
            val initial = campaign?.schedule?.times?.get(milestone)
            val input = field(scheduleRoot, key, milestone.label, initial?.let(::formatVietnamTime).orEmpty())
            input.hint = "Chọn ngày và giờ"
            input.isFocusable = false
            input.keyListener = null
            input.contentDescription = milestone.label
            input.setOnClickListener {
                val last = instant(key, initial)?.atZone(vietnamZone) ?: ZonedDateTime.now(vietnamZone)
                DatePickerDialog(activity, { _, year, month, day ->
                    TimePickerDialog(activity, { _, hour, minute ->
                        val selected = LocalDate.of(year, month + 1, day).atTime(LocalTime.of(hour, minute))
                            .atZone(vietnamZone).toInstant()
                        draft.putString("instant:$key", selected.toString())
                        input.setText(formatVietnamTime(selected))
                        showTimeError(input, null)
                    }, last.hour, last.minute, true).show()
                }, last.year, last.monthValue - 1, last.dayOfMonth).show()
            }
            input
        }
        UiUtils.visible(page, R.id.reload_schedule_action, editing)
        UiUtils.click(page, R.id.reload_schedule_action) {
            AlertDialog.Builder(activity).setTitle("Tải lại lịch đã lưu?")
                .setMessage("Các thay đổi đang nhập sẽ bị bỏ sau khi tải thành công.")
                .setNegativeButton("Giữ bản đang nhập", null)
                .setPositiveButton("Tải lại") { _, _ ->
                    val remote = checkNotNull(RepositoryProvider.remote)
                    actions.reload(remote) { onReload() }
                }.show()
        }
        UiUtils.click(page, R.id.submit_create) {
            for (input in createInputs + listOf(location, contact, details)) {
                if (input.text.isBlank()) {
                    input.error = "Cần nhập thông tin này."
                    input.requestFocus()
                    return@click
                }
            }
            var previous: Instant? = null
            val arguments = mutableListOf<Pair<String, Any?>>(
                "p_location" to location.text.toString(), "p_contact_name" to contact.text.toString(),
                "p_contact_details" to details.text.toString()
            )
            for ((milestone, input) in times) {
                val selected = instant(milestone.column, campaign?.schedule?.times?.get(milestone))
                val prior = previous
                if (selected == null || (prior != null && (selected < prior ||
                            (milestone == ScheduleMilestone.PICKUP_END && selected == prior)))) {
                    showTimeError(input, if (selected == null) "Cần chọn ngày và giờ." else "Kiểm tra lại thứ tự các mốc.")
                    return@click
                }
                arguments.add("p_${milestone.column}" to selected.toString())
                previous = selected
            }
            val rpc = if (campaign != null) {
                arguments.add("p_campaign_id" to campaign.id)
                arguments.add("p_expected_updated_at" to expected)
                "update_campaign_schedule"
            } else {
                val (title, capacity, rules) = createInputs
                val count = capacity.text.toString().trim().toIntOrNull()
                if (count == null || count !in 1..1000) {
                    capacity.error = "Nhập số từ 1 đến 1.000."
                    capacity.requestFocus()
                    return@click
                }
                arguments.addAll(listOf("p_title" to title.text.toString(), "p_meal" to meal.selectedItem.toString(),
                    "p_rules" to rules.text.toString(), "p_confirmed" to count,
                    "p_volunteer_id" to (draft.getString("volunteerId") ?: JSONObject.NULL)))
                "create_campaign_with_schedule"
            }
            actions.action(rpc, *arguments.toTypedArray(), onError = { error ->
                if (error.message.orEmpty().contains("Hạn nhận hồ sơ phải")) {
                    showTimeError(times.getValue(ScheduleMilestone.REGISTRATION), error.message)
                } else {
                    actions.showError(error)
                }
            }) { onSaved(it.getString("id")) }
        }
    }

    private fun bindVolunteerChoice(page: View) {
        val button = page.findViewById<TextView>(R.id.choose_campaign_volunteer)
        button.text = draft.getString("volunteerName") ?: "Chọn tình nguyện viên (tùy chọn)"
        button.setOnClickListener {
            val remote = checkNotNull(RepositoryProvider.remote)
            actions.run(remote::volunteerChoices) { choices ->
                val selectedId = draft.getString("volunteerId")
                val selectedIndex = choices.indexOfFirst { it.id == selectedId } + 1
                val labels = listOf("Chưa phân công") + choices.map { it.name }
                AlertDialog.Builder(activity).setTitle("Phân công tình nguyện viên")
                    .setSingleChoiceItems(labels.toTypedArray(), selectedIndex) { dialog, index ->
                        val choice = choices.getOrNull(index - 1)
                        draft.putString("volunteerId", choice?.id)
                        draft.putString("volunteerName", choice?.name)
                        button.text = choice?.name ?: "Chọn tình nguyện viên (tùy chọn)"
                        dialog.dismiss()
                    }
                    .setNegativeButton("Đóng", null).show()
            }
        }
    }

    private fun instant(key: String, initial: Instant?): Instant? =
        draft.getString("instant:$key")?.let(Instant::parse) ?: initial

    private fun showTimeError(input: EditText, message: String?) {
        val row = input.parent as View
        val error = row.findViewById<TextView>(R.id.schedule_field_error)
        error.text = message
        error.visibility = if (message == null) View.GONE else View.VISIBLE
        if (message != null) row.post { row.requestRectangleOnScreen(Rect(0, 0, row.width, row.height)) }
    }

    private fun field(
        parent: LinearLayout, key: String, label: String, default: String = "",
        inputType: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    ): EditText {
        val row = UiUtils.inflate(activity.layoutInflater, R.layout.item_schedule_field, parent)
        val input = row.findViewById<EditText>(R.id.schedule_field_input)
        val title = row.findViewById<TextView>(R.id.schedule_field_label)
        input.id = View.generateViewId()
        title.labelFor = input.id
        title.text = label
        input.inputType = inputType
        input.setText(draft.getString(key, default))
        fields[key] = input
        return input
    }
}
