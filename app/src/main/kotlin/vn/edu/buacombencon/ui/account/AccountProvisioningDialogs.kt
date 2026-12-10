package vn.edu.buacombencon.ui.account

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import vn.edu.buacombencon.R
import vn.edu.buacombencon.data.remote.SupabaseRepository
import vn.edu.buacombencon.ui.shell.MealActions
import vn.edu.buacombencon.ui.shell.UiUtils

internal class AccountProvisioningDialogs(
    private val activity: Activity,
    private val actions: MealActions
) {
    fun issue(remote: SupabaseRepository, onIssued: () -> Unit) {
        val form = activity.layoutInflater.inflate(R.layout.dialog_account_provisioning, null)
        val email = form.findViewById<EditText>(R.id.provision_email)
        val name = form.findViewById<EditText>(R.id.provision_name)
        val role = form.findViewById<Spinner>(R.id.provision_role)
        form.findViewById<View>(R.id.provision_temporary_password).visibility = View.GONE
        form.findViewById<View>(R.id.provision_password).visibility = View.GONE
        form.findViewById<View>(R.id.provision_confirm_password).visibility = View.GONE
        val roles = listOf(
            "Điều phối viên" to "coordinator",
            "Tình nguyện viên" to "volunteer",
            "Gia đình" to "caregiver",
            "Nhà hảo tâm" to "donor"
        )
        role.adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_item,
            listOf("Chọn vai trò") + roles.map { it.first }).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        showForm("Cấp tài khoản", "Cấp mật khẩu tạm", form) { dialog ->
            val address = email.text.toString().trim()
            val fullName = name.text.toString().trim()
            val roleKey = roles.getOrNull(role.selectedItemPosition - 1)?.second
            when {
                !android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches() -> email.error = "Nhập email hợp lệ."
                fullName.isBlank() -> name.error = "Nhập tên hiển thị."
                roleKey == null -> UiUtils.toast(activity, "Chọn vai trò cho tài khoản.")
                else -> actions.run({ remote.issueAccount(address, fullName, roleKey) }) { temporary ->
                    dialog.dismiss()
                    showTemporaryPassword(address, temporary, onIssued)
                }
            }
        }
    }

    fun activate(remote: SupabaseRepository, initialEmail: String, onActivated: (String) -> Unit) {
        val form = activity.layoutInflater.inflate(R.layout.dialog_account_provisioning, null)
        val email = form.findViewById<EditText>(R.id.provision_email)
        val temporary = form.findViewById<EditText>(R.id.provision_temporary_password)
        val password = form.findViewById<EditText>(R.id.provision_password)
        val confirm = form.findViewById<EditText>(R.id.provision_confirm_password)
        form.findViewById<View>(R.id.provision_name).visibility = View.GONE
        form.findViewById<View>(R.id.provision_role).visibility = View.GONE
        email.setText(initialEmail)
        showForm("Kích hoạt tài khoản", "Kích hoạt", form) { dialog ->
            val address = email.text.toString().trim()
            val temporaryPassword = temporary.text.toString().trim()
            val secret = password.text.toString()
            when {
                !android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches() -> email.error = "Nhập email hợp lệ."
                temporaryPassword.isBlank() -> temporary.error = "Nhập mật khẩu tạm đã được cấp."
                secret.length < 8 || secret.toByteArray(Charsets.UTF_8).size > 72 ->
                    password.error = "Dùng ít nhất 8 ký tự và tối đa 72 byte."
                secret != confirm.text.toString() -> confirm.error = "Mật khẩu nhập lại chưa khớp."
                else -> actions.run({ remote.activateAccount(address, temporaryPassword, secret) }) {
                    dialog.dismiss()
                    onActivated(address)
                    UiUtils.toast(activity, "Đã kích hoạt. Hãy đăng nhập bằng mật khẩu mới.")
                }
            }
        }
    }

    private fun showForm(title: String, submit: String, view: View, onSubmit: (AlertDialog) -> Unit) {
        val dialog = AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(view)
            .setNegativeButton("Hủy", null)
            .setPositiveButton(submit, null)
            .create()
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (!actions.busy) onSubmit(dialog)
            }
        }
        dialog.show()
    }

    fun showTemporaryPassword(email: String, password: String, onClosed: () -> Unit) {
        val dialog = AlertDialog.Builder(activity)
            .setTitle("Mật khẩu tạm")
            .setMessage("$email\n\n$password\n\nHết hạn sau 24 giờ. Gửi riêng cho người nhận để kích hoạt tài khoản.")
            .setPositiveButton("Đóng", null)
            .create()
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.setOnDismissListener { onClosed() }
        dialog.show()
        dialog.findViewById<TextView>(android.R.id.message)?.setTextIsSelectable(true)
    }
}
