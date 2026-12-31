package com.example.smartpay.ui

import android.util.Patterns
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.smartpay.ui.theme.SmartPayPurple
import com.example.smartpay.cloud.REGISTRATION_TERMS_VERSION

@Composable
internal fun AccountScreen(state: AccountFormState, submit: (String, String, Boolean, String?) -> Unit,
    clear: () -> Unit, chooseLegacy: (Boolean) -> Unit, onForgot: (String) -> Unit = {},
    startRegistration: Boolean = false) {
    var register by rememberSaveable { mutableStateOf(startRegistration) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var repeatPassword by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var validation by remember { mutableStateOf<String?>(null) }
    var readVersion by rememberSaveable(register, email.trim()) { mutableStateOf<String?>(null) }
    var acceptedVersion by rememberSaveable(register, email.trim()) { mutableStateOf<String?>(null) }
    var showTerms by rememberSaveable(register) { mutableStateOf(false) }
    val termsRead = readVersion == REGISTRATION_TERMS_VERSION
    val termsAccepted = termsRead && acceptedVersion == REGISTRATION_TERMS_VERSION
    val locked = state.working
    val canAccept = termsRead && !locked
    fun switchMode() { register = !register; password = ""; repeatPassword = ""; visible = false; validation = null; clear() }
    Surface(modifier = Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding().imePadding().fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("SmartPay", color = SmartPayPurple, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                if (state.legacyEmail != null) {
                    Text("Gắn ví trên máy với tài khoản?", style = MaterialTheme.typography.headlineSmall)
                    Text("Điện thoại có dữ liệu SmartPay từ trước. Nếu đây là ví của bạn, giao dịch và ngân sách sẽ được đồng bộ với ${state.legacyEmail}.")
                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Button(onClick = { chooseLegacy(true) }, enabled = !locked, modifier = Modifier.fillMaxWidth()) { Text("Dùng ví trên máy") }
                    OutlinedButton(onClick = { chooseLegacy(false) }, enabled = !locked, modifier = Modifier.fillMaxWidth()) { Text("Mở ví riêng cho tài khoản") }
                } else if (state.confirmEmail) {
                    Text("Xác nhận email", style = MaterialTheme.typography.headlineSmall)
                    Text("Kiểm tra hộp thư của $email, mở liên kết xác nhận rồi quay lại SmartPay để đăng nhập.")
                    Button(onClick = { register = false; password = ""; repeatPassword = ""; visible = false; clear() },
                        modifier = Modifier.fillMaxWidth()) { Text("Về đăng nhập") }
                } else {
                    Text(if (register) "Tạo tài khoản" else "Đăng nhập", style = MaterialTheme.typography.headlineSmall)
                    OutlinedTextField(email, { email = it; validation = null }, label = { Text("Email") }, singleLine = true,
                        enabled = !locked, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(password, { password = it; validation = null }, label = { Text("Mật khẩu") }, singleLine = true,
                        enabled = !locked, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = { TextButton(onClick = { visible = !visible }) { Text(if (visible) "Ẩn" else "Hiện") } },
                        modifier = Modifier.fillMaxWidth())
                    if (!register) TextButton(
                        onClick = {
                            password = ""
                            visible = false
                            validation = null
                            clear()
                            onForgot(email.trim())
                        },
                        enabled = !locked, modifier = Modifier.align(Alignment.End)
                    ) { Text("Quên mật khẩu?") }
                    if (register) OutlinedTextField(repeatPassword, { repeatPassword = it; validation = null },
                        label = { Text("Nhập lại mật khẩu") }, singleLine = true, enabled = !locked,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    if (register) {
                        Column {
                            TextButton(onClick = { showTerms = true }, enabled = !locked) { Text("Xem điều khoản sử dụng") }
                            Row(Modifier.fillMaxWidth().toggleable(termsAccepted, enabled = canAccept, role = Role.Checkbox,
                                onValueChange = { if (canAccept) acceptedVersion = if (it) REGISTRATION_TERMS_VERSION else null })
                                .heightIn(min = 48.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = termsAccepted, enabled = canAccept, onCheckedChange = null)
                                Text("Tôi đã đọc và đồng ý với Điều khoản sử dụng SmartPay.", Modifier.padding(start = 12.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (canAccept) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    (validation ?: state.error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Button(enabled = !locked && (!register || termsAccepted), onClick = {
                        validation = when {
                            !Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() -> "Vui lòng nhập email hợp lệ."
                            password.isEmpty() -> "Vui lòng nhập mật khẩu."
                            register && password.length < 8 -> "Hãy dùng mật khẩu từ 8 ký tự."
                            register && password != repeatPassword -> "Hai mật khẩu chưa trùng khớp."
                            else -> null
                        }
                        if (validation == null && (!register || termsAccepted))
                            submit(email, password, register, if (register) acceptedVersion else null)
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(16.dp)) {
                        Text(if (locked) "Đang xử lý…" else if (register) "Đăng ký" else "Đăng nhập")
                    }
                    TextButton(onClick = ::switchMode, enabled = !locked, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text(if (register) "Đã có tài khoản? Đăng nhập" else "Chưa có tài khoản? Đăng ký")
                    }
                }
            }
        }
    }
    if (register && showTerms) RegistrationTermsDialog(
        read = termsRead,
        onRead = { readVersion = REGISTRATION_TERMS_VERSION },
        onDismiss = { showTerms = false }
    )
}

@Composable
private fun RegistrationTermsDialog(read: Boolean, onRead: () -> Unit, onDismiss: () -> Unit) {
    val scroll = rememberScrollState()
    // Only decide after layout. A large display may already show the entire document.
    val atEnd by remember(scroll) {
        derivedStateOf { scroll.viewportSize > 0 && scroll.maxValue != Int.MAX_VALUE && scroll.value == scroll.maxValue }
    }
    LaunchedEffect(atEnd) { if (atEnd && !read) onRead() }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Điều khoản sử dụng SmartPay") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TermsContent()
            }
            LinearProgressIndicator(
                progress = {
                    if (read || atEnd) 1f else scroll.value.toFloat() / scroll.maxValue.coerceAtLeast(1)
                },
                modifier = Modifier.fillMaxWidth()
            )
            Text(if (read || atEnd) "Bạn đã xem hết điều khoản." else "Cuộn đến cuối để mở ô đồng ý.",
                style = MaterialTheme.typography.bodySmall, color = SmartPayPurple)
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Đóng") } })
}

@Composable
private fun TermsContent() {
    Text("Phiên bản ${REGISTRATION_TERMS_VERSION}", style = MaterialTheme.typography.labelLarge, color = SmartPayPurple)
    TermsSection("Sử dụng tài khoản",
        "SmartPay giúp bạn ghi thu chi và theo dõi ngân sách cá nhân. Hãy dùng email bạn quản lý và giữ bí mật mật khẩu.")
    TermsSection("Dữ liệu giao dịch",
        "SmartPay lưu giao dịch và ngân sách trên điện thoại, rồi đồng bộ với tài khoản của bạn qua Supabase khi có kết nối. Hãy đối chiếu các khoản còn thiếu hoặc chưa rõ với lịch sử ngân hàng trước khi xác nhận.")
    TermsSection("Thông báo ngân hàng",
        "Ghi tự động là tùy chọn. Khi bạn bật và cấp quyền trong Android, SmartPay đọc thông báo của các ứng dụng bạn chọn để nhận diện khoản thu hoặc chi. Nhật ký xử lý được lưu trên điện thoại. SmartPay bỏ qua mã OTP và không lưu nguyên văn thông báo. Bạn có thể tắt tính năng hoặc thu hồi quyền bất cứ lúc nào.")
    TermsSection("Hành vi vi phạm",
        "Không mạo danh người khác, truy cập tài khoản hoặc dữ liệu của họ khi chưa được phép, hoặc cố ý làm gián đoạn dịch vụ. Quản trị viên có thể tạm khóa tài khoản vi phạm.")
}

@Composable
private fun TermsSection(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(body, style = MaterialTheme.typography.bodyMedium)
    }
}
