package com.example.smartpay.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.smartpay.data.ImportSettings
import com.example.smartpay.data.SpendingCategory
import com.example.smartpay.data.formatMoney
import com.example.smartpay.notifications.ImportEntry
import com.example.smartpay.notifications.ImportHealth
import com.example.smartpay.ui.theme.*
import com.example.smartpay.ui.components.SmartPayIcons
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun ImportHealthCard(health: ImportHealth, settings: ImportSettings, showReview: Boolean,
    onToggleReview: () -> Unit, onShowSaved: () -> Unit, onRetry: () -> Unit, onAcknowledgeGap: () -> Unit) {
    Surface(shape = RoundedCornerShape(18.dp), color = SmartPaySurface) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Theo dõi ghi nhận", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ImportCount("Đã ghi", health.saved, Modifier.weight(1f).clickable(enabled = health.saved > 0,
                    role = Role.Button, onClickLabel = "Xem số tiền đã ghi", onClick = onShowSaved))
                ImportCount("Chờ lưu", health.pending, Modifier.weight(1f))
                ImportCount("Cần kiểm tra", health.review, Modifier.weight(1f))
            }
            if (health.review > 0) OutlinedButton(onClick = onToggleReview, modifier = Modifier.fillMaxWidth()) {
                Text(if (showReview) "Thu gọn danh sách" else "Xem ${health.review} mục cần kiểm tra")
            }
            if (health.pending > 0) {
                if (settings.enabled) TextButton(onClick = onRetry) { Text("Thử lưu lại (${health.pending})") }
                else Text("Bật ghi tự động để tiếp tục lưu các mục đang chờ.", style = MaterialTheme.typography.bodySmall)
            }
            if (settings.captureFailure) {
                Text("Có thông báo chưa lưu được. Hãy đối chiếu lịch sử ngân hàng.", color = SmartPayExpense,
                    style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onAcknowledgeGap) { Text("Tôi đã đối chiếu lịch sử ngân hàng") }
            }
        }
    }
}

@Composable
internal fun ImportDetails(health: ImportHealth, settings: ImportSettings, access: Boolean, connected: Boolean,
    recovering: Boolean, onRecover: () -> Unit, onOpenSettings: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(16.dp), color = SmartPaySurface) {
        Column {
            Row(Modifier.fillMaxWidth().semantics { stateDescription = if (expanded) "Đã mở rộng" else "Đã thu gọn" }
                .clickable(role = Role.Button) { expanded = !expanded }
                .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Chi tiết ghi nhận", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Icon(SmartPayIcons.Chevron, null, Modifier.size(18.dp).rotate(if (expanded) -90f else 90f), tint = SmartPayPurpleInk)
            }
            if (expanded) Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HorizontalDivider(color = SmartPayOutline)
                Text("${health.received} thông báo đã tiếp nhận", style = MaterialTheme.typography.bodyMedium)
                Text("${health.duplicate} mục trùng · ${health.ignored} bỏ qua · ${health.recovered} đã khôi phục", style = MaterialTheme.typography.bodySmall)
                Text("Lần xử lý gần nhất", style = MaterialTheme.typography.labelLarge)
                Text(settings.lastResult, style = MaterialTheme.typography.bodySmall)
                if (settings.lastReceivedAt > 0) Text(importTime(settings.lastReceivedAt), style = MaterialTheme.typography.bodySmall)
                if (settings.lastDisconnectedAt > 0) Text("Ngắt kết nối lúc ${importTime(settings.lastDisconnectedAt)}", style = MaterialTheme.typography.bodySmall)
                if (settings.lastRecoveryAt > 0) Text("Quét gần nhất lúc ${importTime(settings.lastRecoveryAt)}", style = MaterialTheme.typography.bodySmall)
                Text("SmartPay lọc quảng cáo và các giao dịch chưa thành công. Khi khôi phục, ứng dụng chỉ đọc được các thông báo còn trên điện thoại từ khi bạn bật nguồn.",
                    style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
                if (settings.enabled && access && !connected) Text("Nếu Android chưa kết nối lại, kiểm tra quyền thông báo và cài đặt chạy nền.", style = MaterialTheme.typography.bodySmall)
                Button(onClick = onRecover, enabled = settings.enabled && access && !recovering, modifier = Modifier.fillMaxWidth()) {
                    Text(if (recovering) "Đang kiểm tra…" else "Kiểm tra & khôi phục")
                }
                TextButton(onClick = onOpenSettings) { Text("Quyền thông báo Android · ${if (access) "Đã cấp" else "Chưa cấp"}") }
            }
        }
    }
}

