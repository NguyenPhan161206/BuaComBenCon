package vn.edu.buacombencon

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import vn.edu.buacombencon.data.RepositoryProvider
import vn.edu.buacombencon.data.remote.ApiError
import vn.edu.buacombencon.data.remote.StoredSession
import vn.edu.buacombencon.data.remote.SupabaseConfig
import vn.edu.buacombencon.data.remote.SupabaseRepository
import vn.edu.buacombencon.data.remote.retrySessionRead
import vn.edu.buacombencon.ui.account.AccountController
import vn.edu.buacombencon.ui.caregiver.CaregiverController
import vn.edu.buacombencon.ui.caregiver.NotificationInbox
import vn.edu.buacombencon.ui.coordinator.CampaignReportController
import vn.edu.buacombencon.ui.coordinator.CoordinatorController
import vn.edu.buacombencon.ui.donor.DonorController
import vn.edu.buacombencon.ui.shell.MealActions
import vn.edu.buacombencon.ui.shell.UiUtils
import vn.edu.buacombencon.ui.volunteer.VolunteerController
import java.io.IOException

/** Loads XML layouts and orchestrates the MVC controllers and navigation. */
open class MainActivity : Activity() {
    private companion object {
        const val AUTO_REFRESH_INTERVAL_MS = 5_000L
        const val SCAN_REQUEST = 81
        const val SCANNER_ACTIVITY = "vn.edu.buacombencon.ui.volunteer.TicketScannerActivity"
    }

