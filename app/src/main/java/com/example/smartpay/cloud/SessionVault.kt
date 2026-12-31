package com.example.smartpay.cloud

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

/** Session and pending PKCE verifier are encrypted separately with an Android Keystore key. */
internal class SessionVault(context: Context, storageName: String = "smartpay_accounts") {
    private val prefs = context.getSharedPreferences(storageName, Context.MODE_PRIVATE)
    private val alias = "smartpay_session_v1"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    private fun decrypt(field: String): JSONObject? {
        val encoded = prefs.getString(field, null) ?: return null
        val (iv, cipherText) = encoded.split('.')
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        return JSONObject(String(cipher.doFinal(Base64.decode(cipherText, Base64.NO_WRAP)), Charsets.UTF_8))
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + "." +
            Base64.encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    fun load(): AccountSession? = decrypt("session")?.let { AccountSession.stored(it) }

    fun save(session: AccountSession, claimLegacy: Boolean = false) {
        val editor = prefs.edit().putString("session", encrypt(session.serialize()))
            .putBoolean("known:${session.id}", true).remove("locked").remove("recovery")
        if (claimLegacy) editor.putString("legacy_owner", session.id)
        check(editor.commit())
    }

    fun saveRecovery(pending: RecoveryRequest) {
        val json = JSONObject().put("email", pending.email).put("verifier", pending.verifier)
            .put("created", pending.created)
        check(prefs.edit().putString("recovery", encrypt(json.toString())).commit())
    }

    fun loadRecovery(): RecoveryRequest? {
        val json = decrypt("recovery") ?: return null
        val request = RecoveryRequest(json.getString("email"), json.getString("verifier"), json.getLong("created"))
        if (request.validAt(System.currentTimeMillis())) return request
        clearRecovery()
        return null
    }

    fun clearRecovery() { prefs.edit().remove("recovery").apply() }

    fun hasChosen(id: String) = prefs.getBoolean("known:$id", false)
    fun legacyOwner(): String? = prefs.getString("legacy_owner", null)
    fun wasLocked() = prefs.getBoolean("locked", false)
    fun clear(locked: Boolean) {
        check(prefs.edit().remove("session").putBoolean("locked", locked).commit())
    }
}
