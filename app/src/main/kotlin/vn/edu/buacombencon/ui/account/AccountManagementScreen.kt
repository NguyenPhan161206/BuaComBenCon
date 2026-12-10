package vn.edu.buacombencon.ui.account

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import org.json.JSONObject
import vn.edu.buacombencon.R
import vn.edu.buacombencon.data.remote.SupabaseRepository
import vn.edu.buacombencon.ui.shell.MealActions
import vn.edu.buacombencon.ui.shell.UiUtils

internal class AccountManagementScreen(
    private val activity: Activity,
    private val actions: MealActions,
    private val remote: SupabaseRepository
) {
    private val layout = activity.layoutInflater
    private val dialogs = AccountProvisioningDialogs(activity, actions)
    private lateinit var page: View
    private var query = ""
    private var offset = 0

    fun render(content: LinearLayout) {
        page = UiUtils.inflate(layout, R.layout.screen_account_management, content)
        UiUtils.click(page, R.id.managed_issue) { dialogs.issue(remote) { load(query, 0) } }
        UiUtils.click(page, R.id.managed_find) {
            load(page.findViewById<EditText>(R.id.managed_search).text.toString().trim(), 0)
        }
        UiUtils.click(page, R.id.managed_previous) { load(query, (offset - PAGE_SIZE).coerceAtLeast(0)) }
        UiUtils.click(page, R.id.managed_next) { load(query, offset + PAGE_SIZE) }
        load(query, offset)
    }

    private fun load(search: String, start: Int) {
        actions.run({ remote.managedAccounts(search, start) }) { response ->
            query = search
            offset = start
            val results = page.findViewById<LinearLayout>(R.id.managed_results)
            results.removeAllViews()
            val accounts = response.getJSONArray("accounts")
            if (accounts.length() == 0) UiUtils.empty(layout, results, "Không có tài khoản", "Thử tìm theo tên hoặc email khác.")
            for (index in 0 until accounts.length()) addAccount(results, accounts.getJSONObject(index))
            UiUtils.visible(page, R.id.managed_previous, offset > 0)
            UiUtils.visible(page, R.id.managed_next, response.getBoolean("hasMore"))
        }
    }

    private fun addAccount(container: LinearLayout, account: JSONObject) {
        val row = UiUtils.inflate(layout, R.layout.item_managed_account, container)
        val email = account.getString("email")
        val name = account.getString("full_name")
        val role = account.getString("role")
        val label = when (role) {
            "coordinator" -> "Điều phối viên"
            "volunteer" -> "Tình nguyện viên"
            "donor" -> "Nhà hảo tâm"
            else -> "Gia đình"
        }
        val status = when (account.getString("status")) {
            "locked" -> "Đã khóa"
            "expired" -> "Mật khẩu tạm hết hạn"
            "pending" -> "Chờ kích hoạt"
            else -> "Đã kích hoạt"
        }
        UiUtils.text(row, R.id.managed_name, name)
        UiUtils.text(row, R.id.managed_details, "$email\n$label · $status")
        if (account.getBoolean("pending")) {
            UiUtils.visible(row, R.id.managed_actions, true)
            UiUtils.click(row, R.id.managed_actions) {
                pendingActions(account.getString("id"), email, name, role)
            }
        }
    }

    private fun pendingActions(id: String, email: String, name: String, role: String) {
        AlertDialog.Builder(activity).setTitle(email)
            .setItems(arrayOf("Cấp lại mật khẩu tạm", "Hủy lượt cấp")) { _, option ->
                if (option == 0) {
                    AlertDialog.Builder(activity).setTitle("Cấp lại mật khẩu tạm")
                        .setMessage("Mật khẩu tạm trước đó sẽ hết hiệu lực.")
                        .setNegativeButton("Quay lại", null)
                        .setPositiveButton("Cấp lại") { _, _ ->
                            actions.run({ remote.issueAccount(email, name, role, id) }) { password ->
                                dialogs.showTemporaryPassword(email, password) { load(query, offset) }
                            }
                        }.show()
                } else {
                    AlertDialog.Builder(activity).setTitle("Hủy lượt cấp")
                        .setMessage("Người nhận sẽ không thể dùng mật khẩu tạm của lượt này.")
                        .setNegativeButton("Quay lại", null)
                        .setPositiveButton("Hủy lượt cấp") { _, _ ->
                            actions.run({ remote.cancelAccountIssuance(id) }) { load(query, offset) }
                        }.show()
                }
            }.show()
    }

    private companion object {
        const val PAGE_SIZE = 30
    }
}
