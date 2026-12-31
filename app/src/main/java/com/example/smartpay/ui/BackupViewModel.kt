package com.example.smartpay.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpay.SmartPayApplication
import com.example.smartpay.data.BackupException
import com.example.smartpay.data.BackupPreview
import com.example.smartpay.data.WalletBackup
import com.example.smartpay.data.WalletBackupCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ExecutionException

data class BackupUiState(
    val busy: Boolean = false,
    val preview: BackupPreview? = null,
    val lastExportAt: Long = 0,
    val message: String? = null,
    val failed: Boolean = false
)

class BackupViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as SmartPayApplication).repository
    private val preferences = application.getSharedPreferences("data_backup", Context.MODE_PRIVATE)
    private val resolver = application.contentResolver
    private val _state = MutableStateFlow(BackupUiState(lastExportAt = preferences.getLong("last_export", 0)))
    val state = _state.asStateFlow()
    private var pendingBackup: WalletBackup? = null

    fun cancelPreview() {
        if (_state.value.busy) return
        pendingBackup = null
        _state.value = _state.value.copy(preview = null, message = null, failed = false)
    }

    fun export(uri: Uri) = perform("Không tạo được bản sao lưu hoàn chỉnh. Hãy xóa tệp vừa tạo và thử lại ở nơi còn dung lượng.") {
        pendingBackup = null
        withContext(Dispatchers.IO) {
            val bytes = WalletBackupCodec.encode(repository.createBackupBlocking())
            requireNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(bytes); it.flush() }
        }
        val now = System.currentTimeMillis()
        preferences.edit { putLong("last_export", now) }
        _state.value = _state.value.copy(lastExportAt = now, preview = null, message = "Đã tạo bản sao lưu tại nơi bạn chọn.")
    }

    fun preview(uri: Uri) = perform("Không đọc được tệp. Hãy chọn bản sao lưu SmartPay có thể truy cập trên thiết bị này.") {
        pendingBackup = null
        _state.value = _state.value.copy(preview = null)
        val backup = withContext(Dispatchers.IO) { requireNotNull(resolver.openInputStream(uri)).use(WalletBackupCodec::read) }
        pendingBackup = backup
        _state.value = _state.value.copy(preview = backup.preview)
    }

    fun restore() {
        val backup = pendingBackup ?: return
        perform("Chưa khôi phục được dữ liệu. Kiểm tra dung lượng rồi thử lại; dữ liệu trước khi nhập được giữ nguyên.") {
            withContext(Dispatchers.IO) { repository.restoreBackupBlocking(backup) }
            pendingBackup = null
            _state.value = _state.value.copy(preview = null,
                message = "Đã khôi phục ${backup.preview.transactions} giao dịch. Vào Ghi tự động từ ngân hàng để chọn nguồn và bật lại nếu cần.")
        }
    }

    private fun perform(fallback: String, action: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true, message = null, failed = false)
        viewModelScope.launch {
            try { action() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                val cause = if (failure is ExecutionException) failure.cause else failure
                _state.value = _state.value.copy(message = (cause as? BackupException)?.message ?: fallback, failed = true)
            } finally { _state.value = _state.value.copy(busy = false) }
        }
    }
}
