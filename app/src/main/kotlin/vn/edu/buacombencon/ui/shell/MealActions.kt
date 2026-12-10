package vn.edu.buacombencon.ui.shell

import android.app.Activity
import android.app.AlertDialog
import org.json.JSONObject
import vn.edu.buacombencon.DemoStore
import vn.edu.buacombencon.ScreenData
import vn.edu.buacombencon.data.RepositoryProvider
import vn.edu.buacombencon.data.remote.ApiError
import vn.edu.buacombencon.data.remote.SupabaseRepository
import java.io.IOException
import java.util.concurrent.Executors

internal class MealActions(
    private val activity: Activity,
    private val update: (ScreenData) -> Unit
) {
    private val worker = Executors.newSingleThreadExecutor()
    private val signOutWorker = Executors.newSingleThreadExecutor()
    private var progress: AlertDialog? = null
    private var polling = false
    val busy: Boolean get() = progress != null
    val connected: Boolean get() = RepositoryProvider.remote != null

    fun close() {
        progress?.dismiss()
        worker.shutdown()
        signOutWorker.shutdown()
    }

    fun <T> run(
        task: () -> T,
        onError: (Exception) -> Unit = ::showError,
        onSuccess: (T) -> Unit
    ) {
        if (progress != null) return
        val expectedGen = RepositoryProvider.currentGeneration()
        progress = AlertDialog.Builder(activity).setMessage("Đang kết nối với Supabase...")
            .setCancelable(false).show()
        worker.execute {
            val result = runCatching(task)
            activity.runOnUiThread {
                if (activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                progress?.dismiss()
                progress = null
                if (expectedGen != RepositoryProvider.currentGeneration()) return@runOnUiThread
                result.fold(onSuccess) { failure ->
                    onError(failure as? Exception ?: throw failure)
                }
            }
        }
    }

    fun <T> poll(task: () -> T, onSuccess: (T) -> Unit) {
        if (busy || polling) return
        val generation = RepositoryProvider.currentGeneration()
        polling = true
        worker.execute {
            val result = runCatching(task)
            activity.runOnUiThread {
                polling = false
                if (!activity.isDestroyed && !activity.isFinishing && !busy &&
                    generation == RepositoryProvider.currentGeneration()) result.onSuccess(onSuccess)
            }
        }
    }

    fun revokeSession(task: () -> Boolean, onDone: (Boolean) -> Unit) {
        val expectedGen = RepositoryProvider.currentGeneration()
        signOutWorker.execute {
            val ok = runCatching(task).getOrDefault(false)
            activity.runOnUiThread {
                if (!activity.isDestroyed && !activity.isFinishing &&
                    expectedGen == RepositoryProvider.currentGeneration()) onDone(ok)
            }
        }
    }

    fun action(
        name: String,
        vararg arguments: Pair<String, Any?>,
        onError: (Exception) -> Unit = ::showError,
        onSuccess: (JSONObject) -> Unit
    ) {
        val remote = checkNotNull(RepositoryProvider.remote)
        run({
            val result = remote.rpc(name, *arguments)
            result to runCatching { remote.snapshot() }
        }, onError) { (result, snapshot) ->
            snapshot.onSuccess(update).onFailure {
                UiUtils.info(activity, "Đã lưu trên Supabase", "Chưa tải được dữ liệu mới. Hãy dùng nút Làm mới.")
            }
            onSuccess(result)
        }
    }

    fun reload(remote: SupabaseRepository, onDone: (ScreenData) -> Unit) {
        run({ remote.snapshot() }) { snapshot ->
            update(snapshot)
            onDone(snapshot)
        }
    }

    fun register(
        campaignId: String, name: String, phone: String, note: String, assisted: Boolean,
        complete: Boolean = true,
        onRegistered: (String) -> Unit
    ) {
        action("submit_registration", "p_campaign_id" to campaignId, "p_recipient_name" to name,
            "p_phone" to phone, "p_note" to note, "p_is_assisted" to assisted,
            "p_consent" to true, "p_is_complete" to complete) {
            onRegistered(it.getString("id"))
        }
    }

    fun saveCommitment(
        campaignId: String,
        quantity: Int,
        cadence: String,
        requestId: String,
        onDone: (JSONObject) -> Unit
    ) {
        action(
            "save_commitment",
            "p_campaign_id" to campaignId,
            "p_quantity" to quantity,
            "p_cadence" to cadence,
            "p_consent" to true,
            "p_request_id" to requestId
        ) { onDone(it) }
    }

    fun reviewCommitment(
        commitmentId: String,
        decision: String,
        confirmedQuantity: Int?,
        reviewNote: String,
        expectedUpdatedAt: String?,
        onDone: (JSONObject) -> Unit
    ) {
        action(
            "review_commitment",
            "p_commitment_id" to commitmentId,
            "p_decision" to decision,
            "p_confirmed_quantity" to confirmedQuantity,
            "p_review_note" to reviewNote,
            "p_expected_updated_at" to expectedUpdatedAt?.takeIf { it.isNotBlank() }
        ) { onDone(it) }
    }

    fun updateSelfSupply(
        campaign: DemoStore.Campaign,
        selfPrepared: Int,
        prepared: Int,
        note: String,
        onDone: () -> Unit
    ) {
        action(
            "update_campaign_self_supply",
            "p_campaign_id" to campaign.id,
            "p_self_prepared" to selfPrepared,
            "p_prepared" to prepared,
            "p_note" to note
        ) { onDone() }
    }

    fun updateSupply(campaign: DemoStore.Campaign, confirmed: Int, prepared: Int, note: String, onDone: () -> Unit) {
        action("update_campaign_supply", "p_campaign_id" to campaign.id,
            "p_confirmed" to confirmed, "p_prepared" to prepared, "p_note" to note) { onDone() }
    }

    fun showError(error: Exception) {
        val message = when (error) {
            is ApiError, is IllegalArgumentException, is IllegalStateException -> error.message.orEmpty()
            is IOException -> "Không nhận được phản hồi từ Supabase. Làm mới dữ liệu trước khi gửi lại."
            else -> "Không tải được dữ liệu Supabase. Kiểm tra cấu hình và thử lại."
        }
        UiUtils.info(activity, "Chưa thể hoàn tất", message)
    }
}
