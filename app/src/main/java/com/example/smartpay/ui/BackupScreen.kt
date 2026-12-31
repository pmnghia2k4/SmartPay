package com.example.smartpay.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.smartpay.ui.theme.*

@Composable
fun BackupScreen(state: BackupUiState, onExport: () -> Unit, onImport: () -> Unit,
    onRestore: () -> Unit, onCancelPreview: () -> Unit, onBack: () -> Unit) {
    BackHandler { if (!state.busy) onBack() }
    var confirmed by rememberSaveable(state.preview) { mutableStateOf(false) }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)) {
            TextButton(onClick = onBack, enabled = !state.busy) { Text("‹ Cá nhân") }
            Text("Sao lưu dữ liệu", style = MaterialTheme.typography.headlineMedium)
            Text("Giữ một bản dữ liệu để khôi phục khi đổi máy hoặc cài lại SmartPay.", color = SmartPayMuted)
            Surface(color = SmartPaySurface, shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Tạo bản sao lưu", style = MaterialTheme.typography.titleLarge)
                    Text("Bao gồm toàn bộ giao dịch, ngân sách các tháng và nhật ký ghi nhận, kể cả mục đang chờ xử lý.")
                    Text("Tệp chứa dữ liệu thu chi và chưa được mã hóa. Hãy chọn nơi lưu riêng tư; không chia sẻ công khai.",
                        style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
                    if (state.lastExportAt > 0) Text("Lần tạo gần nhất: ${importTime(state.lastExportAt)}", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = onExport, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Chọn nơi lưu bản sao") }
                }
            }
            Surface(color = SmartPaySurface, shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Khôi phục từ tệp", style = MaterialTheme.typography.titleLarge)
                    Text("Chỉ nhập vào ví chưa có giao dịch, ngân sách hoặc nhật ký thông báo. Tắt ghi tự động trước khi khôi phục.")
                    Text("Bạn sẽ xem trước rồi xác nhận. Sau khi nhập, chọn lại app ngân hàng và bật ghi tự động trên máy này.",
                        style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
                    OutlinedButton(onClick = onImport, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Chọn tệp sao lưu") }
                }
            }
            state.preview?.let { preview ->
                Surface(color = SmartPayPurpleSoft, shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Xem trước bản sao lưu", style = MaterialTheme.typography.titleLarge)
                        Text("Được tạo: ${importTime(preview.createdAt)}")
                        Text("${preview.transactions} giao dịch · ${preview.budgets} hạn mức ngân sách")
                        Text("${preview.journal} mục trong nhật ký · ${preview.pending} mục chờ lưu")
                        Row {
                            Checkbox(checked = confirmed, onCheckedChange = { confirmed = it }, enabled = !state.busy)
                            Text("Đây là bản sao lưu tôi muốn khôi phục vào ví trống.", Modifier.padding(top = 10.dp))
                        }
                        Button(onClick = onRestore, enabled = confirmed && !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Khôi phục bản sao này") }
                        TextButton(onClick = onCancelPreview, enabled = !state.busy) { Text("Hủy khôi phục") }
                    }
                }
            }
            if (state.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Đang xử lý dữ liệu…", color = SmartPayMuted)
            }
            state.message?.let { Text(it, color = if (state.failed) SmartPayExpense else SmartPayPurpleInk) }
            Text("Sao lưu thủ công, tối đa 16 MB / 50.000 bản ghi. Bản sao chỉ chứa dữ liệu đã nhận; không lấy lại giao dịch mà SmartPay chưa từng đọc được.",
                style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
        }
    }
}
