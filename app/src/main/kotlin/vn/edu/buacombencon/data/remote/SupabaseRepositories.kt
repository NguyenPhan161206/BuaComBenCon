package vn.edu.buacombencon.data.remote

import android.net.Uri
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import vn.edu.buacombencon.DemoStore
import vn.edu.buacombencon.ScreenData
import vn.edu.buacombencon.domain.model.CampaignSchedule
import vn.edu.buacombencon.domain.model.Commitment
import vn.edu.buacombencon.domain.model.MealNotification
import vn.edu.buacombencon.domain.model.ScheduleMilestone
import vn.edu.buacombencon.domain.model.UserRole
import vn.edu.buacombencon.domain.model.parseServerTimestamp
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import javax.net.ssl.SSLException

internal class SupabaseRepository(
    baseUrl: String,
    private val publishableKey: String,
    private val onSessionChanged: ((StoredSession) -> Unit)? = null
) {
    data class VolunteerChoice(val id: String, val name: String)

    private val base = URL(baseUrl.trim().trimEnd('/'))
    private val zone = ZoneId.of("Asia/Ho_Chi_Minh")
    private var accessToken: String? = null
    private var refreshToken: String? = null
    private var expiresAt = 0L
    private var serverTime = Instant.EPOCH
    private lateinit var userId: String

    var userEmail: String = ""
        private set
    var profileName: String = ""
        private set
    var profilePhone: String = ""
        private set
    lateinit var role: UserRole
        private set

    init {
        require(base.protocol == "https" && base.userInfo == null && base.query == null && base.ref == null) {
            "Supabase phải sử dụng HTTPS."
        }
        require(publishableKey.isNotBlank()) { "Nhập publishable key hoặc anon key." }
    }

    @Synchronized
    fun signIn(email: String, password: String) {
        val session = JSONObject(request("/auth/v1/token?grant_type=password",
            payload("email" to email, "password" to password), authenticated = false))
        val user = session.getJSONObject("user")
        userId = user.getString("id")
        userEmail = user.optString("email", email).ifBlank { email }
        applySession(session, persist = true)
        retrySessionRead("account profile", ::loadProfile)
    }

    @Synchronized
    fun restoreSession(stored: StoredSession) {
        accessToken = stored.accessToken
        refreshToken = stored.refreshToken
        expiresAt = stored.expiresAt
        userId = stored.userId
        userEmail = stored.email
        retrySessionRead("account profile", ::loadProfile)
    }

    @Synchronized
    fun signOut(): Boolean {
        val token = accessToken
        var serverRevoked = false
        if (!token.isNullOrBlank()) {
            try {
                send("/auth/v1/logout?scope=local", null, bearer(persist = false), "POST")
                serverRevoked = true
            } catch (_: Exception) {
                serverRevoked = false
            }
        }
        accessToken = null
        refreshToken = null
        expiresAt = 0L
        return serverRevoked
    }

    @Synchronized
    fun updateMyProfile(fullName: String, phone: String) {
        val updated = rpc(
            "update_my_profile",
            "p_full_name" to fullName.trim(),
            "p_phone" to phone.trim()
        )
        profileName = updated.optString("full_name", fullName.trim())
        profilePhone = updated.optString("phone", phone.trim())
    }

    fun requestPasswordReset(email: String) {
        request("/auth/v1/recover", payload("email" to email), authenticated = false)
    }

    @Synchronized
    fun issueAccount(email: String, fullName: String, role: String, previousIssuanceId: String? = null): String {
        val body = payload("action" to "issue", "email" to email, "fullName" to fullName, "role" to role)
        if (previousIssuanceId != null) body.put("previousIssuanceId", previousIssuanceId)
        return JSONObject(request("/functions/v1/account-provisioning", body, authenticated = true))
            .getString("temporaryPassword")
    }

    @Synchronized
    fun managedAccounts(search: String, offset: Int): JSONObject =
        JSONObject(request("/functions/v1/account-provisioning",
            payload("action" to "list", "search" to search, "offset" to offset), authenticated = true))

    @Synchronized
    fun cancelAccountIssuance(issuanceId: String) {
        request("/functions/v1/account-provisioning",
            payload("action" to "cancel", "issuanceId" to issuanceId), authenticated = true)
    }

    fun activateAccount(email: String, temporaryPassword: String, password: String) {
        request("/functions/v1/account-provisioning",
            payload("action" to "activate", "email" to email, "temporaryPassword" to temporaryPassword,
                "password" to password), authenticated = false)
    }

    fun resetPassword(email: String, code: String, newPassword: String) {
        val verified = request("/auth/v1/verify",
            payload("type" to "recovery", "email" to email, "token" to code), authenticated = false)
        applySession(JSONObject(verified), persist = false)
        request("/auth/v1/user", payload("password" to newPassword), authenticated = true, method = "PUT")
        accessToken = null
        refreshToken = null
        expiresAt = 0L
    }

    @Synchronized
    fun snapshot(): ScreenData {
        val campaigns = rows("/rest/v1/campaigns?select=*&order=event_date.desc,id").map { row ->
            val date = LocalDate.parse(row.getString("event_date"))
            val day = ChronoUnit.DAYS.between(LocalDate.now(zone), date).toInt()
            val confirmed = row.getInt("confirmed_supply")
            DemoStore.Campaign(row.getString("id"), row.getString("title"), row.getString("meal"), day,
                confirmed, row.getString("pickup_time")).apply {
                fixedDate = date
                pledged = row.getInt("pledged_supply")
                prepared = row.getInt("prepared_supply")
                selfPrepared = row.optInt("self_prepared_supply", confirmed)
                location = row.getString("location")
                deadline = row.getString("deadline")
                rules = row.getString("rules")
                note = row.getString("note")
                archived = row.getBoolean("is_archived")
                closed = !row.isNull("closed_at")
                archivedReceived = row.getInt("archived_received")
                registrationOpen = !archived && row.getBoolean("is_registration_open") &&
                    serverTime.isBefore(parseServerTimestamp(row.getString("registration_closes_at")))
                allocated = !row.isNull("allocated_at")
                schedule = row.toSchedule()
                updatedAt = row.getString("updated_at")
                contactName = row.optionalText("contact_name")
                contactDetails = row.optionalText("contact_details")
            }
        }
        val summaries = if (role == UserRole.VOLUNTEER) campaigns.filterNot { it.archived }.associate { campaign ->
            campaign.id to rpc("campaign_summary", "p_campaign_id" to campaign.id)
        } else emptyMap()
        val registrations = if (role == UserRole.VOLUNTEER || role == UserRole.DONOR) emptyList() else {
            val tickets = rows("/rest/v1/tickets?select=registration_id,ticket_code,is_used,is_revoked&order=registration_id")
                .associateBy { it.getString("registration_id") }
            rows("/rest/v1/registrations?select=*&order=completed_info_at.asc.nullslast,queue_number.asc")
                .map { row -> registration(row, tickets[row.getString("id")]) }
        }
        val commitmentList = if (role == UserRole.DONOR || role == UserRole.COORDINATOR) {
            rows("/rest/v1/commitments?select=id,campaign_id,donor_name,donor_phone,quantity,confirmed_quantity,cadence,status,review_note,updated_at&order=created_at.desc,id")
                .map { row ->
                    Commitment(
                        id = row.getString("id"),
                        campaignId = row.getString("campaign_id"),
                        donorName = row.optString("donor_name"),
                        donorPhone = row.optString("donor_phone"),
                        quantity = row.getInt("quantity"),
                        confirmedQuantity = row.optInt("confirmed_quantity", 0),
                        cadence = row.optString("cadence", "Theo đợt"),
                        status = row.optString("status", "PENDING"),
                        reviewNote = row.optString("review_note"),
                        updatedAt = row.optString("updated_at")
                    )
                }
        } else emptyList()

        val accessibleIds = campaigns.mapTo(mutableSetOf()) { it.id }
        val missingHistory = registrations.any { it.campaignId !in accessibleIds } ||
            commitmentList.any { it.campaignId !in accessibleIds }
        val closedMetadata = if (missingHistory && role in setOf(UserRole.CAREGIVER, UserRole.DONOR)) {
            val result = rpc("my_closed_campaign_metadata").getJSONArray("campaigns")
            List(result.length()) { index ->
                val row = result.getJSONObject(index)
                DemoStore.Campaign(row.getString("id"), row.getString("title"), row.getString("meal"),
                    0, 0, row.getString("pickup_time")).apply {
                    fixedDate = LocalDate.parse(row.getString("event_date"))
                    location = row.getString("location")
                    archived = true
                    closed = true
                    registrationOpen = false
                }
            }
        } else emptyList()

        return ScreenData().apply {
            this.campaigns.addAll(campaigns)
            closedMetadata.associateByTo(closedCampaignMetadata) { it.id }
            this.registrations.addAll(registrations)
            this.commitments.addAll(commitmentList)
            this.profileName = this@SupabaseRepository.profileName
            this.profilePhone = this@SupabaseRepository.profilePhone
            for ((campaignId, summary) in summaries) {
                receivedCounts[campaignId] = summary.getInt("received")
                val times = summary.getJSONArray("recent_handovers")
                val format = DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy").withZone(zone)
                handoverTimes[campaignId] = List(times.length()) { index ->
                    format.format(Instant.parse(times.getString(index)))
                }
            }
            commitmentList.firstOrNull()?.let { latest ->
                donorPledged = latest.quantity
                donorCampaign = latest.campaignId
                donorCadence = latest.cadence
            }
        }
    }

    @Synchronized
    fun notificationPage(after: MealNotification? = null): List<MealNotification> {
        val cursor = after?.let {
            val timestamp = Uri.encode(it.createdAt)
            "&or=(created_at.lt.$timestamp,and(created_at.eq.$timestamp,id.lt.${Uri.encode(it.id)}))"
        }.orEmpty()
        val result = JSONArray(request("/rest/v1/notifications?select=*&order=created_at.desc,id.desc&limit=$NOTIFICATION_PAGE_SIZE$cursor",
            authenticated = true))
        return List(result.length()) { index ->
            val row = result.getJSONObject(index)
            val schedule = row.optJSONObject("schedule")
            MealNotification(row.getString("id"), row.getString("registration_id"), row.getString("campaign_title"),
                row.getString("event_type"), row.getString("created_at"), row.isNull("read_at"),
                schedule?.getString("location"), schedule?.toSchedule())
        }
    }

    @Synchronized
    fun myRegistration(id: String): DemoStore.Registration {
        val encodedId = Uri.encode(id)
        val row = rows("/rest/v1/registrations?select=*,tickets(ticket_code,is_used,is_revoked)&id=eq.$encodedId&user_id=eq.${Uri.encode(userId)}")
            .singleOrNull() ?: throw ApiError("Hồ sơ không còn trong tài khoản này.")
        val ticket = row.optJSONObject("tickets") ?: row.optJSONArray("tickets")?.optJSONObject(0)
        return registration(row, ticket)
    }

    fun volunteerChoices(): List<VolunteerChoice> {
        val volunteers = rpc("campaign_volunteer_choices").getJSONArray("volunteers")
        return List(volunteers.length()) { index ->
            val volunteer = volunteers.getJSONObject(index)
            VolunteerChoice(volunteer.getString("id"), volunteer.getString("name"))
        }
    }

    fun findDeskAppointments(campaignId: String, query: String): List<DemoStore.Registration> {
        val appointments = rpc("find_desk_appointments", "p_campaign_id" to campaignId, "p_query" to query)
            .getJSONArray("appointments")
        return List(appointments.length()) { index ->
            val result = appointments.getJSONObject(index)
            registration(result.getJSONObject("registration"), result.optJSONObject("ticket"))
        }
    }

    private fun registration(row: JSONObject, ticket: JSONObject?) =
        DemoStore.Registration(row.getString("id"), row.getString("campaign_id"),
            row.getString("recipient_name"), row.optionalText("phone"), row.optString("user_id") == userId,
            row.getBoolean("is_assisted"), row.getString("status")).apply {
            note = row.getString("note")
            reviewed = !row.isNull("is_approved")
            complete = !row.isNull("completed_info_at")
            appointmentCode = row.optionalText("appointment_code")
            appointmentNote = row.optionalText("appointment_note")
            code = ticket?.takeUnless { it.getBoolean("is_used") || it.getBoolean("is_revoked") }
                ?.getString("ticket_code").orEmpty()
        }

    private fun JSONObject.optionalText(key: String): String = if (isNull(key)) "" else getString(key)

    private fun JSONObject.toSchedule() = CampaignSchedule(
        ScheduleMilestone.entries.associateWith { parseServerTimestamp(getString(it.column)) }
    )

    @Synchronized
    fun rpc(name: String, vararg pairs: Pair<String, Any?>): JSONObject {
        val result = request("/rest/v1/rpc/$name", payload(*pairs), authenticated = true)
        return if (result.isBlank() || result == "null") JSONObject() else JSONObject(result)
    }

    fun publishedCampaignReports(): JSONArray =
        readReport("list_published_campaign_reports").getJSONArray("reports")

    fun campaignReport(campaignId: String): JSONObject =
        readReport("get_campaign_report", "p_campaign_id" to campaignId)

    fun previewCampaignReport(campaignId: String): JSONObject =
        readReport("preview_campaign_report", "p_campaign_id" to campaignId)

    @Synchronized
    private fun readReport(name: String, vararg pairs: Pair<String, Any?>): JSONObject {
        val token = bearer()
        val path = "/rest/v1/rpc/$name"
        val body = payload(*pairs)
        val response = try {
            send(path, body, token, "POST")
        } catch (_: SocketTimeoutException) {
            // These RPCs only read data. Publish and revise still go through rpc() once.
            Log.w("SupabaseReports", "Timed out reading $name, retrying once")
            send(path, body, token, "POST")
        }
        return JSONObject(response)
    }

    private fun loadProfile() {
        val profile = JSONArray(request("/rest/v1/profiles?select=role,full_name,phone&id=eq.${Uri.encode(userId)}", authenticated = true))
            .optJSONObject(0) ?: throw ApiError("Tài khoản chưa được cấp vai trò.")
        profileName = profile.getString("full_name")
        profilePhone = profile.getString("phone")
        role = when (profile.getString("role")) {
            "caregiver" -> UserRole.CAREGIVER
            "coordinator" -> UserRole.COORDINATOR
            "volunteer" -> UserRole.VOLUNTEER
            "donor" -> UserRole.DONOR
            else -> throw ApiError("Vai trò tài khoản không hợp lệ.")
        }
    }

    private fun rows(path: String): List<JSONObject> {
        val pageSize = 500
        val result = mutableListOf<JSONObject>()
        val join = if ('?' in path) '&' else '?'
        do {
            val page = JSONArray(request("$path${join}limit=$pageSize&offset=${result.size}", authenticated = true))
            for (index in 0 until page.length()) result.add(page.getJSONObject(index))
        } while (page.length() == pageSize)
        return result
    }

    private fun applySession(session: JSONObject, persist: Boolean = true) {
        val nextAccess = session.getString("access_token")
        val nextRefresh = session.getString("refresh_token")
        val nextExpires = System.currentTimeMillis() + session.getLong("expires_in") * 1000
        accessToken = nextAccess
        refreshToken = nextRefresh
        expiresAt = nextExpires
        val emailFromSession = session.optJSONObject("user")?.optString("email").orEmpty()
        if (emailFromSession.isNotBlank()) userEmail = emailFromSession

        if (persist && ::userId.isInitialized) {
            onSessionChanged?.invoke(
                StoredSession(
                    baseUrl = base.toExternalForm(),
                    publishableKey = publishableKey,
                    accessToken = nextAccess,
                    refreshToken = nextRefresh,
                    expiresAt = nextExpires,
                    userId = userId,
                    email = userEmail
                )
            )
        }
    }

    private fun bearer(persist: Boolean = true): String {
        if (expiresAt - System.currentTimeMillis() < 30_000) {
            val token = refreshToken ?: throw ApiError("Phiên đăng nhập đã hết hạn.")
            applySession(
                JSONObject(request("/auth/v1/token?grant_type=refresh_token",
                    payload("refresh_token" to token), authenticated = false)),
                persist = persist
            )
        }
        return accessToken ?: throw ApiError("Phiên đăng nhập đã hết hạn.")
    }

    private fun request(
        path: String, body: JSONObject? = null, authenticated: Boolean,
        method: String = if (body == null) "GET" else "POST"
    ): String = send(path, body, if (authenticated) bearer() else null, method)

    private fun send(path: String, body: JSONObject?, token: String?, method: String): String {
        val connection = URL(base.toExternalForm() + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 6_000
            connection.readTimeout = 10_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("apikey", publishableKey)
            if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val date = connection.getHeaderFieldDate("Date", 0L)
            if (date > 0L) serverTime = Instant.ofEpochMilli(date)
            if (status in 200..299) return connection.inputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val message = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val error = runCatching { JSONObject(message) }.getOrNull()
            throw ApiError(error?.optString("message")?.takeIf { it.isNotBlank() }
                ?: error?.optString("msg")?.takeIf { it.isNotBlank() }
                ?: "Supabase trả về HTTP $status.", status)
        } finally {
            connection.disconnect()
        }
    }

    private fun payload(vararg pairs: Pair<String, Any?>) =
        JSONObject().apply { for ((name, value) in pairs) put(name, value ?: JSONObject.NULL) }

    companion object {
        const val NOTIFICATION_PAGE_SIZE = 20
    }
}

internal class ApiError(message: String, val status: Int? = null) : IllegalStateException(message)

// Only used for session restoration and initial reads. Password submission is explicit.
internal fun <T> retrySessionRead(operation: String, read: () -> T): T {
    // Give Android time to re-establish its network after a cold start.
    for (delay in longArrayOf(1_000L, 8_000L)) {
        try {
            return read()
        } catch (error: Exception) {
            val status = (error as? ApiError)?.status
            val temporary = error is IOException && error !is SSLException ||
                status == 408 || status != null && status in 500..599
            if (!temporary) throw error
            Log.w("SupabaseSession", "Retrying $operation after a temporary connection failure")
            Thread.sleep(delay)
        }
    }
    return read()
}
