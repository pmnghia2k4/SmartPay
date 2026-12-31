package com.example.smartpay.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.smartpay.cloud.AvatarColor
import com.example.smartpay.cloud.UserProfile
import com.example.smartpay.reminders.ReminderState
import com.example.smartpay.reminders.ReviewSchedule
import com.example.smartpay.ui.components.SmartPayIcons
import com.example.smartpay.ui.theme.*
import java.time.format.DateTimeFormatter

private enum class ProfileDialog { EDIT, PASSWORD, LOGOUT, REMINDERS }

private val AvatarColor.tint: Color get() = when (this) {
    AvatarColor.PURPLE -> Color(0xFF5520B2)
    AvatarColor.TEAL -> Color(0xFF006B59)
    AvatarColor.BLUE -> Color(0xFF2655A3)
    AvatarColor.ROSE -> Color(0xFF9A3659)
}

@Composable
internal fun ProfileAvatar(profile: UserProfile, email: String, size: Dp) {
    Box(Modifier.size(size).background(profile.color.tint, CircleShape), contentAlignment = Alignment.Center) {
        Text(profile.initials(email), color = Color.White, fontWeight = FontWeight.Bold,
            style = if (size >= 56.dp) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.labelLarge,
            maxLines = 1)
    }
}

@Composable
internal fun ProfileScreen(
    email: String?, profile: UserProfile, edit: ProfileEditState, syncStatus: String, importStatus: String,
    onRefresh: () -> Unit, onSave: (String, AvatarColor) -> Unit, onPassword: (String, String) -> Unit,
    onReset: () -> Unit, onFeedback: (String) -> Unit, onSync: () -> Unit, onNotifications: () -> Unit,
    onInsight: () -> Unit, onSummary: () -> Unit, onLogout: () -> Unit, modifier: Modifier = Modifier,
    reminders: ReminderState = ReminderState(), onReminderChange: (ReviewSchedule) -> Unit = {},
    walletAmount: Long = 0L, hideBalance: Boolean = false,
    onWalletAlertsChange: (Boolean) -> Unit = {}, onCheckWallet: () -> Unit = {}
) {
    var dialog by rememberSaveable(email) { mutableStateOf<ProfileDialog?>(null) }
    LaunchedEffect(email) { if (email != null) onRefresh() }
    LaunchedEffect(edit.success) {
        edit.success?.let { message -> dialog = null; onFeedback(message); onReset() }
    }
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        if (email != null) {
            Surface(onClick = { onReset(); dialog = ProfileDialog.EDIT }, color = SmartPayPurpleSoft,
                shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    ProfileAvatar(profile, email, 58.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(profile.label(email), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, color = SmartPayInk)
                        Text(email, style = MaterialTheme.typography.bodySmall, color = SmartPayMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("Chỉnh sửa hồ sơ", color = SmartPayPurpleInk, style = MaterialTheme.typography.labelLarge)
                    }
                    Icon(SmartPayIcons.Chevron, null, Modifier.size(18.dp), tint = SmartPayPurpleInk)
                }
            }
            SettingsGroup("Tài khoản") {
                SettingsRow(SmartPayIcons.Lock, "Đổi mật khẩu", onClick = { onReset(); dialog = ProfileDialog.PASSWORD })
                SettingsDivider()
                SettingsRow(SmartPayIcons.Transactions, "Đồng bộ tài khoản", syncStatus, onSync)
            }
        }
        ThemeSelector()
        SettingsGroup("Quản lý chi tiêu") {
            Row(Modifier.fillMaxWidth().padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    SettingsRow(SmartPayIcons.Bell, "Thông báo", if (hideBalance || walletAmount >= 0) reminders.summary
                        else "Số dư trong ví đang âm · Chạm để xem") { dialog = ProfileDialog.REMINDERS }
                }
                Switch(
                    checked = reminders.schedule.enabled,
                    onCheckedChange = { enabled -> onReminderChange(reminders.schedule.copy(enabled = enabled)) },
                    modifier = Modifier.semantics { contentDescription = "Nhắc phân loại giao dịch hằng ngày" }
                )
            }
            SettingsDivider()
            SettingsRow(SmartPayIcons.Bank, "Ghi tự động từ ngân hàng", importStatus, onNotifications)
            SettingsDivider()
            SettingsRow(SmartPayIcons.Sparkles, "Cảnh báo ngân sách", onClick = onInsight)
            SettingsDivider()
            SettingsRow(SmartPayIcons.Budget, "Tổng kết tháng", onClick = onSummary)
        }
        if (email != null) OutlinedButton(onClick = { dialog = ProfileDialog.LOGOUT },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, SmartPayOutline)) { Text("Đăng xuất", color = SmartPayExpense) }
    }
    fun dismiss() { if (!edit.busy) { dialog = null; onReset() } }
    when (dialog) {
        ProfileDialog.REMINDERS -> ReminderDialog(reminders, onReminderChange, walletAmount, hideBalance,
            onWalletAlertsChange, onCheckWallet = { dialog = null; onCheckWallet() }) { dialog = null }
        ProfileDialog.EDIT -> if (email != null) EditProfile(profile, email, edit, onSave, ::dismiss)
        ProfileDialog.PASSWORD -> PasswordDialog(edit, onPassword, ::dismiss)
        ProfileDialog.LOGOUT -> AlertDialog(onDismissRequest = { dialog = null }, title = { Text("Đăng xuất SmartPay?") },
            text = { Text("Ghi tự động sẽ tạm dừng. Những thay đổi đang chờ sẽ tiếp tục đồng bộ khi bạn đăng nhập lại tài khoản này.") },
            confirmButton = { TextButton(onClick = { dialog = null; onLogout() }) { Text("Đăng xuất", color = SmartPayExpense) } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Ở lại") } })
        null -> Unit
    }
}

@Composable
private fun ThemeSelector() {
    val appearance = LocalAppearance.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Chủ đề", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth().selectableGroup().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { option ->
                val selected = appearance.mode == option
                val icon = when (option) {
                    ThemeMode.LIGHT -> SmartPayIcons.Sun
                    ThemeMode.DARK -> SmartPayIcons.Moon
                    ThemeMode.SYSTEM -> SmartPayIcons.Device
                }
                Surface(selected = selected, onClick = { appearance.choose(option) },
                    modifier = Modifier.weight(1f).fillMaxHeight().semantics { role = Role.RadioButton },
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) SmartPayPurpleSoft else MaterialTheme.colorScheme.surface,
                    contentColor = if (selected) SmartPayPurpleInk else SmartPayMuted,
                    border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) SmartPayPurple else SmartPayOutline)) {
                    Column(Modifier.padding(horizontal = 3.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
                        Text(option.label, style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Surface(shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, SmartPayOutline)) {
            Column(content = content)
        }
    }
}

@Composable
private fun SettingsDivider() = HorizontalDivider(Modifier.padding(start = 60.dp), color = SmartPayOutline)

@Composable
private fun SettingsRow(icon: ImageVector, title: String, detail: String = "", onClick: () -> Unit) {
    Surface(onClick = onClick) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(34.dp).background(SmartPaySurface, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, modifier = Modifier.size(19.dp), tint = SmartPayPurpleInk)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
            }
            Icon(SmartPayIcons.Chevron, null, Modifier.size(16.dp), tint = SmartPayMuted)
        }
    }
}

