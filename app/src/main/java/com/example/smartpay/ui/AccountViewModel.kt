package com.example.smartpay.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpay.SmartPayApplication
import com.example.smartpay.cloud.AccountSession
import com.example.smartpay.cloud.ACCOUNT_LOCKED
import com.example.smartpay.cloud.ApiFailure
import com.example.smartpay.cloud.SupabaseApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

internal data class AccountFormState(val working: Boolean = false, val error: String? = null,
    val confirmEmail: Boolean = false, val legacyEmail: String? = null)

internal class AccountViewModel(app: Application) : AndroidViewModel(app) {
    private val accounts = (app as SmartPayApplication).accounts
    val state = MutableStateFlow(AccountFormState(error = accounts.notice.value))
    private var pending: AccountSession? = null

    fun clear() { if (!state.value.working && pending == null) state.value = AccountFormState() }

    fun submit(email: String, password: String, register: Boolean, acceptedTermsVersion: String?) = run {
        val account = SupabaseApi.authenticate(email.trim(), password, register, acceptedTermsVersion)
        when {
            account == null -> state.value = AccountFormState(confirmEmail = true)
            !canEnter(account) -> Unit
            accounts.needsLegacyChoice(account.id) -> {
                pending = account
                state.value = AccountFormState(legacyEmail = account.email)
            }
            else -> accounts.enter(account, false)
        }
    }

    fun chooseLegacy(claim: Boolean) = run {
        val account = checkNotNull(pending)
        if (canEnter(account)) accounts.enter(account, claim)
        pending = null
    }

    private fun canEnter(account: AccountSession): Boolean {
        if (SupabaseApi.isActive(account)) return true
        state.value = AccountFormState(working = true, error = ACCOUNT_LOCKED)
        runCatching { SupabaseApi.logout(account.access) }
        return false
    }

    private fun run(action: () -> Unit) {
        if (state.value.working) return
        state.value = state.value.copy(working = true, error = null)
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { action() } }
            catch (cancel: CancellationException) { throw cancel }
            catch (e: Exception) {
                val message = when {
                    e is ApiFailure -> when {
                        e.code == "email_not_confirmed" -> "Hãy xác nhận email rồi đăng nhập lại."
                        e.code == "invalid_credentials" -> "Email hoặc mật khẩu chưa đúng."
                        e.code == "user_banned" -> ACCOUNT_LOCKED
                        e.code == "weak_password" -> "Mật khẩu chưa đáp ứng yêu cầu. Hãy chọn mật khẩu mạnh hơn."
                        e.code == "user_already_exists" -> "Email này đã được đăng ký. Hãy chuyển sang đăng nhập."
                        e.code == "email_address_invalid" -> "Địa chỉ email chưa hợp lệ."
                        e.status == 429 -> "Bạn thao tác quá nhanh. Vui lòng thử lại sau."
                        e.status == 404 || e.code == "42501" -> "Chưa truy cập được bảng hồ sơ SmartPay trên Supabase."
                        else -> "Supabase chưa xử lý được yêu cầu. Vui lòng thử lại."
                    }
                    e is IOException -> "Chưa kết nối được SmartPay. Kiểm tra mạng rồi thử lại."
                    else -> "Chưa mở được ví trên điện thoại. Vui lòng thử lại."
                }
                state.value = state.value.copy(error = message)
            } finally { state.value = state.value.copy(working = false) }
        }
    }
}
