package com.example.smartpay.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.smartpay.data.ImportSettings
import com.example.smartpay.data.SpendingCategory
import com.example.smartpay.data.formatMoney
import com.example.smartpay.notifications.ImportHealth
import java.time.LocalDate
import com.example.smartpay.ui.theme.*
import com.example.smartpay.ui.components.SmartPayIcons

private enum class BankSetup { SOURCES, SOURCES_TO_ENABLE, CONSENT }

@Composable
fun NotificationSettingsScreen(
    settings: ImportSettings,
    sources: List<NotificationSource>,
    accessGranted: Boolean,
    connected: Boolean,
    onSelectSource: (String, Boolean) -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
    health: ImportHealth = ImportHealth(),
    recovering: Boolean = false,
    onRecover: () -> Unit = {},
    onRetry: () -> Unit = {},
    onResolve: (String, Long, Boolean, SpendingCategory?, LocalDate) -> Unit = { _, _, _, _, _ -> },
    onIgnore: (String) -> Unit = {},
    onAcknowledgeGap: () -> Unit = {},
    onViewTransactions: () -> Unit = {},
    error: String? = null,
    onAddMissing: (Long, Boolean, SpendingCategory?, LocalDate) -> Unit = { _, _, _, _ -> },
    categoriesOn: (LocalDate) -> List<SpendingCategory> = { emptyList() },
    onOpenSaved: (Long) -> Unit = { onViewTransactions() }
) {
    var setup by rememberSaveable { mutableStateOf<BankSetup?>(null) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var showReview by rememberSaveable { mutableStateOf(false) }
    var showSaved by rememberSaveable { mutableStateOf(false) }
    var showManual by rememberSaveable { mutableStateOf(false) }
    if (showManual) ImportReviewDialog(null, categoriesOn = categoriesOn, onDismiss = { showManual = false }, onIgnore = {},
        onViewTransactions = onViewTransactions, onSave = { amount, income, category, date ->
            onAddMissing(amount, income, category, date); showManual = false
        })
    health.attention.find { it.id == selected }?.let { entry ->
        ImportReviewDialog(entry, categoriesOn = categoriesOn, onDismiss = { selected = null }, onIgnore = { onIgnore(entry.id); selected = null },
            onViewTransactions = onViewTransactions, onSave = { amount, income, category, date ->
                onResolve(entry.id, amount, income, category, date); selected = null
            })
    }
    if (setup == BankSetup.SOURCES || setup == BankSetup.SOURCES_TO_ENABLE) {
        val enabling = setup == BankSetup.SOURCES_TO_ENABLE
        BankSourceDialog(sources, settings.packages, onSelectSource, enabling,
            onDismiss = { setup = null }, onDone = { setup = if (enabling) BankSetup.CONSENT else null })
    }
    if (setup == BankSetup.CONSENT) {
        AlertDialog(onDismissRequest = { setup = null }, title = { Text("Bật ghi tự động?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("SmartPay đọc thông báo từ các ứng dụng bạn chọn, kể cả khi chạy nền, để lấy số tiền thu chi bằng VND và gợi ý danh mục.")
                    Text("Giao dịch được lưu trên máy và đồng bộ với tài khoản. Nội dung thông báo gốc và mã OTP không được lưu.")
                    if (!accessGranted) Text("Bạn cần cấp quyền truy cập thông báo trong cài đặt Android.")
                }
            }, confirmButton = {
                Button(enabled = settings.packages.isNotEmpty(), onClick = {
                    setup = null
                    onSetEnabled(true)
                    if (!accessGranted) onOpenSettings()
                }) { Text(if (accessGranted) "Đồng ý và bật" else "Đồng ý và cấp quyền") }
            }, dismissButton = { TextButton(onClick = { setup = null }) { Text("Hủy") } })
    }

    BackHandler(onBack = onBack)
    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("Quay lại") }
            Text("Thông báo ngân hàng", style = MaterialTheme.typography.titleMedium)
        }
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (error != null) item { Text(error, color = SmartPayExpense, style = MaterialTheme.typography.bodyMedium) }
            item(key = "setup") {
                Surface(shape = RoundedCornerShape(18.dp), color = SmartPayPurpleSoft) {
                    Column {
                        Row(Modifier.fillMaxWidth().toggleable(settings.enabled, role = Role.Switch, onValueChange = { enable ->
                            if (!enable) onSetEnabled(false)
                            else setup = if (settings.packages.isEmpty()) BankSetup.SOURCES_TO_ENABLE else BankSetup.CONSENT
                        }).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("Ghi tự động", style = MaterialTheme.typography.titleMedium)
                                Text(when {
                                    !settings.enabled -> "Đang tắt"
                                    !accessGranted -> "Thiếu quyền truy cập thông báo"
                                    !connected -> "Đang chờ Android kết nối"
                                    else -> "Đang nghe thông báo"
                                }, color = SmartPayPurpleInk, style = MaterialTheme.typography.bodyMedium)
                            }
                            Switch(checked = settings.enabled, onCheckedChange = null)
                        }
                        if (settings.enabled && !accessGranted) TextButton(onClick = onOpenSettings,
                            modifier = Modifier.padding(horizontal = 8.dp)) { Text("Cấp quyền trong Android") }
                        HorizontalDivider(color = SmartPayOutline)
                        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { setup = BankSetup.SOURCES }
                            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Ứng dụng ngân hàng", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text(if (settings.packages.isEmpty()) "Chọn ứng dụng" else "${settings.packages.size} đã chọn",
                                color = SmartPayPurpleInk, style = MaterialTheme.typography.labelLarge)
                            Icon(SmartPayIcons.Chevron, null, Modifier.size(16.dp), tint = SmartPayPurpleInk)
                        }
                    }
                }
            }
            item(key = "health") {
                ImportHealthCard(health, settings, showReview, onToggleReview = { showReview = !showReview; showSaved = false },
                    onShowSaved = { showSaved = !showSaved; showReview = false },
                    onRetry = onRetry, onAcknowledgeGap = onAcknowledgeGap)
            }
            if (showSaved && health.saved > 0) {
                item { Text("Thông báo đã ghi gần nhất", style = MaterialTheme.typography.titleMedium) }
                items(health.recentSaved, key = { "saved_${it.id}" }) { entry ->
                    Column(Modifier.fillMaxWidth().clickable(enabled = entry.bookedTransactionId != null, role = Role.Button,
                        onClickLabel = "Xem giao dịch trong ví") { entry.bookedTransactionId?.let(onOpenSaved) }
                        .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Text(entry.source + " · " + importTime(entry.postTime), style = MaterialTheme.typography.bodySmall)
                        val amount = entry.bookedAmount ?: entry.amount
                        val income = if (entry.bookedAmount != null) entry.bookedIncome else entry.isIncome
                        amount?.let { Text((if (income) "+" else "−") + formatMoney(it), style = MaterialTheme.typography.titleMedium) }
                        if (entry.bookedTransactionId == null) Text("Giao dịch không còn trong ví", style = MaterialTheme.typography.bodySmall)
                    }
                }
                item { TextButton(onClick = onViewTransactions) { Text("Xem giao dịch đã ghi") } }
            }
            if (showReview && health.review > 0) {
                if (health.review > health.attention.size) item {
                    Text("Đang hiển thị ${health.attention.size} mục gần nhất. Xử lý xong để xem tiếp.", style = MaterialTheme.typography.bodySmall)
                }
                items(health.attention, key = { "review_${it.id}" }) { entry -> ImportReviewRow(entry) { selected = entry.id } }
            }
            item(key = "details") {
                ImportDetails(health, settings, accessGranted, connected, recovering, onRecover, onOpenSettings)
            }
            item(key = "manual") {
                OutlinedButton(onClick = { showManual = true }, modifier = Modifier.fillMaxWidth()) { Text("Bổ sung giao dịch thiếu") }
            }
        }
    }
}

