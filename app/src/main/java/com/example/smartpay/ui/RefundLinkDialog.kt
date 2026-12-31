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
internal fun RefundLinkDialog(refund: Transaction, history: List<Transaction>, categories: List<SpendingCategory>,
    state: WalletSaveState, onChange: (TransactionChange) -> Unit, onDismiss: () -> Unit) {
    val original = remember(refund.id) { refund }
    val unlink = original.refundForId != null
    val matches = remember(original, history, categories) {
        if (unlink) emptyList() else history.refundCandidates(original, categories)
    }
    var selectedId by rememberSaveable(original.id) { mutableStateOf<Long?>(null) }
    val selected = matches.find { it.id == selectedId }
    val changed = original != refund
    AlertDialog(onDismissRequest = { if (!state.saving) onDismiss() },
        title = { Text(if (unlink) "Bỏ liên kết khoản hoàn?" else "Chọn khoản chi gốc") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Hoàn ${formatMoney(original.amount)} · ${original.datedLabel}", color = SmartPayPurpleInk)
                if (unlink) {
                    Text("Khoản hoàn sẽ trở lại danh sách cần phân loại. Số dư ví và tổng chi vẫn giữ nguyên.")
                } else if (matches.isEmpty()) {
                    Text("Chưa có khoản chi phù hợp. Hãy kiểm tra ngày mua, số tiền còn có thể hoàn và danh mục đã xác nhận trong ngân sách tháng nhận hoàn.")
                } else {
                    Text("Chọn đúng khoản đã mua. Tiền hoàn sẽ giảm chi cùng danh mục trong tháng nhận hoàn.",
                        style = MaterialTheme.typography.bodyMedium)
                    LazyColumn(Modifier.weight(1f, fill = false).selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(matches, key = { it.id }) { purchase ->
                            val checked = selectedId == purchase.id
                            Surface(shape = MaterialTheme.shapes.medium, color = if (checked) SmartPayPurpleSoft else SmartPaySurface) {
                                Row(Modifier.fillMaxWidth().selectable(checked, enabled = !state.saving,
                                    role = Role.RadioButton, onClick = { selectedId = purchase.id }).padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    RadioButton(checked, onClick = null)
                                    Column(Modifier.weight(1f)) {
                                        Text(purchase.title)
                                        Text("${formatMoney(purchase.amount)} · ${purchase.category?.label}", color = SmartPayPurpleInk)
                                        Text("${purchase.datedLabel} · #${purchase.id}", style = MaterialTheme.typography.bodySmall,
                                            color = SmartPayMuted)
                                    }
                                }
                            }
                        }
                    }
                }
                if (changed) Text("Giao dịch đã thay đổi. Hãy mở lại để kiểm tra.", color = SmartPayExpense)
                else state.error?.let { Text(it, color = SmartPayExpense) }
            }
        },
        confirmButton = {
            if (unlink || matches.isNotEmpty()) Button(enabled = !state.saving && !changed && (unlink || selected != null),
                onClick = { onChange(TransactionChange.LinkRefund(original, selected)) }) {
                Text(if (unlink) "Xác nhận bỏ liên kết" else "Liên kết")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !state.saving) { Text("Quay lại") } })
}