    private data class PendingScan(val generation: Long, val campaignId: String)
    private var pendingScan: PendingScan? = null
    private val scannerAvailable by lazy {
        packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) &&
            runCatching { Class.forName(SCANNER_ACTIVITY, false, classLoader) }.isSuccess
    }
    private val roles = arrayOf("Người chăm sóc", "Điều phối viên", "Tình nguyện viên", "Nhà hảo tâm")
    private val shortRoles = arrayOf("Gia đình", "Điều phối", "Phát suất", "Đồng hành")
    private val tabs = arrayOf(
        arrayOf("Trang chủ", "Đăng ký", "Kết quả", "Tài khoản"),
        arrayOf("Tổng quan", "Đợt hỗ trợ", "Báo cáo", "Tài khoản"),
        arrayOf("Phát suất", "Đã trao", "Hỗ trợ", "Tài khoản"),
        arrayOf("Đồng hành", "Cam kết", "Kết quả", "Tài khoản"),
    )

    // Kept accessible for QA layoutlib and reflection compatibility
    protected lateinit var content: LinearLayout
    protected lateinit var nav: LinearLayout
    protected lateinit var scroll: ScrollView
    protected var role = 0
    protected var tab = 0
    protected var filter = 0
    protected var screen = "tab"
    protected var campaignId = "c1"
    protected var registrationId = "R0013"
    protected var listFilter = "Tất cả"
    protected var back = arrayListOf<String>()
    protected var drafts = Bundle()
    protected val fields = linkedMapOf<String, EditText>()
    protected val spinners = linkedMapOf<String, Spinner>()
    protected var consent: CheckBox? = null
    protected var modernBack: OnBackInvokedCallback? = null

    private var restoringSession = false
    private var restoreError: String? = null
    private var authErrorText: String? = null
    private var savedAuthEmail: String = ""

    private var data = ScreenData()
    private lateinit var actions: MealActions
    private val reportController by lazy {
        CampaignReportController(this, actions) { switchTab(2) }
    }
    private var remoteLoaded = false
    private var refreshActive = false
    private val refreshHandler = Handler(Looper.getMainLooper())
    private val autoRefresh = object : Runnable {
        override fun run() {
            if (!refreshActive) return
            pollRemote()
            refreshHandler.postDelayed(this, AUTO_REFRESH_INTERVAL_MS)
        }
    }
    private val notificationInbox by lazy {
        NotificationInbox(this, actions, content, ::render) { snapshot, registration ->
            setSnapshot(snapshot)
            openTicket(registration)
        }
    }

    // Controllers
    private lateinit var caregiverController: CaregiverController
    private lateinit var coordinatorController: CoordinatorController
    private lateinit var volunteerController: VolunteerController
    private lateinit var donorController: DonorController
    private lateinit var accountController: AccountController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            savedAuthEmail = savedInstanceState.getString("authEmail", "")
            if (savedInstanceState.getBoolean("supabaseSession") == (RepositoryProvider.remote != null)) {
                role = savedInstanceState.getInt("role")
                tab = savedInstanceState.getInt("tab")
                screen = savedInstanceState.getString("screen", "tab")
                campaignId = savedInstanceState.getString("campaign", "c1")
                registrationId = savedInstanceState.getString("registration", "R0013")
                drafts = savedInstanceState.getBundle("drafts") ?: Bundle()
                back = savedInstanceState.getStringArrayList("back") ?: arrayListOf()
                filter = savedInstanceState.getInt("filter")
                listFilter = savedInstanceState.getString("listFilter", "Tất cả")
            }
        }

        setContentView(R.layout.activity_main)
        content = findViewById(R.id.content)
        nav = findViewById(R.id.bottom_nav)
        scroll = findViewById(R.id.scroll)
        findViewById<View>(R.id.role_switch).setOnClickListener { showAccountMenu() }
        val root = findViewById<View>(R.id.app_root)
        root.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val ime = insets.getInsets(WindowInsets.Type.ime())
                view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
                val hideNav = insets.isVisible(WindowInsets.Type.ime()) || isAuthScreen()
                nav.visibility = if (hideNav) View.GONE else View.VISIBLE
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(
                    insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom
                )
            }
            insets
        }
        root.requestApplyInsets()
        initializeData()

        if (actions.connected) {
            refreshRemote()
            return
        }
        val sessionStorage = RepositoryProvider.sessionStorage(this)
        val stored = sessionStorage.load()
        if (stored != null && stored.baseUrl.trimEnd('/') == SupabaseConfig.URL) {
            savedAuthEmail = stored.email
            restoreSavedSession(stored)
        } else {
            if (stored != null) sessionStorage.clear()
            render()
        }
    }

    protected open fun isAuthScreen(): Boolean = !actions.connected

    private fun initializeData() {
        if (!::actions.isInitialized) actions = MealActions(this, ::setSnapshot)
    }

    private fun setSnapshot(snapshot: ScreenData) {
        data = snapshot
        remoteLoaded = true
        initControllers()
    }

    private fun newRepository(): SupabaseRepository {
        val storage = RepositoryProvider.sessionStorage(this)
        val generation = RepositoryProvider.currentGeneration()
        return SupabaseRepository(SupabaseConfig.URL, SupabaseConfig.PUBLISHABLE_KEY) { session ->
            RepositoryProvider.saveSession(storage, generation, session)
        }
    }

    private fun restoreSavedSession(stored: StoredSession) {
        restoringSession = true
        restoreError = null
        authErrorText = null
        render()
        val repository = newRepository()
        actions.run({
            repository.restoreSession(stored)
            val snapshot = runCatching { retrySessionRead("initial data", repository::snapshot) }
            repository to snapshot
        }, onError = { error ->
            val status = (error as? ApiError)?.status
            if (error is IOException || status == 408 || status == 429 || (status != null && status in 500..599)) {
                restoringSession = false
                restoreError = "Không kết nối được máy chủ để khôi phục phiên. Kiểm tra mạng rồi thử lại."
                render()
            } else {
                RepositoryProvider.sessionStorage(this).clear()
                restoringSession = false
                restoreError = null
                authErrorText = error.message ?: "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
                render()
            }
        }) { (repo, snapshotResult) ->
            RepositoryProvider.remote = repo
            restoringSession = false
            restoreError = null
            authErrorText = null
            role = repo.role.index
            snapshotResult.onSuccess { snapshot ->
                setSnapshot(snapshot)
            }.onFailure {
                remoteLoaded = false
                data = ScreenData()
                initControllers()
                UiUtils.toast(this, "Đã khôi phục phiên nhưng chưa tải được dữ liệu. Chọn Làm mới để thử lại.")
            }
            render()
        }
    }

    private fun initControllers() {
        caregiverController = CaregiverController(
            activity = this,
            store = data,
            actions = actions,
            content = content,
            scroll = scroll,
            drafts = drafts,
            fields = fields,
            consentHolder = { consent },
            setConsent = { consent = it },
            onNavigate = { target ->
                if (target.startsWith("detail:")) {
                    campaignId = target.substringAfter("detail:")
                    go("detail")
                } else {
                    if (target == "notifications") notificationInbox.reset()
                    go(target)
                }
            },
            onSwitchTab = { switchTab(it) },
            onOpenTicket = { openTicket(it) },
            onRenderRequest = { render() }
        )

        coordinatorController = CoordinatorController(
            activity = this,
            store = data,
            actions = actions,
            content = content,
            drafts = drafts,
            fields = fields,
            spinners = spinners,
            consentHolder = { consent },
            setConsent = { consent = it },
            onNavigate = { target ->
                when {
                    target.startsWith("manage:") -> {
                        campaignId = target.substringAfter("manage:")
                        go("manage")
                    }
                    target.startsWith("detail:") -> {
                        campaignId = target.substringAfter("detail:")
                        go("detail")
                    }
                    else -> go(target)
                }
            },
            onSwitchTab = { switchTab(it) },
            draftKey = ::draftKey,
            onOpenTicket = { openTicket(it) },
            onRenderRequest = { render() }
        )

        volunteerController = VolunteerController(
            activity = this,
            store = data,
            actions = actions,
            content = content,
            drafts = drafts,
            fields = fields,
            onChooseCampaign = { page, includeArchived -> chooseCampaign(page, includeArchived) },
            draftKey = ::draftKey,
            onScan = if (scannerAvailable) ::openTicketScanner else null,
            onRenderRequest = { render() }
        )

        donorController = DonorController(
            activity = this,
            store = data,
            actions = actions,
            content = content,
            drafts = drafts,
            fields = fields,
            spinners = spinners,
            setConsent = { consent = it },
            onNavigate = { target ->
                if (target.startsWith("pledge:")) {
                    campaignId = target.substringAfter("pledge:")
                    go("pledge")
                } else {
                    go(target)
                }
            },
            onSwitchTab = { switchTab(it) },
            onChooseCampaign = { page, includeArchived -> chooseCampaign(page, includeArchived) },
            draftKey = ::draftKey,
            onEditProfile = ::editProfileDialog
        )

        accountController = AccountController(
            activity = this,
            store = data,
            content = content,
            roles = roles,
            onRefresh = ::refreshRemote,
            onSignOut = ::signOut,
            onEditProfile = ::editProfileDialog
        )
    }

    private fun draftKey() = "$role:$screen:$campaignId"

    @Suppress("DEPRECATION")
    private fun openTicketScanner(selected: String) {
        capture()
        pendingScan = PendingScan(RepositoryProvider.currentGeneration(), selected)
        try {
            startActivityForResult(Intent().setClassName(this, SCANNER_ACTIVITY), SCAN_REQUEST)
        } catch (_: ActivityNotFoundException) {
            pendingScan = null
            UiUtils.toast(this, "Không mở được camera. Hãy nhập mã ngắn.")
        }
    }

    @Deprecated("Scanner bridge for the platform Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != SCAN_REQUEST) return
        val pending = pendingScan
        pendingScan = null
        if (resultCode != RESULT_OK || pending == null || !actions.connected || !remoteLoaded ||
            pending.generation != RepositoryProvider.currentGeneration() || pending.campaignId != campaignId ||
            role != 2 || screen != "tab" || tab != 0) return
        volunteerController.verifyScannedTicket(campaignId, data?.getStringExtra("ticket_payload").orEmpty())
    }

    private fun capture() {
        if (fields.isEmpty() && spinners.isEmpty() && consent == null) return
        val draft = drafts.getBundle(draftKey()) ?: Bundle()
        for ((key, field) in fields) draft.putString(key, field.text.toString())
        for ((key, spinner) in spinners) draft.putInt("spinner:$key", spinner.selectedItemPosition)
        consent?.let { draft.putBoolean("consent", it.isChecked) }
        drafts.putBundle(draftKey(), draft)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        capture()
        super.onSaveInstanceState(outState)
        outState.putBoolean("supabaseSession", RepositoryProvider.remote != null)
        outState.putString("authEmail", savedAuthEmail)
        outState.putInt("role", role)
        outState.putInt("tab", tab)
        outState.putString("screen", screen)
        outState.putString("campaign", campaignId)
        outState.putString("registration", registrationId)
        outState.putBundle("drafts", drafts)
        outState.putStringArrayList("back", back)
        outState.putInt("filter", filter)
        outState.putString("listFilter", listFilter)
    }

    private fun go(next: String) {
        capture()
        back.add(screen)
        screen = next
        hideKeyboard()
        render()
    }

    private fun switchTab(next: Int) {
        capture()
        tab = next
        if (role == 0 && next == 0 && filter == 9) filter = 0
        screen = "tab"
        back.clear()
        hideKeyboard()
        render()
    }

    @SuppressLint("GestureBackNavigation")
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() = navigateBack()

    private fun navigateBack() {
        if (isAuthScreen()) {
            finish()
            return
        }
        capture()
        when {
            back.isNotEmpty() -> {
                screen = back.removeAt(back.lastIndex)
                hideKeyboard()
                render()
            }
            screen != "tab" -> {
                screen = "tab"
                render()
            }
            tab != 0 -> switchTab(0)
            else -> finish()
        }
    }

    private fun updateBackHandler() {
        if (Build.VERSION.SDK_INT < 33) return
        val intercept = !isAuthScreen() && (back.isNotEmpty() || screen != "tab" || tab != 0)
        val callback = modernBack
        if (intercept && callback == null) {
            val handler = OnBackInvokedCallback { navigateBack() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, handler)
            modernBack = handler
        } else if (!intercept && callback != null) {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback)
            modernBack = null
        }
    }

    private fun hideKeyboard() {
        val focus = currentFocus ?: return
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(focus.windowToken, 0)
    }

    private fun showAccountMenu() {
        if (isAuthScreen()) return
        AlertDialog.Builder(this)
            .setTitle(roles[role])
            .setItems(arrayOf("Làm mới dữ liệu", "Sửa thông tin liên hệ", "Đăng xuất")) { _, which ->
                when (which) {
                    0 -> refreshRemote()
                    1 -> editProfileDialog()
                    else -> signOut()
                }
            }.show()
    }

    private fun renderAuthScreen() {
        val page = layoutInflater.inflate(R.layout.screen_auth, content, true)
        val restoreBox = page.findViewById<View>(R.id.auth_restore_box)
        val restoreMessage = page.findViewById<TextView>(R.id.auth_restore_message)
        val retryRestore = page.findViewById<View>(R.id.auth_retry_restore)
        val formContainer = page.findViewById<View>(R.id.auth_form_container)

        if (restoringSession || restoreError != null) {
            restoreBox.visibility = View.VISIBLE
            formContainer.visibility = if (restoringSession) View.GONE else View.VISIBLE
            restoreMessage.text = restoreError ?: "Đang khôi phục phiên đăng nhập..."
            retryRestore.visibility = if (restoreError != null) View.VISIBLE else View.GONE
            retryRestore.setOnClickListener {
                val stored = RepositoryProvider.sessionStorage(this).load()
                if (stored != null) restoreSavedSession(stored) else {
                    restoreError = null
                    render()
                }
            }
        } else {
            restoreBox.visibility = View.GONE
            formContainer.visibility = View.VISIBLE
        }

        val emailField = page.findViewById<EditText>(R.id.auth_email)
        val passwordField = page.findViewById<EditText>(R.id.auth_password)
        val errorView = page.findViewById<TextView>(R.id.auth_error)

        emailField.setText(savedAuthEmail)

        if (!authErrorText.isNullOrBlank()) {
            errorView.visibility = View.VISIBLE
            errorView.text = authErrorText
        } else {
            errorView.visibility = View.GONE
        }

        page.findViewById<View>(R.id.auth_sign_in).setOnClickListener {
            if (actions.busy) return@setOnClickListener
            val address = emailField.text.toString().trim()
            val secret = passwordField.text.toString()
            if (address.isBlank() || secret.isBlank()) {
                errorView.visibility = View.VISIBLE
                errorView.text = "Nhập đầy đủ email và mật khẩu."
                return@setOnClickListener
            }
            savedAuthEmail = address
            authErrorText = null
            errorView.visibility = View.GONE
            hideKeyboard()
            RepositoryProvider.nextGeneration()
            val repository = newRepository()
            actions.run({
                repository.signIn(address, secret)
                val snapshot = runCatching { retrySessionRead("initial data", repository::snapshot) }
                repository to snapshot
            }, onError = { error ->
                authErrorText = when (error) {
                    is ApiError -> error.message
                    is IOException -> "Không kết nối được máy chủ Supabase. Kiểm tra mạng và thử lại."
                    else -> error.message ?: "Đăng nhập không thành công."
                }
                errorView.visibility = View.VISIBLE
                errorView.text = authErrorText
            }) { (repo, snapshotResult) ->
                passwordField.setText("")
                RepositoryProvider.remote = repo
                restoreError = null
                clearNavigation()
                role = repo.role.index
                snapshotResult.onSuccess { snapshot ->
                    setSnapshot(snapshot)
                }.onFailure {
                    remoteLoaded = false
                    data = ScreenData()
                    initControllers()
                    UiUtils.toast(this, "Đã đăng nhập nhưng chưa tải được dữ liệu. Chọn Làm mới để thử lại.")
                }
                render()
            }
        }

        page.findViewById<View>(R.id.auth_sign_up).setOnClickListener {
            val address = emailField.text.toString().trim()
            val secret = passwordField.text.toString()
            if (address.isBlank() || secret.length < 8) {
                errorView.visibility = View.VISIBLE
                errorView.text = "Nhập email và mật khẩu ít nhất 8 ký tự."
                return@setOnClickListener
            }
            savedAuthEmail = address
            val repository = newRepository()
            hideKeyboard()
            actions.run({ repository.signUp(address, secret) }) {
                verifyEmailDialog(repository, address, null)
            }
        }

        page.findViewById<View>(R.id.auth_forgot_password).setOnClickListener {
            val address = emailField.text.toString().trim()
            if (address.isBlank()) {
                errorView.visibility = View.VISIBLE
                errorView.text = "Nhập email cần khôi phục mật khẩu."
                return@setOnClickListener
            }
            savedAuthEmail = address
            val repository = newRepository()
            hideKeyboard()
            actions.run({ repository.requestPasswordReset(address) }) {
                verifyEmailDialog(repository, address, passwordField)
            }
        }
    }

    private fun editProfileDialog() {
        val remote = RepositoryProvider.remote ?: return
        val form = layoutInflater.inflate(R.layout.dialog_edit_profile, null, false)
        val emailView = form.findViewById<TextView>(R.id.edit_profile_email)
        val roleView = form.findViewById<TextView>(R.id.edit_profile_role)
        val nameField = form.findViewById<EditText>(R.id.edit_profile_name)
        val phoneField = form.findViewById<EditText>(R.id.edit_profile_phone)

        emailView.text = "Email: ${remote.userEmail.ifBlank { "—" }}"
        roleView.text = "Vai trò: ${roles[role]}"
        nameField.setText(remote.profileName)
        phoneField.setText(remote.profilePhone)

        val dialog = AlertDialog.Builder(this)
            .setTitle("Sửa thông tin liên hệ")
            .setView(form)
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Lưu", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val newName = nameField.text.toString().trim()
                val newPhone = phoneField.text.toString().trim()
                if (newName.isBlank()) {
                    nameField.error = "Nhập tên hiển thị."
                    return@setOnClickListener
                }
                actions.run({
                    remote.updateMyProfile(newName, newPhone)
                    remote.snapshot()
                }) { snapshot ->
                    dialog.dismiss()
                    setSnapshot(snapshot)
                    render()
                    UiUtils.toast(this, "Đã cập nhật thông tin liên hệ.")
                }
            }
        }
        dialog.show()
    }

    private fun verifyEmailDialog(repository: SupabaseRepository, email: String, loginPassword: EditText?) {
        val reset = loginPassword != null
        val form = layoutInflater.inflate(R.layout.dialog_password_reset, null, false)
        val code = form.findViewById<EditText>(R.id.recovery_code)
        val password = form.findViewById<EditText>(R.id.new_password)
        password.visibility = if (reset) View.VISIBLE else View.GONE
        val dialog = AlertDialog.Builder(this).setTitle(if (reset) "Đặt lại mật khẩu" else "Xác nhận email")
            .setMessage("Mở email đã nhận và nhập mã xác nhận.").setView(form)
            .setPositiveButton(if (reset) "Lưu mật khẩu" else "Xác nhận", null)
            .setNegativeButton("Quay lại", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val token = code.text.toString().trim()
                val secret = password.text.toString()
                if (!token.matches(Regex("[0-9]{6,10}"))) {
                    code.error = "Nhập mã trong email."
                    return@setOnClickListener
                }
                if (reset && secret.length < 8) {
                    password.error = "Nhập mật khẩu mới từ 8 ký tự."
                    return@setOnClickListener
                }
                actions.run({
                    if (reset) repository.resetPassword(email, token, secret)
                    else repository.confirmSignup(email, token)
                }) {
                    dialog.dismiss()
                    loginPassword?.setText("")
                    UiUtils.toast(
                        this,
                        if (reset) "Đã đổi mật khẩu. Hãy đăng nhập lại."
                        else "Đã xác nhận email. Bạn có thể đăng nhập."
                    )
                }
            }
        }
        dialog.show()
    }

    private fun clearNavigation() {
        notificationInbox.reset()
        fields.clear()
        spinners.clear()
        drafts.clear()
        consent = null
        screen = "tab"
        tab = 0
        filter = 0
        listFilter = "Tất cả"
        back.clear()
        campaignId = "c1"
        registrationId = "R0013"
    }

    private fun signOut() {
        RepositoryProvider.nextGeneration()
        RepositoryProvider.sessionStorage(this).clear()
        val previous = RepositoryProvider.remote
        RepositoryProvider.remote = null
        savedAuthEmail = ""
        restoringSession = false
        restoreError = null
        authErrorText = null
        clearNavigation()
        role = 0
        data = ScreenData()
        remoteLoaded = false
        initControllers()
        render()

        if (previous != null) {
            actions.revokeSession({ previous.signOut() }) { serverRevoked ->
                if (!serverRevoked) {
                    UiUtils.toast(this, "Đã đăng xuất trên máy, chưa xác nhận thu hồi phiên trên máy chủ.")
                }
            }
        }
    }

    private fun refreshRemote() {
        val remote = RepositoryProvider.remote ?: return
        capture()
        actions.run({ remote.snapshot() }, onError = { error ->
            remoteLoaded = false
            render()
            actions.showError(error)
        }) { snapshot ->
            role = remote.role.index
            setSnapshot(snapshot)
            render()
        }
    }

    private fun canPollRemote(): Boolean =
        refreshActive && hasWindowFocus() && currentFocus !is EditText &&
            (screen == "tab" || screen in setOf("detail", "manage", "ticket"))

    private fun pollRemote() {
        val remote = RepositoryProvider.remote ?: return
        if (!canPollRemote()) return
        if (remoteLoaded && screen == "tab" && tab == 2 && (role == 0 || role == 3)) {
            donorController.pollPublishedReports()
            return
        }
        actions.poll(remote::snapshot) { snapshot ->
            if (!canPollRemote() || (remoteLoaded && snapshot.snapshotKey == data.snapshotKey)) return@poll
            val currentScroll = scroll.scrollY
            capture()
            role = remote.role.index
            setSnapshot(snapshot)
            render()
            scroll.post { scroll.scrollTo(0, currentScroll) }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshActive = true
        refreshHandler.postDelayed(autoRefresh, AUTO_REFRESH_INTERVAL_MS)
    }

    override fun onPause() {
        refreshActive = false
        refreshHandler.removeCallbacks(autoRefresh)
        super.onPause()
    }

    override fun onDestroy() {
        if (::actions.isInitialized) actions.close()
        super.onDestroy()
    }

    /** Called by RenderPreview reflection and runtime. */
    open fun render() {
        initializeData()
        if (!::caregiverController.isInitialized) initControllers()
        fields.clear()
        spinners.clear()
        consent = null
        content.removeAllViews()

        val statusLabel = findViewById<TextView>(R.id.connection_status)
        statusLabel.visibility = if (actions.connected && remoteLoaded) View.VISIBLE else View.GONE

        val roleSwitch = findViewById<View>(R.id.role_switch)
        if (isAuthScreen()) {
            roleSwitch.visibility = View.GONE
            nav.visibility = View.GONE
            renderAuthScreen()
            updateBackHandler()
            scroll.post { scroll.scrollTo(0, 0) }
            return
        }

        roleSwitch.visibility = View.VISIBLE
        nav.visibility = View.VISIBLE
        UiUtils.text(findViewById(R.id.app_root), R.id.role_switch, "${shortRoles[role]} \u25BE")
        drawNav()
        if (actions.connected && !remoteLoaded) {
            val retryCard = UiUtils.inflate(layoutInflater, R.layout.item_empty, content)
            UiUtils.text(retryCard, R.id.empty_title, "Chưa tải được dữ liệu Supabase")
            UiUtils.text(retryCard, R.id.empty_subtitle, "Kiểm tra kết nối mạng rồi thử lại.")
            UiUtils.visible(retryCard, R.id.empty_retry, true)
            UiUtils.click(retryCard, R.id.empty_retry, ::refreshRemote)
            updateBackHandler()
            return
        }
        val independentTab = screen == "tab" && (role == 0 && tab == 1 || role in setOf(0, 3) && tab == 2 ||
            role == 3 && tab == 1 || tab == 3)
        if (actions.connected && data.campaigns.isEmpty() && screen !in setOf("create", "notifications", "ticket") &&
            !independentTab) {
            UiUtils.empty(layoutInflater, content, "Chưa có đợt hỗ trợ", "Các đợt trong phạm vi của bạn sẽ xuất hiện ở đây.")
            if (role == 1) coordinatorController.renderCampaigns()
            return
        }
        if (actions.connected && data.campaigns.none { it.id == campaignId } && data.campaigns.isNotEmpty()) {
            if (screen in setOf("detail", "form", "assisted", "manage", "schedule", "pledge")) {
                screen = "tab"
                back.clear()
                UiUtils.toast(this, "Đợt này không còn trong phạm vi truy cập.")
            }
            campaignId = data.campaigns.first().id
        }
        if (screen != "tab") UiUtils.click(UiUtils.inflate(layoutInflater, R.layout.item_back, content), R.id.back_button, ::navigateBack)
        when (screen) {
            "detail" -> detail()
            "form" -> caregiverController.renderForm(campaignId) { regId ->
                registrationId = regId
                screen = "success"
                back.clear()
                hideKeyboard()
                render()
            }
            "assisted" -> coordinatorController.renderAssistedForm(campaignId) { regId ->
                registrationId = regId
                screen = "success"
                back.clear()
                back.add("manage")
                hideKeyboard()
                render()
            }
            "success" -> success()
            "ticket" -> caregiverController.renderTicket(registrationId)
            "notifications" -> if (role == 0 && actions.connected) notificationInbox.render() else renderTab()
            "manage" -> {
                val selected = data.campaign(campaignId)
                if (selected.archived) {
                    detail()
                } else {
                    coordinatorController.renderManage(campaignId, listFilter) {
                        listFilter = it
                        render()
                    }
                    if (actions.connected && role == 1) {
                        UiUtils.visible(content, R.id.report_workflow_action, true)
                        UiUtils.click(content, R.id.report_workflow_action) { reportController.open(selected) }
                    }
                }
            }
            "create" -> coordinatorController.renderCreateCampaign { newId ->
                campaignId = newId
                screen = "manage"
                back.clear()
                hideKeyboard()
                render()
            }
            "schedule" -> coordinatorController.renderSchedule(campaignId) { navigateBack() }
            "pledge" -> donorController.renderPledge(campaignId)
            else -> renderTab()
        }
        updateBackHandler()
        scroll.post { scroll.scrollTo(0, 0) }
    }

    private fun renderTab() {
        if (tab == 3) {
            accountController.renderProfile(role)
            return
        }
        when (role) {
            0 -> when (tab) {
                0 -> caregiverController.renderHome(filter) {
                    filter = it
                    render()
                }
                1 -> caregiverController.renderMyRegistrations(filter) {
                    filter = it
                    render()
                }
                else -> donorController.renderImpact()
            }
            1 -> when (tab) {
                0 -> coordinatorController.renderDashboard()
                1 -> coordinatorController.renderCampaigns()
                else -> donorController.renderReports(::editSupply, reportController::open, reportController::renderClosedReport)
            }
            2 -> when (tab) {
                0 -> volunteerController.renderDistribution()
                1 -> volunteerController.renderHandedOver()
                else -> volunteerController.renderHelp()
            }
            else -> when (tab) {
                0 -> donorController.renderDonorHome()
                1 -> donorController.renderCommitments()
                else -> donorController.renderReports(null)
            }
        }
    }

    private fun drawNav() {
        nav.removeAllViews()
        val icons = if (role == 2) arrayOf("scan", "check", "heart", "user")
        else arrayOf("home", "ticket", "chart", "user")
        for ((index, title) in tabs[role].withIndex()) {
            val item = UiUtils.inflate(layoutInflater, R.layout.item_nav, nav)
            val selected = index == tab
            val color = getColor(if (selected) R.color.green else R.color.muted)
            item.findViewById<UiIcon>(R.id.nav_icon).setIcon(icons[index], color)
            val label = item.findViewById<TextView>(R.id.nav_label)
            label.text = title
            label.setTextColor(color)
            label.typeface = UiUtils.typeface(selected)
            item.contentDescription = title
            item.setBackgroundResource(if (selected) R.drawable.ui_nav_selected else R.drawable.ui_nav)
            item.setOnClickListener { switchTab(index) }
        }
    }

    private fun detail() {
        val campaign = data.campaign(campaignId)
        caregiverController.renderDetail(campaignId)
        if (campaign.archived) {
            findViewById<View>(R.id.detail_archived)?.let { UiUtils.visible(it, R.id.detail_archived, true) }
            val container = findViewById<LinearLayout>(R.id.detail_report)
            if (container != null) {
                if (campaign.closed && role == 1) {
                    UiUtils.visible(content, R.id.detail_report_action, true)
                    UiUtils.click(content, R.id.detail_report_action) { reportController.open(campaign) }
                } else donorController.renderReportCard(container, campaign)
            }
        } else if (role == 3) {
            val page = content
            UiUtils.visible(page, R.id.detail_pledge_action, true)
            UiUtils.click(page, R.id.detail_pledge_action) { go("pledge") }
        }
    }

    private fun success() {
        val registration = data.registration(registrationId)
        if (registration == null) {
            val msg = layoutInflater.inflate(R.layout.item_message, content, true)
            UiUtils.text(msg, R.id.message_text, "Không tìm thấy đăng ký.")
            return
        }
        val campaign = data.campaign(registration.campaignId)
        val page = layoutInflater.inflate(R.layout.screen_success, content, true)
        UiUtils.text(page, R.id.success_campaign, campaign.title)
        UiUtils.text(page, R.id.success_date, "${campaign.date()} · 1 suất ăn")
        if (registration.appointmentCode.isNotEmpty()) {
            UiUtils.text(page, R.id.page_subtitle, "Mã hẹn: ${registration.appointmentCode}\n${registration.appointmentNote}")
        }
        UiUtils.text(
            page, R.id.success_action,
            if (role == 1) "Về danh sách để sắp xếp" else "Theo dõi đăng ký"
        )
        UiUtils.click(page, R.id.success_action) {
            if (role == 1) {
                screen = "manage"
                back.clear()
                render()
            } else {
                switchTab(1)
            }
        }
    }

    private fun openTicket(registration: DemoStore.Registration) {
        val index = data.registrations.indexOfFirst { it.id == registration.id }
        if (index < 0) data.registrations.add(registration) else data.registrations[index] = registration
        registrationId = registration.id
        campaignId = registration.campaignId
        go("ticket")
    }

    private fun editSupply(campaign: DemoStore.Campaign) {
        val form = layoutInflater.inflate(R.layout.dialog_supply, null, false)
        val infoView = form.findViewById<TextView>(R.id.supply_commitments_info)
        val confirmed = form.findViewById<EditText>(R.id.supply_confirmed)
        val prepared = form.findViewById<EditText>(R.id.supply_prepared)
        val note = form.findViewById<EditText>(R.id.supply_note)

        val fromCommitments = if (actions.connected) maxOf(0, campaign.confirmed - campaign.selfPrepared) else 0
        if (actions.connected) {
            infoView.visibility = View.VISIBLE
            infoView.text = "Từ cam kết đã xác nhận: $fromCommitments suất · Tổng xác nhận = tự chuẩn bị + $fromCommitments"
            confirmed.setText(campaign.selfPrepared.toString())
        } else {
            infoView.visibility = View.GONE
            confirmed.setText(campaign.confirmed.toString())
        }
        prepared.setText(campaign.prepared.toString())
        note.setText(campaign.note)

        val dialog = AlertDialog.Builder(this)
            .setTitle("Cập nhật nguồn đợt hỗ trợ")
            .setView(form)
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Lưu", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val selfCount = confirmed.text.toString().trim().toIntOrNull() ?: -1
                val preparedCount = prepared.text.toString().trim().toIntOrNull() ?: -1
                val receivedCount = data.received(campaign)
                val totalConfirmed = selfCount + fromCommitments
                val minimumTotal = maxOf(data.assigned(campaign.id), receivedCount)
                val minimumSelf = maxOf(if (actions.connected) 0 else 1, minimumTotal - fromCommitments)
                val maxSelf = maxOf(0, 1000 - fromCommitments)
                if (selfCount !in minimumSelf..maxSelf) {
                    confirmed.error = "Từ $minimumSelf đến $maxSelf suất"
                    return@setOnClickListener
                }
                if (preparedCount !in receivedCount..totalConfirmed) {
                    prepared.error = "Từ $receivedCount đến $totalConfirmed suất"
                    return@setOnClickListener
                }
                actions.updateSelfSupply(campaign, selfCount, preparedCount, note.text.toString().trim()) {
                    dialog.dismiss()
                    render()
                }
            }
        }
        dialog.show()
    }

    private fun chooseCampaign(page: View, includeArchived: Boolean): String? {
        val options = data.campaigns.filter {
            if (actions.connected && role == 3 && includeArchived) it.archived
            else includeArchived || !it.archived
        }
        if (options.isEmpty()) {
            UiUtils.text(page, R.id.campaign_picker, "Chưa có đợt phù hợp")
            return null
        }
        val selected = options.firstOrNull { it.id == campaignId } ?: options.first()
        campaignId = selected.id
        UiUtils.text(page, R.id.campaign_picker, "${selected.title} \u25BE")
        UiUtils.click(page, R.id.campaign_picker) {
            val names = options.map { "${it.title} · ${it.date()}" }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("Chọn đợt hỗ trợ")
                .setItems(names) { _, which ->
                    capture()
                    campaignId = options[which].id
                    render()
                }
                .show()
        }
        return selected.id
    }
}