@Composable
private fun ImportCount(label: String, value: Int, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(value.toString(), style = MaterialTheme.typography.headlineSmall, color = if (label == "Cần kiểm tra" && value > 0) SmartPayExpense else SmartPayPurple)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

fun importTime(time: Long): String = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy"))

private fun bookedLabel(entry: ImportEntry): String? = entry.bookedAmount?.let {
    "Đã ghi trong ví: " + (if (entry.bookedIncome) "+" else "−") + formatMoney(it)
}

@Composable
fun ImportReviewRow(entry: ImportEntry, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = SmartPayPurpleSoft) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(entry.source, style = MaterialTheme.typography.titleMedium)
            Text(importTime(entry.postTime), style = MaterialTheme.typography.bodySmall)
            entry.amount?.let { Text((if (entry.isIncome) "+" else "−") + formatMoney(it), style = MaterialTheme.typography.titleMedium) }
            bookedLabel(entry)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Text(entry.reason, style = MaterialTheme.typography.bodySmall)
            Text("Kiểm tra mục này", color = SmartPayPurpleInk, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun ImportReviewDialog(entry: ImportEntry?, categoriesOn: (LocalDate) -> List<SpendingCategory>, onDismiss: () -> Unit, onIgnore: () -> Unit, onViewTransactions: () -> Unit,
    onSave: (Long, Boolean, SpendingCategory?, LocalDate) -> Unit) {
    val entryTime = remember(entry?.id) { entry?.postTime ?: System.currentTimeMillis() }
    val initialAmount = entry?.amount ?: entry?.bookedAmount
    var enteredAmount by rememberSaveable(entry?.id) { mutableStateOf<String?>(null) }
    val amountText = enteredAmount ?: initialAmount?.toString().orEmpty()
    var selectedIncome by rememberSaveable(entry?.id) { mutableStateOf<Boolean?>(null) }
    val income = selectedIncome ?: (if (entry?.amount == null) entry?.bookedIncome else entry.isIncome) ?: false
    // Checking that a bank receipt is missing does not confirm its suggested category.
    var category by rememberSaveable(entry?.id) { mutableStateOf<SpendingCategory?>(null) }
    var dateText by rememberSaveable(entry?.id) { mutableStateOf(Instant.ofEpochMilli(entryTime).atZone(ZoneId.systemDefault()).toLocalDate().toString()) }
    var expanded by remember { mutableStateOf(false) }
    var checked by rememberSaveable(entry?.id) { mutableStateOf(false) }
    val amount = amountText.toLongOrNull()?.takeIf { it in 1..999_999_999_999L }
    val date = runCatching { LocalDate.parse(dateText) }.getOrNull()
    val categories = date?.let(categoriesOn).orEmpty()
    val expenseCategory = category?.takeIf { it in categories }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (entry == null) "Bổ sung giao dịch thiếu" else "Kiểm tra giao dịch") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${entry?.source ?: "Nhập tay"} · ${importTime(entryTime)}", style = MaterialTheme.typography.bodySmall)
                Text(entry?.reason ?: "Đối chiếu lịch sử ngân hàng và các giao dịch đã ghi trước khi nhập bổ sung. Chọn đúng khoản thu/chi và ngày giao dịch.")
                entry?.let(::bookedLabel)?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                TextButton(onClick = onViewTransactions) { Text("Xem giao dịch đã ghi") }
                AmountField(amountText, { enteredAmount = it }, "Số tiền (VND)")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !income, onClick = { selectedIncome = false }, label = { Text("Chi tiêu") })
                    FilterChip(selected = income, onClick = { selectedIncome = true }, label = { Text("Thu nhập") })
                }
                OutlinedTextField(value = dateText, onValueChange = { dateText = it.take(10) }, label = { Text("Ngày (yyyy-MM-dd)") },
                    isError = date == null, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (!income && date != null && categories.isEmpty()) EmptyBudgetCategories(date, canRecord = true)
                if (!income && expenseCategory == null) {
                    entry?.category?.takeIf { it in categories }?.let { suggestion ->
                        TextButton(onClick = { category = suggestion }) { Text("Dùng gợi ý · ${suggestion.label}") }
                    }
                }
                if (!income && categories.isNotEmpty()) Box {
                    OutlinedButton(onClick = { expanded = true }, enabled = categories.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text(expenseCategory?.label ?: "Chọn danh mục") }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        categories.forEach { item -> DropdownMenuItem(text = { Text(item.label) }, onClick = { category = item; expanded = false }) }
                    }
                }
                Row {
                    Checkbox(checked = checked, onCheckedChange = { checked = it })
                    Text("Tôi đã đối chiếu ngân hàng và xác nhận khoản này chưa có trong SmartPay.", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall)
                }
                if (entry != null) TextButton(onClick = onIgnore) { Text("Đã có / không cần ghi") }
            }
        },
        confirmButton = { Button(enabled = amount != null && date != null && checked && (income || categories.isEmpty() || expenseCategory != null),
            onClick = { onSave(amount!!, income, if (income) null else expenseCategory, date!!) }) { Text("Ghi khoản này") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Để sau") } })
}