@Composable
private fun BankSourceDialog(sources: List<NotificationSource>, packages: Set<String>, onSelect: (String, Boolean) -> Unit,
    enabling: Boolean, onDismiss: () -> Unit, onDone: () -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    val filtered = remember(sources, packages, search) {
        val available = sources.mapTo(mutableSetOf()) { it.packageName }
        val missing = (packages - available).map { NotificationSource(it, "Nguồn không còn khả dụng") }
        (missing + sources).filter { it.label.contains(search.trim(), true) || it.packageName.contains(search.trim(), true) }
            .sortedByDescending { it.packageName in packages }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Chọn ứng dụng ngân hàng") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(search, { search = it }, singleLine = true, label = { Text("Tìm tên ứng dụng") },
                modifier = Modifier.fillMaxWidth())
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                items(filtered, key = { it.packageName }) { source ->
                    val selected = source.packageName in packages
                    Row(Modifier.fillMaxWidth().toggleable(selected, role = Role.Checkbox, onValueChange = { onSelect(source.packageName, it) })
                        .heightIn(min = 48.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = selected, onCheckedChange = null)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(source.label, style = MaterialTheme.typography.bodyMedium)
                            Text(source.packageName, style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
                        }
                    }
                }
                if (filtered.isEmpty()) item { Text("Không tìm thấy ứng dụng phù hợp.", Modifier.padding(vertical = 8.dp)) }
            }
        }
    }, confirmButton = { Button(onClick = onDone, enabled = !enabling || packages.isNotEmpty()) { Text(if (enabling) "Tiếp tục" else "Xong") } },
        dismissButton = if (enabling) { { TextButton(onClick = onDismiss) { Text("Để sau") } } } else null)
}
