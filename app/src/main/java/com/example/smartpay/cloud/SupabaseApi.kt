package com.example.smartpay.cloud

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

internal class ApiFailure(val status: Int, val code: String) : IOException("Supabase HTTP $status")

internal const val REGISTRATION_TERMS_VERSION = "1.0"

internal data class AccountSession(val id: String, val email: String, val access: String, val refresh: String, val expires: Long,
    val profile: UserProfile = UserProfile()) {
    fun serialize(): String = JSONObject().put("id", id).put("email", email).put("access", access)
        .put("refresh", refresh).put("expires", expires).put("profile", profile.metadata())
        .put("joined", profile.joined?.toString()).toString()

    companion object {
        fun stored(json: JSONObject) = AccountSession(json.getString("id"), json.getString("email"),
            json.getString("access"), json.getString("refresh"), json.getLong("expires"),
            UserProfile.from(json.optJSONObject("profile"), json.optString("joined")))

        fun response(json: JSONObject): AccountSession {
            val user = json.getJSONObject("user")
            return AccountSession(UUID.fromString(user.getString("id")).toString(), user.getString("email"),
                json.getString("access_token"), json.getString("refresh_token"),
                System.currentTimeMillis() + json.getLong("expires_in") * 1000L, UserProfile.fromUser(user))
        }
    }
}

internal object SupabaseApi : RecoveryApi {
    const val URL_ROOT = "https://fnshorxmnctyudoddimr.supabase.co"
    const val PUBLIC_KEY = "sb_publishable_XOSiHJ4Nws42kGg91MwOLQ_a_KQIhXc"

    private fun request(path: String, body: String? = null, access: String? = null, prefer: String? = null,
        method: String = if (body == null) "GET" else "POST", statusCheck: Boolean = false): String {
        val conn = URL(URL_ROOT + path).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = if (statusCheck) 3_000 else 12_000
            conn.readTimeout = if (statusCheck) 4_000 else 20_000
            conn.useCaches = false
            conn.instanceFollowRedirects = false
            conn.requestMethod = method
            conn.setRequestProperty("apikey", PUBLIC_KEY)
            access?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
            prefer?.let { conn.setRequestProperty("Prefer", it) }
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            if (conn.responseCode !in 200..299) {
                val raw = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val err = runCatching { JSONObject(raw) }.getOrNull()
                throw ApiFailure(conn.responseCode, err?.optString("error_code").orEmpty().ifEmpty { err?.optString("code").orEmpty() })
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally { conn.disconnect() }
    }

    fun authenticate(email: String, password: String, register: Boolean, acceptedTermsVersion: String? = null): AccountSession? {
        val path = if (register) "signup" else "token?grant_type=password"
        val credentials = JSONObject().put("email", email).put("password", password)
        if (register) {
            require(acceptedTermsVersion == REGISTRATION_TERMS_VERSION)
            credentials.put("data", JSONObject().put("terms_version", acceptedTermsVersion))
        }
        val result = JSONObject(request("/auth/v1/$path", credentials.toString()))
        return if (register && !result.has("access_token")) null else AccountSession.response(result)
    }

    fun renew(token: String): AccountSession = AccountSession.response(JSONObject(request(
        "/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", token).toString())))

    override fun logout(access: String) { request("/auth/v1/logout?scope=local", "{}", access) }

    override fun requestRecovery(email: String, redirect: String, challenge: String) {
        val payload = JSONObject().put("email", email).put("code_challenge", challenge)
            .put("code_challenge_method", "s256")
        request("/auth/v1/recover?redirect_to=" + URLEncoder.encode(redirect, "UTF-8"), payload.toString())
    }

    override fun exchangeRecovery(code: String, verifier: String): AccountSession {
        val payload = JSONObject().put("auth_code", code).put("code_verifier", verifier)
        return AccountSession.response(JSONObject(request("/auth/v1/token?grant_type=pkce", payload.toString())))
    }

    override fun resetPassword(session: AccountSession, password: String) {
        user(session, JSONObject().put("password", password))
    }

    private fun user(session: AccountSession, fields: JSONObject? = null): UserProfile {
        val result = JSONObject(request("/auth/v1/user", fields?.toString(), session.access,
            method = if (fields == null) "GET" else "PUT"))
        require(result.getString("id") == session.id)
        return UserProfile.fromUser(result)
    }

    fun fetchProfile(session: AccountSession) = user(session)

    fun saveProfile(session: AccountSession, name: String, color: AvatarColor): UserProfile {
        require(UserProfile.validName(name))
        return user(session, JSONObject().put("data", UserProfile(name.trim(), color).metadata()))
    }

    fun changePassword(session: AccountSession, current: String, replacement: String) =
        user(session, JSONObject().put("current_password", current).put("password", replacement))

    override fun isActive(session: AccountSession): Boolean {
        val rows = JSONArray(request("/rest/v1/profiles?user_id=eq.${session.id}&select=is_active",
            access = session.access, statusCheck = true))
        if (rows.length() != 1) throw IOException("Chưa tải được hồ sơ tài khoản.")
        return rows.getJSONObject(0).getBoolean("is_active")
    }

    fun push(table: String, rows: JSONArray, session: AccountSession) {
        val resolution = if (table == com.example.smartpay.data.WalletSyncStore.BALANCES) "ignore-duplicates" else "merge-duplicates"
        val path = "/rest/v1/$table?on_conflict=user_id,record_key"
        val prefer = "resolution=$resolution,return=minimal"
        try {
            request(path, rows.toString(), session.access, prefer)
        } catch (failure: ApiFailure) {
            // A server still on 1.5.1 can store the category and net amount until its migration is applied.
            if (table != com.example.smartpay.data.WalletSyncStore.TRANSACTIONS || failure.code != "PGRST204") throw failure
            val legacy = JSONArray(rows.toString())
            for (i in 0 until legacy.length()) {
                legacy.getJSONObject(i).remove("notified_at")
                legacy.getJSONObject(i).remove("refund_for")
            }
            request(path, legacy.toString(), session.access, prefer)
        }
    }

    fun page(table: String, after: String?, session: AccountSession): JSONArray {
        val cursor = after?.let { "&record_key=gt." + URLEncoder.encode(it, "UTF-8") }.orEmpty()
        return JSONArray(request("/rest/v1/$table?user_id=eq.${session.id}&order=record_key.asc&limit=100$cursor",
            access = session.access))
    }
}
