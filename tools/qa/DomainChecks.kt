import android.content.ContextWrapper
import android.content.SharedPreferences
import java.awt.image.BufferedImage
import java.lang.reflect.Proxy
import java.nio.file.Path
import javax.imageio.ImageIO
import org.json.JSONObject
import vn.edu.buacombencon.DemoStore
import vn.edu.buacombencon.DemoStore.Companion.ALLOCATED
import vn.edu.buacombencon.DemoStore.Companion.CANCELLED
import vn.edu.buacombencon.DemoStore.Companion.PENDING
import vn.edu.buacombencon.DemoStore.Companion.RECEIVED
import vn.edu.buacombencon.DemoStore.Companion.REJECTED
import vn.edu.buacombencon.DemoStore.Companion.WAITING
import vn.edu.buacombencon.QrCode

object DomainChecks {
    private val values = mutableMapOf<String, Any?>()
    private var passed = 0

    private fun verify(condition: Boolean, name: String) {
        check(condition) { name }
        println("PASS $name")
        passed++
    }

    fun preferences(): SharedPreferences = prefProxy(SharedPreferences::class.java)

    private fun <T> prefProxy(type: Class<T>): T {
        val proxy = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { receiver, method, args ->
            when (method.name) {
                "edit" -> prefProxy(SharedPreferences.Editor::class.java)
                "getString" -> values.getOrDefault(args[0] as String, args[1])
                "apply" -> null
                "commit" -> true
                "clear" -> receiver.also { values.clear() }
                "remove" -> receiver.also { values.remove(args[0] as String) }
                else -> if (method.name.startsWith("put")) {
                    receiver.also { values[args[0] as String] = args[1] }
                } else null
            }
        }
        return type.cast(proxy)
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val context = object : ContextWrapper(null) {
            override fun getSharedPreferences(name: String, mode: Int) = preferences()
        }
        val store = DemoStore(context)
        val closed = runCatching { store.register("c1", "Test family", "0900000000", "", false, true) }
        verify(closed.exceptionOrNull() is IllegalStateException, "reject registration when campaign is closed")
        verify(store.assigned("c1") == 30 && store.count("c1", WAITING) == 5,
            "30 allocated or received and 5 waiting in seeded campaign")
        val own = checkNotNull(store.registration("R0013"))
        verify(own.code == "BC0013", "sample short code maps to the intended registration")
        verify(store.claimError(own, "c2")?.contains("không thuộc") == true,
            "reject code belonging to another campaign")
        verify(store.claimError(own, "c1") == null, "allocated current-day code accepted")
        val current = store.campaign("c1")
        val prepared = current.prepared
        current.prepared = store.received(current)
        verify(store.claimError(own, "c1") != null, "reject handover beyond actual prepared supply")
        current.prepared = prepared
        own.status = RECEIVED
        store.save()
        verify(store.claimError(own, "c1")?.contains("đã được sử dụng") == true, "reject repeated handover")
        verify(store.claimError(null, "c1") != null, "reject unknown code")
        val registration = store.register("c2", "Test family", "0900000000", "", true, false)
        verify(registration.status == PENDING, "submission does not grant a meal automatically")
        val duplicate = runCatching { store.register("c2", "Test family", "0900000000", "", true, false) }
        verify(duplicate.exceptionOrNull() is IllegalStateException,
            "reject a second active self registration for same campaign")
        store.allocate(registration)
        verify(registration.status == ALLOCATED, "coordinator allocates using confirmed supply")
        verify(store.claimError(registration, "c2") != null, "reject handover before campaign day")
        registration.status = CANCELLED
        store.save()
        verify(store.claimError(registration, "c2") != null, "cancelled code cannot be redeemed")
        val waiting = checkNotNull(store.registration("R0031"))
        store.allocate(waiting)
        verify(waiting.status == WAITING, "full confirmed supply keeps applicant waiting")
        checkNotNull(store.registration("R0014")).status = CANCELLED
        store.allocate(waiting)
        verify(waiting.status == ALLOCATED && store.assigned("c1") == 30,
            "released allocation can be reassigned without exceeding capacity")
        val reloaded = DemoStore(context)
        verify(reloaded.registration(registration.id)?.status == CANCELLED, "local changes survive store recreation")
        val archived = store.campaign("c0")
        val received = store.received(archived)
        verify(archived.prepared == 30 && received == 28 && archived.prepared - received == 2,
            "historical reconciliation keeps unhanded meals visible")
        val future = store.campaign("c2")
        val confirmed = future.confirmed
        future.pledged += 20
        store.save()
        verify(future.confirmed == confirmed, "pledged meals remain separate from confirmed supply")
        verify(store.updateSupply(future, 50, 45, "Cập nhật thử") == null,
            "valid supply update persists on c2")
        verify(future.confirmed == 50 && future.prepared == 45, "confirmed and prepared updated")
        verify(store.updateSupply(future, 40, 45, "Sai số lượng") != null,
            "reject prepared exceeding confirmed supply")
        verify(store.updateSupply(future, 0, 0, "Số lượng không hợp lệ") != null,
            "reject confirmed count below minimum threshold")
        store.updateSupply(future, confirmed, 0, "")

        val newCamp = DemoStore.Campaign("c_test", "Đợt thử nghiệm mới", "Bữa trưa", 2, 25, "11:00 – 12:00")
        store.campaigns.add(0, newCamp)
        verify(newCamp.volunteers.contains("33333333-3333-3333-3333-333333333333"), "new campaign assigns default volunteer")
        verify(store.assignVolunteer("c_test", "volunteer_custom_id"), "assign volunteer succeeds")
        verify(newCamp.volunteers.contains("volunteer_custom_id"), "custom volunteer assigned to campaign")
        verify(!store.assignVolunteer("c_test", "volunteer_custom_id"), "duplicate assignment handled gracefully")

        // Multi-role synchronization & boundary tests
        future.registrationOpen = false
        val submitClosed = runCatching { store.register("c2", "Người nhận đóng đợt", "0901234567", "", true, false) }
        verify(submitClosed.exceptionOrNull() is IllegalStateException, "caregiver registration rejected when coordinator closes intake")
        future.registrationOpen = true
        val submitReopened = store.register("c2", "Người nhận mở lại", "0901234567", "", true, false)
        verify(submitReopened.status == PENDING, "caregiver registration succeeds when intake reopened")
        val duplicateReopened = runCatching { store.register("c2", "Người nhận mở lại", "0901234567", "", true, false) }
        verify(duplicateReopened.exceptionOrNull() is IllegalStateException, "caregiver duplicate registration on same campaign rejected")

        // Plan 02 tests: Assisted registration, incomplete flag and supplementation
        val assistedIncomplete = store.register("c2", "Người nhận hỗ trợ", "0907654321", "Cần bổ sung", mine = false, assisted = true, complete = false)
        verify(assistedIncomplete.status == PENDING && assistedIncomplete.assisted && !assistedIncomplete.complete,
            "assisted registration created in pending state with incomplete flag")
        verify(store.completeRegistration(assistedIncomplete.id, "Đã bổ sung giấy tờ"),
            "completeRegistration updates incomplete flag")
        verify(assistedIncomplete.complete, "registration is marked complete")
        val duplicateCrossChannel = runCatching {
            store.register("c2", "  NGƯỜI NHẬN  HỖ TRỢ ", "+84 907-654-321", "", mine = false, assisted = true)
        }
        verify(duplicateCrossChannel.exceptionOrNull() is IllegalStateException,
            "reject duplicate registration for the same normalized name and phone")
        val duplicateSelfAsAssisted = runCatching {
            store.register("c2", "Người nhận mở lại", "0901234567", "", mine = false, assisted = true)
        }
        verify(duplicateSelfAsAssisted.exceptionOrNull() is IllegalStateException,
            "reject duplicate registration across self and assisted channels")
        val sharedPhone = store.register("c2", "Người nhận khác", "0907654321", "", mine = false, assisted = true)
        verify(sharedPhone.status == PENDING, "allow a separate recipient with the same contact phone")

        // Plan 03 tests: Condition review, batch allocation, late review and waitlist reallocation
        val unreviewed = store.register("c2", "Người chờ xét 1", "0901112233", "", mine = false, assisted = true, complete = true)
        val rejectedReg = store.register("c2", "Người không đạt", "0902223344", "", mine = false, assisted = true, complete = true)
        val incompleteReview = store.register("c2", "Người thiếu thông tin", "0903334455", "", mine = false, assisted = true, complete = false)

        val failIncomplete = runCatching { store.review(incompleteReview, true) }
        verify(failIncomplete.exceptionOrNull() is IllegalStateException, "cannot approve incomplete registration")

        store.review(rejectedReg, false)
        verify(rejectedReg.status == REJECTED, "rejected registration marked REJECTED")

        store.review(unreviewed, true)
        store.review(submitReopened, true)
        store.review(assistedIncomplete, true)
        verify(unreviewed.status == PENDING && unreviewed.reviewed, "approved registration before allocation remains PENDING")

        // First allocation
        future.confirmed = 2
        val (allocatedCount, waitingCount) = store.allocateCampaign("c2")
        verify(future.allocated, "campaign marked as allocated")
        verify(store.assigned("c2") <= future.confirmed, "assigned count does not exceed confirmed supply")

        // Late review enters waiting list
        val lateApplicant = store.register("c2", "Người xét muộn", "0904445566", "", mine = false, assisted = true, complete = true)
        store.review(lateApplicant, true)
        verify(lateApplicant.status == WAITING, "late reviewed applicant enters waitlist directly")

        // Cancellation and reallocation
        val assignedReg = store.inCampaign("c2").first { it.status == ALLOCATED }
        store.cancelRegistration(assignedReg.id)
        verify(assignedReg.status == CANCELLED, "cancelled registration releases slot")

        val reallocated = store.reallocateMeal("c2")
        verify(reallocated != null && reallocated.status == ALLOCATED, "first waitlisted applicant reallocated")
        verify(store.assigned("c2") == future.confirmed, "reallocation restores assigned count to full capacity")
        verify(store.reallocateMeal("c2") == null, "cannot reallocate when capacity is already full")

        val reopened = DemoStore(context)
        verify(reopened.registration(incompleteReview.id)?.complete == false,
            "incomplete assisted registration remains incomplete after restart")
        verify(reopened.registration(lateApplicant.id)?.reviewed == true && reopened.campaign("c2").allocated,
            "review and first allocation remain recorded after restart")
        verify(reopened.campaign("c_test").volunteers.contains("volunteer_custom_id"),
            "campaign volunteer assignment survives restart")

        val third = reopened.campaign("c3")
        third.confirmed = 1
        val laterCompletion = reopened.register("c3", "Đủ thông tin sau", "0904532101", "", false, true, false)
        val earlierCompletion = reopened.register("c3", "Đủ thông tin trước", "0904532102", "", true, false)
        reopened.completeRegistration(laterCompletion.id, "")
        reopened.review(laterCompletion, true)
        reopened.review(earlierCompletion, true)
        val reordered = DemoStore(context)
        reordered.allocateCampaign("c3")
        verify(reordered.registration(earlierCompletion.id)?.status == ALLOCATED &&
            reordered.registration(laterCompletion.id)?.status == WAITING,
            "allocate by information completion order after restart")

        val legacyState = JSONObject(values.getValue("state") as String)
        val legacyCampaigns = legacyState.getJSONArray("campaigns")
        for (index in 0 until legacyCampaigns.length()) {
            legacyCampaigns.getJSONObject(index).remove("allocated")
        }
        val legacyRegistrations = legacyState.getJSONArray("registrations")
        for (index in 0 until legacyRegistrations.length()) {
            legacyRegistrations.getJSONObject(index).remove("reviewed")
        }
        values["state"] = legacyState.toString()
        val fromLegacy = DemoStore(context)
        verify(fromLegacy.campaign("c1").allocated && fromLegacy.registration("R0032")?.reviewed == true,
            "preserve already allocated campaigns and waitlisted applicants in older saved data")

        val qr = QrCode("BC0013")
        val image = BufferedImage(290, 290, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val col = x / 10 - 4
                val row = y / 10 - 4
                val dark = col in 0 until 21 && row in 0 until 21 && qr.modules[row][col]
                image.setRGB(x, y, if (dark) 0 else 0xffffff)
            }
        }
        ImageIO.write(image, "png", Path.of(args[0], "qr-native-encoder.png").toFile())
        println("TOTAL $passed checks passed")
    }
}
