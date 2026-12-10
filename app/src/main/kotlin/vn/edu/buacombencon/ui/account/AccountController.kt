package vn.edu.buacombencon.ui.account

import android.app.Activity
import android.view.View
import android.widget.LinearLayout
import vn.edu.buacombencon.R
import vn.edu.buacombencon.ScreenData
import vn.edu.buacombencon.domain.model.UserRole
import vn.edu.buacombencon.ui.shell.UiUtils

internal class AccountController(
    private val activity: Activity,
    private val store: ScreenData,
    private val content: LinearLayout,
    private val roles: Array<String>,
    private val onRefresh: () -> Unit,
    private val onSignOut: () -> Unit,
    private val onEditProfile: () -> Unit,
    private val onManageAccounts: () -> Unit
) {
    fun renderProfile(role: Int) {
        val page = activity.layoutInflater.inflate(R.layout.screen_profile, content, true)
        val contact = listOf(store.profileName, store.profilePhone).filter { it.isNotBlank() }
        UiUtils.text(page, R.id.page_subtitle, contact.joinToString(" · ").ifBlank { roles[role] })
        UiUtils.text(page, R.id.profile_role, roles[role])
        UiUtils.click(page, R.id.profile_role_action, onRefresh)
        UiUtils.click(page, R.id.profile_edit_action, onEditProfile)
        UiUtils.click(page, R.id.profile_sign_out_action, onSignOut)
        if (role == UserRole.COORDINATOR.index) {
            page.findViewById<View>(R.id.profile_manage_accounts_action).visibility = View.VISIBLE
            UiUtils.click(page, R.id.profile_manage_accounts_action, onManageAccounts)
        }
    }
}