@Composable
private fun EditProfile(profile: UserProfile, email: String, state: ProfileEditState,
    onSave: (String, AvatarColor) -> Unit, dismiss: () -> Unit) {
    var draft by rememberSaveable { mutableStateOf(profile.label(email).take(60)) }
    var color by rememberSaveable { mutableStateOf(profile.color) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    val valid = UserProfile.validName(draft)
    AlertDialog(onDismissRequest = dismiss, title = { Text("Chỉnh sửa hồ sơ") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(profile.copy(name = draft.trim(), color = color), email, 48.dp)
                Column {
                    Text(email, style = MaterialTheme.typography.bodyMedium)
                    profile.joined?.let { Text("Tham gia ngày " + it.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                        style = MaterialTheme.typography.bodySmall, color = SmartPayMuted) }
                }
            }
            OutlinedTextField(draft, { draft = it; invalid = false }, enabled = !state.busy, singleLine = true,
                isError = invalid, label = { Text("Tên hiển thị") }, modifier = Modifier.fillMaxWidth())
            if (invalid) Text("Nhập tên từ 1 đến 60 ký tự.", color = SmartPayExpense)
            Text("Màu đại diện", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                AvatarColor.entries.forEach { option ->
                    Box(Modifier.size(48.dp).clip(CircleShape).selectable(color == option, enabled = !state.busy, role = Role.RadioButton,
                        onClick = { color = option }).semantics { contentDescription = option.label }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(32.dp).background(option.tint, CircleShape), contentAlignment = Alignment.Center) {
                            if (color == option) Icon(SmartPayIcons.Check, null, Modifier.size(20.dp), tint = Color.White)
                        }
                    }
                }
            }
            state.error?.let { Text(it, color = SmartPayExpense) }
        }
    }, confirmButton = {
        Button(enabled = !state.busy, onClick = { invalid = !valid; if (valid) onSave(draft.trim(), color) }) {
            Text(if (state.busy) "Đang lưu…" else "Lưu thay đổi")
        }
    }, dismissButton = { TextButton(enabled = !state.busy, onClick = dismiss) { Text("Hủy") } })
}

@Composable
private fun PasswordDialog(state: ProfileEditState, onPassword: (String, String) -> Unit, dismiss: () -> Unit) {
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var validation by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Đổi mật khẩu") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PasswordField("Mật khẩu hiện tại", current, visible, state.busy) { current = it; validation = null }
            PasswordField("Mật khẩu mới", next, visible, state.busy) { next = it; validation = null }
            PasswordField("Nhập lại mật khẩu mới", confirm, visible, state.busy) { confirm = it; validation = null }
            TextButton(onClick = { visible = !visible }) { Text(if (visible) "Ẩn mật khẩu" else "Hiện mật khẩu") }
            (validation ?: state.error)?.let { Text(it, color = SmartPayExpense) }
        }
    }, confirmButton = { Button(enabled = !state.busy, onClick = {
        validation = when {
            current.isEmpty() -> "Hãy nhập mật khẩu hiện tại."
            next.length < 8 -> "Mật khẩu mới cần ít nhất 8 ký tự."
            current == next -> "Hãy chọn mật khẩu khác với mật khẩu hiện tại."
            next != confirm -> "Hai mật khẩu mới chưa trùng khớp."
            else -> null
        }
        if (validation == null) onPassword(current, next)
    }) { Text(if (state.busy) "Đang cập nhật…" else "Cập nhật mật khẩu") } },
        dismissButton = { TextButton(enabled = !state.busy, onClick = dismiss) { Text("Hủy") } })
}

@Composable
internal fun PasswordField(label: String, value: String, visible: Boolean, busy: Boolean, change: (String) -> Unit) {
    OutlinedTextField(value, change, enabled = !busy, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth())
}
