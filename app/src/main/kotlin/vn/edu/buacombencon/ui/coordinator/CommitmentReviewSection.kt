package vn.edu.buacombencon.ui.coordinator

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import vn.edu.buacombencon.DemoStore
import vn.edu.buacombencon.R
import vn.edu.buacombencon.ScreenData
import vn.edu.buacombencon.domain.model.Commitment
import vn.edu.buacombencon.ui.shell.MealActions
import vn.edu.buacombencon.ui.shell.UiUtils

internal object CommitmentReviewSection {
    fun render(
        activity: Activity,
        store: ScreenData,
        actions: MealActions,
        parent: LinearLayout,
        campaign: DemoStore.Campaign,
        onRefresh: () -> Unit
    ) {
        if (!actions.connected) return

        val items = store.commitmentsInCampaign(campaign.id)
        val dp = activity.resources.displayMetrics.density

        val header = TextView(activity).apply {
            text = "Cam kết nhà hảo tâm (${items.size})"
            textSize = 18f
            setTextColor(activity.getColor(R.color.ink))
            typeface = UiUtils.typeface(true)
            setPadding(0, (20 * dp).toInt(), 0, (10 * dp).toInt())
        }
        parent.addView(header)

        if (items.isEmpty()) {
            val emptyText = TextView(activity).apply {
                text = "Chưa có cam kết nào cho đợt hỗ trợ này."
                textSize = 14f
                setTextColor(activity.getColor(R.color.muted))
                setPadding(0, 0, 0, (12 * dp).toInt())
            }
            parent.addView(emptyText)
            return
        }

        for (item in items) {
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.card_white)
                val pad = (16 * dp).toInt()
                setPadding(pad, pad, pad, pad)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (12 * dp).toInt() }
            }

            val statusView = TextView(activity).apply {
                text = item.statusLabel().uppercase()
                textSize = 11f
                typeface = UiUtils.typeface(true)
                setTextColor(
                    when (item.status) {
                        "CONFIRMED" -> activity.getColor(R.color.green)
                        "REJECTED", "CANCELLED" -> 0xFFB42318.toInt()
                        else -> activity.getColor(R.color.ui_orange)
                    }
                )
            }

            val donorView = TextView(activity).apply {
                text = "${item.donorName} · ${item.donorPhone}"
                textSize = 15f
                typeface = UiUtils.typeface(true)
                setTextColor(activity.getColor(R.color.ink))
                setPadding(0, (6 * dp).toInt(), 0, 0)
            }

            val qtyView = TextView(activity).apply {
                text = "Đề nghị ${item.quantity} suất · Đã xác nhận ${item.confirmedQuantity} suất · ${item.cadence}"
                textSize = 13f
                setTextColor(activity.getColor(R.color.muted))
                setPadding(0, (4 * dp).toInt(), 0, 0)
            }

            card.addView(statusView)
            card.addView(donorView)
            card.addView(qtyView)

            if (item.reviewNote.isNotBlank()) {
                val noteView = TextView(activity).apply {
                    text = "Ghi chú: ${item.reviewNote}"
                    textSize = 13f
                    setTextColor(activity.getColor(R.color.ink))
                    setPadding(0, (6 * dp).toInt(), 0, 0)
                }
                card.addView(noteView)
            }

            if (!campaign.archived && item.status != "CANCELLED") {
                val actionRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, (10 * dp).toInt(), 0, 0)
                }

                val confirmBtn = Button(activity).apply {
                    text = "Xác nhận"
                    isAllCaps = false
                    setBackgroundColor(activity.getColor(R.color.green))
                    setTextColor(0xFFFFFFFF.toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    ).apply { rightMargin = (8 * dp).toInt() }
                    setOnClickListener {
                        showReviewDialog(activity, actions, item, isReject = false, onRefresh = onRefresh)
                    }
                }

                val rejectBtn = Button(activity).apply {
                    text = "Từ chối"
                    isAllCaps = false
                    setBackgroundColor(0xFFFDECEC.toInt())
                    setTextColor(0xFFB42318.toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    )
                    setOnClickListener {
                        showReviewDialog(activity, actions, item, isReject = true, onRefresh = onRefresh)
                    }
                }

                actionRow.addView(confirmBtn)
                actionRow.addView(rejectBtn)
                card.addView(actionRow)
            }

            parent.addView(card)
        }
    }

    private fun showReviewDialog(
        activity: Activity,
        actions: MealActions,
        item: Commitment,
        isReject: Boolean,
        onRefresh: () -> Unit
    ) {
        val form = activity.layoutInflater.inflate(R.layout.dialog_review_commitment, null, false)
        val summary = form.findViewById<TextView>(R.id.review_commitment_summary)
        val qtyLabel = form.findViewById<TextView>(R.id.review_quantity_label)
        val qtyInput = form.findViewById<EditText>(R.id.review_confirmed_quantity)
        val noteLabel = form.findViewById<TextView>(R.id.review_note_label)
        val noteInput = form.findViewById<EditText>(R.id.review_note_input)

        summary.text = "${item.donorName} (${item.donorPhone}) · Đề nghị ${item.quantity} suất (${item.cadence})"
        noteInput.setText(item.reviewNote)

        if (isReject) {
            qtyLabel.visibility = View.GONE
            qtyInput.visibility = View.GONE
            noteLabel.text = "Lý do từ chối (bắt buộc)"
            noteInput.hint = "Ví dụ: Vượt sức chứa bếp đợt này"
        } else {
            qtyLabel.text = "Số suất xác nhận (từ 1 đến ${item.quantity})"
            val initialQty = if (item.confirmedQuantity in 1..item.quantity) item.confirmedQuantity else item.quantity
            qtyInput.setText(initialQty.toString())
            noteLabel.text = "Ghi chú xác nhận (tùy chọn)"
            noteInput.hint = "Ghi chú khi xác nhận toàn phần hoặc một phần"
        }

        val dialog = AlertDialog.Builder(activity)
            .setTitle(if (isReject) "Từ chối cam kết" else "Xác nhận cam kết")
            .setView(form)
            .setNegativeButton("Hủy", null)
            .setPositiveButton(if (isReject) "Từ chối" else "Lưu xác nhận", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val note = noteInput.text.toString().trim()
                if (isReject) {
                    if (note.isBlank()) {
                        noteInput.error = "Vui lòng nhập lý do từ chối."
                        return@setOnClickListener
                    }
                    actions.reviewCommitment(
                        commitmentId = item.id,
                        decision = "REJECT",
                        confirmedQuantity = null,
                        reviewNote = note,
                        expectedUpdatedAt = item.updatedAt
                    ) {
                        dialog.dismiss()
                        UiUtils.toast(activity, "Đã từ chối cam kết.")
                        onRefresh()
                    }
                } else {
                    val qty = qtyInput.text.toString().trim().toIntOrNull() ?: -1
                    if (qty !in 1..item.quantity) {
                        qtyInput.error = "Nhập từ 1 đến ${item.quantity} suất."
                        return@setOnClickListener
                    }
                    actions.reviewCommitment(
                        commitmentId = item.id,
                        decision = "CONFIRM",
                        confirmedQuantity = qty,
                        reviewNote = note,
                        expectedUpdatedAt = item.updatedAt
                    ) {
                        dialog.dismiss()
                        UiUtils.toast(
                            activity,
                            if (qty == item.quantity) "Đã xác nhận toàn bộ $qty suất."
                            else "Đã xác nhận một phần $qty/${item.quantity} suất."
                        )
                        onRefresh()
                    }
                }
            }
        }
        dialog.show()
    }
}