package com.example.smartpay.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpay.SmartPayApplication
import com.example.smartpay.cloud.AccountClosed
import com.example.smartpay.cloud.ApiFailure
import com.example.smartpay.cloud.AvatarColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

internal data class ProfileEditState(val busy: Boolean = false, val error: String? = null, val success: String? = null)

internal class ProfileViewModel(app: Application) : AndroidViewModel(app) {
    private val accounts = (app as SmartPayApplication).accounts
    private val wallet = checkNotNull(accounts.wallet.value)
    val edit = MutableStateFlow(ProfileEditState())

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            try { accounts.loadProfile(wallet) }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { /* Keep the cached profile if the refresh cannot finish. */ }
        }
    }

    fun reset() { if (!edit.value.busy) edit.value = ProfileEditState() }

    fun save(name: String, color: AvatarColor) = submit("Đã cập nhật hồ sơ.") {
        accounts.saveProfile(wallet, name, color)
    }

    fun password(current: String, next: String) = submit("Đã đổi mật khẩu.") {
        accounts.changePassword(wallet, current, next)
    }

    private fun submit(message: String, action: () -> Unit) {
        if (edit.value.busy) return
        edit.value = ProfileEditState(busy = true)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                edit.value = ProfileEditState(success = message)
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: AccountClosed) { edit.value = ProfileEditState() }
            catch (error: Exception) {
                val reason = when {
                    error is ApiFailure -> when (error.code) {
                        "invalid_credentials", "current_password_mismatch" -> "Mật khẩu hiện tại chưa đúng."
                        "weak_password" -> "Mật khẩu mới chưa đủ mạnh theo yêu cầu của tài khoản."
                        "same_password" -> "Hãy chọn mật khẩu khác với mật khẩu hiện tại."
                        "user_banned" -> "Tài khoản đã bị tạm khóa."
                        else -> if (error.status == 429) "Bạn thao tác quá nhanh. Hãy thử lại sau."
                            else "Chưa cập nhật được tài khoản. Hãy thử lại."
                    }
                    error is IOException -> "Chưa kết nối được với Supabase. Kiểm tra mạng rồi thử lại."
                    else -> "Chưa hoàn tất cập nhật. Hãy mở lại hồ sơ và kiểm tra."
                }
                edit.value = ProfileEditState(error = reason)
            }
        }
    }
}
