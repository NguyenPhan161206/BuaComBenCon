package vn.edu.buacombencon.domain.model

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class ScheduleMilestone(val column: String, val label: String) {
    REGISTRATION("registration_closes_at", "Hạn nhận hồ sơ"),
    COMPLETION("completion_closes_at", "Hạn bổ sung"),
    ALLOCATION("allocation_at", "Phân bổ"),
    CANCELLATION("cancellation_closes_at", "Hạn hủy"),
    REALLOCATION("reallocation_closes_at", "Chốt cấp lại"),
    PICKUP_START("pickup_starts_at", "Bắt đầu phát"),
    PICKUP_END("pickup_ends_at", "Kết thúc phát")
}

val vietnamZone: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
private val calendarFormat = DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy", Locale.ROOT)
    .withZone(vietnamZone)

fun formatVietnamTime(instant: Instant): String = calendarFormat.format(instant)
fun parseServerTimestamp(value: String): Instant = OffsetDateTime.parse(value).toInstant()

data class CampaignSchedule(val times: Map<ScheduleMilestone, Instant>) {
    fun display(): String = ScheduleMilestone.entries.joinToString("\n") { milestone ->
        "${milestone.label}: ${formatVietnamTime(times.getValue(milestone))}"
    }
}

data class MealNotification(
    val id: String,
    val registrationId: String,
    val campaignTitle: String,
    val event: String,
    val createdAt: String,
    val unread: Boolean,
    val location: String?,
    val schedule: CampaignSchedule?
) {
    fun eventLabel(): String = when (event) {
        "APPROVED" -> "Hồ sơ đã xét đạt"
        "REJECTED" -> "Hồ sơ không đủ điều kiện"
        "ALLOCATED" -> "Bạn đã được cấp suất"
        "WAITING" -> "Hồ sơ vào danh sách chờ"
        "REALLOCATED" -> "Bạn đã được cấp lại suất"
        "CANCELLED" -> "Đăng ký đã hủy"
        "SCHEDULE_CHANGED" -> "Lịch hoặc điểm phát đã thay đổi"
        else -> "Cập nhật hồ sơ"
    }
}
