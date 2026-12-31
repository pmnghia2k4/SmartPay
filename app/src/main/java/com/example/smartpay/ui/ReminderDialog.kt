package com.example.smartpay.ui

import android.app.TimePickerDialog
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.example.smartpay.reminders.ReminderState
import com.example.smartpay.reminders.ReviewSchedule
import com.example.smartpay.data.formatMoney
import com.example.smartpay.ui.theme.SmartPayMuted
import com.example.smartpay.ui.theme.SmartPayPurpleInk
import com.example.smartpay.ui.theme.LocalAppearance

@Composable
internal fun ReminderDialog(state: ReminderState, onChange: (ReviewSchedule) -> Unit,
    walletAmount: Long, hideBalance: Boolean, onWalletAlertsChange: (Boolean) -> Unit,
    onCheckWallet: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val schedule = state.schedule
    var picking by rememberSaveable { mutableStateOf(false) }
    val save by rememberUpdatedState(onChange)
    if (picking) {
        val pickerTheme = if (LocalAppearance.current.dark) android.R.style.Theme_Material_Dialog_Alert
            else android.R.style.Theme_Material_Light_Dialog_Alert
        DisposableEffect(context, pickerTheme) {
            val picker = TimePickerDialog(context, pickerTheme, { _, hour, minute ->
                save(schedule.copy(minute = hour * 60 + minute))
            }, schedule.minute / 60, schedule.minute % 60, true)
            picker.setOnDismissListener { picking = false }
            picker.show()
            onDispose { picker.setOnDismissListener(null); picker.dismiss() }
        }
    }

    fun openSettings(intent: Intent) {
        runCatching { context.startActivity(intent) }.onFailure {
            Toast.makeText(context, "Hãy mở Cài đặt Android và chọn SmartPay.", Toast.LENGTH_LONG).show()
        }
    }

    AlertDialog(onDismissRequest = onClose, title = { Text("Thông báo") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (walletAmount < 0) {
                Surface(color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer, shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (hideBalance) "Cần kiểm tra ví" else "Số dư trong ví đang âm",
                            style = MaterialTheme.typography.titleMedium)
                        if (!hideBalance) Text("Ví đang âm ${formatMoney(-walletAmount)}. Hãy kiểm tra các khoản thu và chi.")
                        Button(onClick = onCheckWallet) { Text("Kiểm tra số dư") }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().toggleable(value = state.walletEnabled, role = Role.Switch,
                onValueChange = onWalletAlertsChange), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Cảnh báo số dư âm", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(checked = state.walletEnabled, onCheckedChange = null)
            }
            Text("Gửi ngay khi số dư trong ví chuyển sang âm.",
                style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
            if (state.walletEnabled && !state.walletAllowed || schedule.enabled && !state.allowed) {
                Text("Android đang chặn thông báo. Hãy kiểm tra quyền và các kênh thông báo của SmartPay.",
                    color = MaterialTheme.colorScheme.error)
                TextButton(onClick = {
                    openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }) { Text("Mở cài đặt thông báo") }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().toggleable(value = schedule.enabled, role = Role.Switch,
                onValueChange = { onChange(schedule.copy(enabled = it)) }),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Nhắc phân loại giao dịch", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(checked = schedule.enabled, onCheckedChange = null)
            }
            Text("SmartPay nhắc tối đa một lần mỗi ngày nếu còn giao dịch cần phân loại. Ngày cuối tháng, lời nhắc tổng hợp cả tháng thay cho riêng hôm nay.",
                style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
            OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Giờ nhắc")
                Spacer(Modifier.weight(1f))
                Text(schedule.label, style = MaterialTheme.typography.titleLarge, color = SmartPayPurpleInk)
            }
            if (schedule.enabled && state.allowed && !state.precise && Build.VERSION.SDK_INT >= 31) {
                Text("Android có thể gửi muộn nếu chưa cho phép báo thức và lời nhắc chính xác.",
                    style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
                TextButton(onClick = {
                    openSettings(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        "package:${context.packageName}".toUri()))
                }) { Text("Cho phép nhắc đúng giờ") }
            }
        }
    }, confirmButton = { TextButton(onClick = onClose) { Text("Xong") } })
}
