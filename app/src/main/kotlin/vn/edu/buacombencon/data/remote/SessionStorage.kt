package vn.edu.buacombencon.data.remote

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class StoredSession(
    val baseUrl: String,
    val publishableKey: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
    val userId: String,
    val email: String,
)

/**
 * Encrypts and persists Supabase session tokens using AES-GCM backed by Android Keystore.
 * Requires no third-party dependencies (Android API 26+).
 */
internal class SessionStorage(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun save(session: StoredSession) {
        val payload = JSONObject()
            .put("baseUrl", session.baseUrl)
            .put("publishableKey", session.publishableKey)
            .put("accessToken", session.accessToken)
            .put("refreshToken", session.refreshToken)
            .put("expiresAt", session.expiresAt)
            .put("userId", session.userId)
            .put("email", session.email)
            .toString()
            .toByteArray(Charsets.UTF_8)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(payload)
        val iv = cipher.iv

        prefs.edit()
            .putString(KEY_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
            .putString(KEY_DATA, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    @Synchronized
    fun load(): StoredSession? {
        val ivEncoded = prefs.getString(KEY_IV, null) ?: return null
        val dataEncoded = prefs.getString(KEY_DATA, null) ?: return null

        return try {
            val key = getExistingKey() ?: run {
                clear()
                return null
            }
            val iv = Base64.decode(ivEncoded, Base64.NO_WRAP)
            val encrypted = Base64.decode(dataEncoded, Base64.NO_WRAP)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            val json = JSONObject(String(cipher.doFinal(encrypted), Charsets.UTF_8))

            val baseUrl = json.optString("baseUrl").trim()
            val publishableKey = json.optString("publishableKey").trim()
            val accessToken = json.optString("accessToken").trim()
            val refreshToken = json.optString("refreshToken").trim()
            val userId = json.optString("userId").trim()
            val email = json.optString("email").trim()
            val expiresAt = json.optLong("expiresAt", 0L)

            if (baseUrl.isEmpty() || publishableKey.isEmpty() || refreshToken.isEmpty() || userId.isEmpty()) {
                clear()
                null
            } else {
                StoredSession(
                    baseUrl = baseUrl,
                    publishableKey = publishableKey,
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    expiresAt = expiresAt,
                    userId = userId,
                    email = email,
                )
            }
        } catch (_: Exception) {
            // Keystore invalidated or ciphertext corrupted: wipe safely and require sign-in.
            clear()
            null
        }
    }

    @Synchronized
    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun getExistingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val entry = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        return entry?.secretKey
    }

    private fun getOrCreateKey(): SecretKey {
        getExistingKey()?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "buacombencon_session_aes_gcm_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_LENGTH_BITS = 128
        const val PREFS_NAME = "buacombencon_secure_session"
        const val KEY_IV = "session_iv"
        const val KEY_DATA = "session_data"
    }
}