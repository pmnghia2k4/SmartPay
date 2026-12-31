package com.example.smartpay.cloud

import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

internal interface RecoveryApi {
    fun requestRecovery(email: String, redirect: String, challenge: String)
    fun exchangeRecovery(code: String, verifier: String): AccountSession
    fun isActive(session: AccountSession): Boolean
    fun resetPassword(session: AccountSession, password: String)
    fun logout(access: String)
}

internal class RecoveryRequest(val email: String, val verifier: String, val created: Long) {
    fun validAt(now: Long) = now - created in 0L until 3_600_000L

    fun challenge(): String = encode(MessageDigest.getInstance("SHA-256")
        .digest(verifier.toByteArray(Charsets.US_ASCII)))

    companion object {
        private fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        fun create(email: String) = RecoveryRequest(email.trim(), encode(ByteArray(32).also {
            SecureRandom().nextBytes(it)
        }), System.currentTimeMillis())
    }
}

internal fun recoveryRedirect(scheme: String) = "$scheme://auth/reset-password"

// Never use a session token passed by another app. Only accept an authorization code
// and always exchange it against the verifier that this installation generated.
internal fun recoveryCode(link: String?, scheme: String): String? {
    if (link == null || link.length > 4096) return null
    val uri = runCatching { URI(link) }.getOrNull() ?: return null
    if (uri.scheme != scheme || uri.rawAuthority != "auth" || uri.rawPath != "/reset-password" ||
        !uri.rawFragment.isNullOrEmpty()) return null
    val code = uri.rawQuery?.split('&')?.singleOrNull { it.startsWith("code=") }
        ?.substringAfter('=') ?: return null
    return code.takeIf { it.matches(Regex("[A-Za-z0-9._~-]{1,512}")) }
}
