package com.example.smartpay.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.smartpay.data.*
import com.example.smartpay.ui.theme.*

@Composable
internal fun TransferPairDialog(row: Transaction, history: List<Transaction>, state: WalletSaveState,
    onChange: (TransactionChange) -> Unit, onDismiss: () -> Unit) {
    val undo = row.transferId != null
    var input by rememberSaveable(row.id) { mutableStateOf("") }
    var selectedId by rememberSaveable(row.id, input) { mutableStateOf<Long?>(null) }
    val fee = input.toLongOrNull() ?: 0L
    val matches = remember(row, history, fee) {
        if (undo) emptyList() else history.filter { row.canPairWith(it, fee) }
            .sortedByDescending { it.date == row.date }
    }
    val selected = matches.firstOrNull { it.id == selectedId }
    AlertDialog(onDismissRequest = { if (!state.saving) onDismiss() },
        title = { Text(if (undo) "Hủy ghép giao dịch?" else "Ghép chuyển nội bộ") },
        text = {
            LazyColumn(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text(row.title, style = MaterialTheme.typography.titleMedium)
                    Text("${if (row.isIncome) "+" else "−"}${formatMoney(row.amount)} · ${row.datedLabel} · #${row.id}",
                        color = SmartPayPurpleInk)
                }
                if (undo) item {
                    Text("Hai giao dịch sẽ được tính lại vào thu và chi như trước khi ghép. Phí gộp sẽ trở lại trong khoản chi gốc.")
                } else {
                    item {
                        Text("Chỉ ghép khi cả hai tài khoản đều là của bạn. SmartPay giữ lịch sử hai bên và chỉ tính phí vào chi tiêu.",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    item {
                        AmountField(input, { input = it; selectedId = null }, "Phí gộp trong tiền chuyển (VND)",
                            enabled = !state.saving, supportingText = "Để trống khi miễn phí hoặc phí đã ghi riêng.")
                    }
                    item {
                        Text(if (row.isIncome) "Chọn khoản tiền đi" else "Chọn khoản tiền đến",
                            style = MaterialTheme.typography.titleSmall)
                    }
                    if (matches.isEmpty()) item {
                        Text("Chưa có khoản ngược chiều khớp số tiền và lệch tối đa một ngày. Nếu chỉ có một bên, chọn Sửa giao dịch → Khác.",
                            color = SmartPayMuted, style = MaterialTheme.typography.bodyMedium)
                    }
                    items(matches, key = { it.id }) { candidate ->
                        val checked = selectedId == candidate.id
                        Surface(shape = MaterialTheme.shapes.medium,
                            color = if (checked) SmartPayPurpleSoft else SmartPaySurface) {
                            Row(Modifier.fillMaxWidth().selectable(checked, enabled = !state.saving, role = Role.RadioButton,
                                onClick = { selectedId = candidate.id }).padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                RadioButton(checked, onClick = null)
                                Column(Modifier.weight(1f)) {
                                    Text(candidate.title)
                                    Text("${formatMoney(candidate.amount)} · ${candidate.datedLabel} · #${candidate.id}",
                                        style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
                                    if (candidate.source !in candidate.title) Text(candidate.source,
                                        style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
                                }
                            }
                        }
                    }
                }
                state.error?.let { message -> item { Text(message, color = SmartPayExpense) } }
            }
        },
        confirmButton = {
            Button(enabled = !state.saving && (undo || selected != null), onClick = {
                if (undo) onChange(TransactionChange.Unpair(row))
                else if (selected != null) onChange(TransactionChange.PairTransfer(row, selected, fee))
            }) { Text(if (undo) "Xác nhận hủy ghép" else "Xác nhận ghép") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !state.saving) { Text("Quay lại") } })
}
