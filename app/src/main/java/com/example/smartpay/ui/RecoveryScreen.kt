package com.example.smartpay.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.smartpay.ui.components.SmartPayIcons
import com.example.smartpay.ui.theme.SmartPayPurple
import com.example.smartpay.ui.theme.SmartPayPurpleSoft
import kotlinx.coroutines.delay

@Composable
internal fun RecoveryScreen(state: RecoveryState, edit: (String) -> Unit, send: () -> Unit,
    save: (String, String) -> Unit, back: () -> Unit) {
    val step = state.step
    var password by remember(step) { mutableStateOf("") }
    var repeat by remember(step) { mutableStateOf("") }
    var visible by remember(step) { mutableStateOf(false) }
    val remaining by produceState(0L, state.resendAfter) {
        do {
            value = ((state.resendAfter - SystemClock.elapsedRealtime() + 999L) / 1000L).coerceAtLeast(0L)
            if (value > 0) delay(1000L)
        } while (value > 0)
    }

    val (title, description) = when (step) {
        RecoveryStep.EMAIL -> "Quên mật khẩu?" to
            "Nhập email đã đăng ký SmartPay để nhận liên kết đặt lại mật khẩu."
        RecoveryStep.SENT -> "Kiểm tra email" to
            "Nếu ${state.email} đã đăng ký SmartPay, bạn sẽ nhận được email. Mở liên kết mới nhất trên điện thoại này. Nếu chưa thấy thư, hãy kiểm tra mục thư rác."
        RecoveryStep.VERIFY -> "Đang xác minh liên kết…" to ""
        RecoveryStep.PASSWORD -> "Đặt mật khẩu mới" to
            "Chọn mật khẩu có ít nhất 8 ký tự cho ${state.email}."
        RecoveryStep.COMPLETE -> "Đã đặt lại mật khẩu" to
            "Bạn có thể đăng nhập SmartPay bằng mật khẩu mới."
    }
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding().imePadding().fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(if (step == RecoveryStep.COMPLETE) SmartPayIcons.Check else SmartPayIcons.Lock,
                        contentDescription = null, tint = SmartPayPurple,
                        modifier = Modifier.size(44.dp).background(SmartPayPurpleSoft, CircleShape).padding(10.dp))
                    Text("SmartPay", color = SmartPayPurple, style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold)
                }
                Text(title, style = MaterialTheme.typography.headlineSmall)
                if (description.isNotEmpty()) Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant)
                when (step) {
                    RecoveryStep.EMAIL -> OutlinedTextField(state.email, edit, label = { Text("Email") },
                        singleLine = true, enabled = !state.busy, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                    RecoveryStep.VERIFY -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    RecoveryStep.PASSWORD -> {
                        PasswordField("Mật khẩu mới", password, visible, state.busy) { password = it }
                        PasswordField("Nhập lại mật khẩu mới", repeat, visible, state.busy) { repeat = it }
                        TextButton(onClick = { visible = !visible }, enabled = !state.busy) {
                            Text(if (visible) "Ẩn mật khẩu" else "Hiện mật khẩu")
                        }
                    }
                    else -> Unit
                }
                state.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                if (step != RecoveryStep.VERIFY) {
                    val waiting = (step == RecoveryStep.SENT || step == RecoveryStep.EMAIL) && remaining > 0
                    Button(onClick = {
                        when (step) {
                            RecoveryStep.PASSWORD -> save(password, repeat)
                            RecoveryStep.COMPLETE -> back()
                            else -> send()
                        }
                    }, enabled = !state.busy && !waiting, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        shape = RoundedCornerShape(16.dp)) {
                        Text(when {
                            state.busy -> "Đang xử lý…"
                            waiting -> "Gửi lại sau $remaining giây"
                            step == RecoveryStep.SENT -> "Gửi lại liên kết"
                            step == RecoveryStep.PASSWORD -> "Lưu mật khẩu mới"
                            step == RecoveryStep.COMPLETE -> "Về đăng nhập"
                            else -> "Gửi liên kết"
                        })
                    }
                    if (step == RecoveryStep.SENT) TextButton(onClick = { edit(state.email) },
                        enabled = !state.busy, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("Đổi địa chỉ email")
                    }
                    if (step != RecoveryStep.COMPLETE) TextButton(onClick = back, enabled = !state.busy,
                        modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Về đăng nhập") }
                }
            }
        }
    }
}
