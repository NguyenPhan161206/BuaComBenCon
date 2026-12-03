package vn.edu.buacombencon.ui.caregiver

import android.app.Activity
import android.widget.LinearLayout
import vn.edu.buacombencon.DemoStore
import vn.edu.buacombencon.R
import vn.edu.buacombencon.ScreenData
import vn.edu.buacombencon.data.RepositoryProvider
import vn.edu.buacombencon.data.remote.SupabaseRepository
import vn.edu.buacombencon.domain.model.MealNotification
import vn.edu.buacombencon.domain.model.formatVietnamTime
import vn.edu.buacombencon.domain.model.parseServerTimestamp
import vn.edu.buacombencon.ui.shell.MealActions
import vn.edu.buacombencon.ui.shell.UiUtils

internal class NotificationInbox(
    private val activity: Activity,
    private val actions: MealActions,
    private val content: LinearLayout,
    private val onRender: () -> Unit,
    private val onOpen: (ScreenData, DemoStore.Registration) -> Unit
) {
    private val items = mutableListOf<MealNotification>()
    private var unreadCount: Int? = null
    private var hasMore = false
    private var attempted = false
    private var loadFailed = false

    fun reset() {
        items.clear()
        unreadCount = null
        hasMore = false
        attempted = false
        loadFailed = false
    }

    fun render() {
        val remote = RepositoryProvider.remote ?: return
        val page = UiUtils.inflate(activity.layoutInflater, R.layout.screen_notifications, content)
        UiUtils.text(page, R.id.notification_unread_count, unreadCount?.let { "$it chưa đọc" }.orEmpty())
        UiUtils.text(page, R.id.reload_notifications, if (loadFailed) "Thử tải lại" else "Làm mới thông báo")
        UiUtils.click(page, R.id.reload_notifications) { load(remote, append = false) }
        UiUtils.visible(page, R.id.more_notifications, hasMore)
        UiUtils.click(page, R.id.more_notifications) { load(remote, append = true) }
        val list = page.findViewById<LinearLayout>(R.id.notification_list)
        for (item in items) {
            val card = UiUtils.inflate(activity.layoutInflater, R.layout.item_notification, list)
            val unread = if (item.unread) "Chưa đọc · " else ""
            UiUtils.text(card, R.id.notification_event, unread + item.eventLabel())
            UiUtils.text(card, R.id.notification_campaign,
                "${item.campaignTitle}\n${formatVietnamTime(parseServerTimestamp(item.createdAt))}")
            item.schedule?.let { schedule ->
                UiUtils.visible(card, R.id.notification_schedule, true)
                UiUtils.text(card, R.id.notification_schedule, "${item.location}\n${schedule.display()}")
            }
            UiUtils.click(card, R.id.notification_open) { open(remote, item) }
        }
        if (items.isEmpty() && attempted) {
            if (loadFailed) {
                UiUtils.empty(activity.layoutInflater, list, "Chưa tải được thông báo", "Kiểm tra kết nối và thử tải lại.")
            } else {
                UiUtils.empty(activity.layoutInflater, list, "Chưa có thông báo", "Kết quả xét và thay đổi lịch sẽ xuất hiện tại đây.")
            }
        }
        if (!attempted) load(remote, append = false)
    }

    private fun load(remote: SupabaseRepository, append: Boolean) {
        val cursor = if (append) items.lastOrNull() else null
        actions.run({
            remote.notificationPage(cursor) to remote.rpc("notification_unread_count").getInt("count")
        }, onError = { error ->
            attempted = true
            loadFailed = true
            onRender()
            actions.showError(error)
        }) { (page, count) ->
            attempted = true
            loadFailed = false
            if (!append) items.clear()
            items.addAll(page)
            unreadCount = count
            hasMore = page.size == SupabaseRepository.NOTIFICATION_PAGE_SIZE
            onRender()
        }
    }

    private fun open(remote: SupabaseRepository, item: MealNotification) {
        actions.run({
            val snapshot = remote.snapshot()
            val registration = remote.myRegistration(item.registrationId)
            remote.rpc("mark_notification_read", "p_notification_id" to item.id)
            snapshot to registration
        }) { (snapshot, registration) ->
            val index = items.indexOfFirst { it.id == item.id }
            if (index >= 0 && items[index].unread) {
                items[index] = item.copy(unread = false)
                unreadCount = unreadCount?.let { (it - 1).coerceAtLeast(0) }
            }
            onOpen(snapshot, registration)
        }
    }
}
