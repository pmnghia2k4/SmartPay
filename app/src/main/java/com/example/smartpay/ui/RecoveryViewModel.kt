package com.example.smartpay.ui

import android.os.SystemClock
import android.util.Patterns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpay.cloud.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

internal enum class RecoveryStep { EMAIL, SENT, VERIFY, PASSWORD, COMPLETE }
internal data class RecoveryState(
    val step: RecoveryStep = RecoveryStep.EMAIL,
    val email: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    val resendAfter: Long = 0
)

internal class RecoveryViewModel(
    private val vault: SessionVault,
    private val scheme: String,
    private val api: RecoveryApi = SupabaseApi
) : ViewModel() {
    private val form = MutableStateFlow(RecoveryState())
    val state = form.asStateFlow()
    private val temporary = AtomicReference<AccountSession?>()

    fun editEmail(email: String) {
        if (form.value.busy || form.value.step !in listOf(RecoveryStep.EMAIL, RecoveryStep.SENT)) return
        form.value = form.value.copy(step = RecoveryStep.EMAIL, email = email, error = null)
    }

    fun send() {
        val current = form.value
        if (current.busy || current.step !in listOf(RecoveryStep.EMAIL, RecoveryStep.SENT)) return
        val address = current.email.trim()
        if (!Patterns.EMAIL_ADDRESS.matcher(address).matches()) {
            form.value = current.copy(error = "Vui lòng nhập email hợp lệ.")
            return
        }
        if (current.resendAfter > SystemClock.elapsedRealtime()) return
        runRequest {
            val request = RecoveryRequest.create(address)
            try {
                api.requestRecovery(address, recoveryRedirect(scheme), request.challenge())
            } catch (failure: ApiFailure) {
                // A registered and an unknown email should see the same confirmation.
                if (failure.code != "user_not_found") throw failure
            }
            vault.saveRecovery(request)
            RecoveryState(RecoveryStep.SENT, address, resendAfter = SystemClock.elapsedRealtime() + 60_000L)
        }
    }

    fun verify(link: String?) {
        val current = form.value
        if (current.busy || current.step == RecoveryStep.PASSWORD || current.step == RecoveryStep.COMPLETE) return
        val code = recoveryCode(link, scheme)
        if (code == null) {
            form.value = current.copy(step = RecoveryStep.EMAIL, error = INVALID_LINK)
            return
        }
        form.value = current.copy(step = RecoveryStep.VERIFY)
        runRequest {
            val pending = vault.loadRecovery() ?: return@runRequest RecoveryState(error =
                "Hãy yêu cầu liên kết mới và mở email trên chính điện thoại này.")
            val session = api.exchangeRecovery(code, pending.verifier)
            try {
                vault.clearRecovery()
                if (!session.email.equals(pending.email, ignoreCase = true)) return@runRequest RecoveryState(error = INVALID_LINK)
                if (!api.isActive(session)) return@runRequest RecoveryState(error = ACCOUNT_LOCKED)
                // This grant is never written to the login vault or passed to AccountController.
                temporary.set(session)
                RecoveryState(RecoveryStep.PASSWORD, pending.email)
            } finally {
                if (temporary.get() !== session) revoke(session)
            }
        }
    }

    fun save(password: String, confirm: String) {
        val current = form.value
        if (current.step != RecoveryStep.PASSWORD || current.busy) return
        val invalid = when {
            password.isBlank() || password.length < 8 -> "Mật khẩu mới cần ít nhất 8 ký tự."
            password != confirm -> "Hai mật khẩu mới chưa trùng khớp."
            else -> null
        }
        if (invalid != null) {
            form.value = current.copy(error = invalid)
            return
        }
        runRequest {
            val session = temporary.get() ?: return@runRequest RecoveryState(error = INVALID_LINK)
            if (session.expires <= System.currentTimeMillis()) {
                discard()
                return@runRequest RecoveryState(error = INVALID_LINK)
            }
            if (!api.isActive(session)) {
                discard()
                return@runRequest RecoveryState(error = ACCOUNT_LOCKED)
            }
            api.resetPassword(session, password)
            discard()
            RecoveryState(RecoveryStep.COMPLETE, current.email)
        }
    }

    private fun runRequest(action: () -> RecoveryState) {
        val before = form.value
        form.value = before.copy(busy = true, error = null)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                form.value = action()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val failure = e as? ApiFailure
                val expired = failure?.status == 401 || failure?.code in listOf("otp_expired", "flow_state_not_found",
                    "flow_state_expired", "bad_code_verifier", "session_expired", "session_not_found")
                val message = when {
                    failure?.status == 429 -> "Đã đạt giới hạn gửi hoặc xác minh. Vui lòng thử lại sau."
                    failure?.code == "weak_password" -> "Mật khẩu chưa đủ mạnh. Hãy thử mật khẩu khác."
                    failure?.code == "same_password" -> "Hãy chọn mật khẩu khác với mật khẩu cũ."
                    failure?.code == "user_banned" -> ACCOUNT_LOCKED
                    failure?.code == "email_address_invalid" -> "Không thể gửi đến địa chỉ này. Kiểm tra lại email."
                    expired || before.step == RecoveryStep.VERIFY && failure?.status in listOf(400, 403, 422) -> INVALID_LINK
                    failure != null -> "SmartPay chưa xử lý được yêu cầu. Vui lòng thử lại sau."
                    e is IOException -> "Chưa kết nối được với SmartPay. Hãy kiểm tra mạng rồi thử lại."
                    else -> "Không thể đặt lại mật khẩu. Vui lòng thử lại."
                }
                if (before.step == RecoveryStep.VERIFY || expired || failure?.code == "user_banned") {
                    discard()
                    form.value = before.copy(step = RecoveryStep.EMAIL, error = message)
                } else form.value = before.copy(error = message)
            } finally {
                if (!isActive) discard()
            }
        }
    }

    private fun revoke(session: AccountSession) {
        CoroutineScope(Dispatchers.IO).launch { runCatching { api.logout(session.access) } }
    }
    private fun discard() { temporary.getAndSet(null)?.let(::revoke) }
    override fun onCleared() { discard() }

    private companion object {
        const val INVALID_LINK = "Liên kết không hợp lệ, đã dùng hoặc hết hạn. Hãy yêu cầu liên kết mới."
    }
}
