package com.example.smartpay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.smartpay.data.WalletBalance
import com.example.smartpay.data.formatMoney
import com.example.smartpay.ui.components.SmartPayIcons
import com.example.smartpay.ui.theme.*
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun BalanceLoading(localReady: Boolean, error: String?, onRetry: () -> Unit, onLogout: () -> Unit) {
    var delayed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(8000); delayed = true }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Spacer(Modifier.height(18.dp))
        Text("Đang kiểm tra số dư ví…")
        if (delayed || error != null) {
            Spacer(Modifier.height(12.dp))
            Text(error ?: if (localReady) "Kiểm tra kết nối để tải số dư đã lưu trên tài khoản."
                else "Chưa mở được ví trên thiết bị.", textAlign = TextAlign.Center, color = SmartPayMuted)
            Button(onClick = onRetry) { Text("Thử lại") }
            TextButton(onClick = onLogout) { Text("Đăng xuất") }
        }
    }
}

@Composable
internal fun OpeningBalanceScreen(state: WalletSaveState, onSave: (Long) -> Unit, onLogout: () -> Unit) {
    var digits by rememberSaveable { mutableStateOf("") }
    val value = digits.toLongOrNull()
    val surface = MaterialTheme.colorScheme.surface
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(SmartPayCream, surface, surface)))
        .safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("SmartPay", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(44.dp))
        Surface(shape = CircleShape, color = SmartPayPurple, contentColor = MaterialTheme.colorScheme.onPrimary) {
            Icon(SmartPayIcons.Wallet, null, Modifier.padding(20.dp).size(38.dp))
        }
        Spacer(Modifier.height(24.dp))
        Text("Nhập số dư ban đầu", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text("Bạn đang có bao nhiêu tiền trong ví và các tài khoản muốn theo dõi?",
            textAlign = TextAlign.Center, color = SmartPayMuted)
        Spacer(Modifier.height(22.dp))
        AmountField(digits, { digits = it }, "Số dư ban đầu (VND)", enabled = !state.saving,
            supportingText = if (value == null) "Bạn có thể nhập 0 nếu ví đang trống." else formatMoney(value))
        Spacer(Modifier.height(12.dp))
        Text("Số dư ban đầu không tính vào thu nhập. Bạn có thể điều chỉnh sau tại Trang chủ.",
            style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
        state.error?.let { Text(it, color = SmartPayExpense, modifier = Modifier.padding(top = 12.dp)) }
        Spacer(Modifier.height(24.dp))
        Button(onClick = { value?.let(onSave) }, enabled = !state.saving && value != null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(if (state.saving) "Đang lưu…" else "Lưu số dư ban đầu")
        }
        TextButton(onClick = onLogout, enabled = !state.saving) { Text("Đăng xuất") }
    }
}

private fun signedMoney(value: Long) = (if (value > 0) "+" else "") + formatMoney(value)

@Composable
internal fun AdjustBalanceDialog(balance: WalletBalance, state: WalletSaveState, onDismiss: () -> Unit, onSave: (Long) -> Unit,
    onTransactions: () -> Unit) {
    var digits by rememberSaveable { mutableStateOf("") }
    var history by rememberSaveable { mutableStateOf(false) }
    var reviewedKey by rememberSaveable { mutableStateOf(balance.latest?.key) }
    var reviewedNet by rememberSaveable { mutableLongStateOf(balance.net) }
    val stale = reviewedKey != balance.latest?.key || reviewedNet != balance.net
    val value = digits.toLongOrNull()
    val difference = value?.minus(balance.amount)
    val canSave = !state.saving && !stale && difference != null && (difference != 0L || balance.latest == null)
    if (history) {
        val dateFormat = remember { DateTimeFormatter.ofPattern("dd/MM/yyyy · HH:mm").withZone(ZoneId.systemDefault()) }
        AlertDialog(onDismissRequest = { history = false }, title = { Text("Lịch sử điều chỉnh") },
            text = {
                LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(balance.history, key = { it.key }) { entry ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(dateFormat.format(Instant.ofEpochMilli(entry.timestamp)), color = SmartPayMuted,
                                style = MaterialTheme.typography.bodySmall)
                            val from = entry.previousBalance
                            Text(if (from == null) "Số dư ban đầu" else "Từ " + formatMoney(from))
                            Text(formatMoney(entry.amount), style = MaterialTheme.typography.titleMedium)
                            if (from != null) Text(signedMoney(entry.amount - from),
                                color = if (entry.amount > from) SmartPayIncome else SmartPayExpense)
                            HorizontalDivider(color = SmartPayOutline)
                        }
                    }
                }
            }, confirmButton = { TextButton(onClick = { history = false }) { Text("Quay lại") } })
        return
    }
    AlertDialog(onDismissRequest = { if (!state.saving) onDismiss() },
        title = { Text("Điều chỉnh số dư") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (balance.latest == null) "Số dư tạm tính từ các giao dịch" else "Số dư hiện tại", color = SmartPayMuted)
                Text(formatMoney(balance.amount), style = MaterialTheme.typography.headlineSmall,
                    color = if (balance.amount < 0) SmartPayExpense else SmartPayPurpleInk)
                if (balance.amount < 0) {
                    Text("Số dư đang âm. Kiểm tra khoản thu còn thiếu hoặc khoản chi bị ghi trùng trước khi điều chỉnh.")
                    TextButton(onClick = onTransactions, enabled = !state.saving) { Text("Xem giao dịch") }
                }
                AmountField(digits, { digits = it }, "Số dư thực tế (VND)", enabled = !state.saving)
                if (difference != null) Text("Chênh lệch " + signedMoney(difference),
                    fontWeight = FontWeight.SemiBold, color = when {
                        difference > 0 -> SmartPayIncome
                        difference < 0 -> SmartPayExpense
                        else -> SmartPayMuted
                    })
                Text("Điều chỉnh chỉ cập nhật số dư ví. Thu nhập, chi tiêu và ngân sách vẫn giữ nguyên.",
                    style = MaterialTheme.typography.bodyMedium)
                if (stale && !state.saving) {
                    Text("Số dư vừa thay đổi. Hãy xem lại chênh lệch.", color = SmartPayExpense)
                    TextButton(onClick = { reviewedKey = balance.latest?.key; reviewedNet = balance.net }) { Text("Đã xem lại") }
                } else state.error?.let { Text(it, color = SmartPayExpense) }
                if (balance.history.isNotEmpty()) TextButton(onClick = { history = true }, enabled = !state.saving) {
                    Text("Lịch sử điều chỉnh")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !state.saving) { Text("Hủy") } },
        confirmButton = {
            Button(onClick = { if (canSave) onSave(requireNotNull(value)) }, enabled = canSave) {
                Text(if (state.saving) "Đang lưu…" else "Xác nhận")
            }
        })
}
