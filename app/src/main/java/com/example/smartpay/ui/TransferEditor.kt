package com.example.smartpay.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import com.example.smartpay.data.*
import com.example.smartpay.ui.components.SmartPayIcons
import com.example.smartpay.ui.theme.*

@Composable
internal fun TransferEditor(advice: BudgetAdvice, state: WalletSaveState, onApply: (BudgetTransfer) -> Unit, modifier: Modifier) {
    var targetName by rememberSaveable { mutableStateOf(advice.categories.first().category.name) }
    val target = advice.categories.find { it.category.name == targetName } ?: advice.categories.first()
    val donors = advice.donorsFor(target.category)
    var sourceName by rememberSaveable(target.category.name) { mutableStateOf<String?>(null) }
    var goalText by rememberSaveable(target.category.name, target.limit) { mutableStateOf(advice.initialGoal(target).toString()) }
    val goal = goalText.toLongOrNull() ?: 0L
    val donor = if (sourceName == null) advice.suggestedDonor(target, goal) else donors.find { it.category.name == sourceName }
    val proposal = advice.proposal(target.category, donor?.category, goal)
    Column(modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Bạn chỉ thay đổi hạn mức giữa các mục. Tổng ngân sách và số dư ví giữ nguyên.",
            style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
        Text("Bạn cần chi thêm cho mục nào?", style = MaterialTheme.typography.titleMedium)
        CategoryChoice("Tăng cho", target, advice.categories, !state.saving) { targetName = it.category.name }
        Text(when {
            target.remaining < 0 -> "Đã vượt ${formatMoney(-target.remaining)}. Phần tăng sẽ bù khoản vượt trước."
            target.remaining == 0L -> "Mục này đã dùng hết hạn mức."
            advice.days == 1 -> "Hôm nay còn ${formatMoney(minOf(target.remaining, advice.remaining))} cho mục này."
            else -> "Hiện còn ${formatMoney(advice.dailyFor(target))}/ngày cho mục này."
        }, style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
        AmountField(goalText, { goalText = it }, if (advice.days == 1) "Mức muốn chi hôm nay (đ)" else "Mức muốn chi mỗi ngày (đ)",
            enabled = !state.saving, isError = goal > advice.dailyTotal,
            supportingText = if (advice.days > 1 && goal > 0 && goal <= advice.dailyTotal)
                "Trong ${advice.days} ngày, bạn cần ${formatMoney(goal * advice.days)} cho mục này." else null)
        when {
            goal <= 0 -> Text("Nhập số tiền lớn hơn 0 đ.", color = SmartPayMuted)
            goal > advice.dailyTotal -> Text("Mức này vượt ngân sách chung. Hãy chọn tối đa ${formatMoney(advice.dailyTotal)} mỗi ngày.", color = SmartPayExpense)
            goal <= advice.dailyFor(target) -> Text("Hạn mức hiện tại đã đủ cho mức chi bạn chọn.", color = SmartPayIncome)
            donors.isEmpty() -> Text("Không có mục nào khác còn dư trên 10% hạn mức để giảm.", color = SmartPayMuted)
            else -> {
                Text("Bạn có thể giảm mục nào?", style = MaterialTheme.typography.titleMedium)
                CategoryChoice("Giảm từ", donor, donors, !state.saving) { sourceName = it.category.name }
                if (proposal != null) {
                    TransferPreview(proposal, advice)
                    Button(enabled = !state.saving, onClick = { onApply(proposal) }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (state.saving) "Đang lưu…" else "Áp dụng")
                    }
                } else if (donor == null) Text("Chọn mục bạn có thể chi ít hơn để xem kết quả.", color = SmartPayMuted)
                else Text("Mục này đã đạt hạn mức tối đa.", color = SmartPayMuted)
            }
        }
        state.error?.let { Text(it, color = SmartPayExpense) }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun TransferPreview(change: BudgetTransfer, advice: BudgetAdvice) {
    val added = change.to.remaining + change.amount
    val left = change.from.remaining - change.amount
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        color = SmartPayPurpleSoft, contentColor = SmartPayPurpleInk) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Hạn mức sau khi áp dụng", style = MaterialTheme.typography.titleMedium)
            LimitChange(change.to, change.amount)
            LimitChange(change.from, -change.amount)
            HorizontalDivider(color = SmartPayPurpleInk.copy(alpha = .2f))
            Text(when {
                added < 0 -> "${change.to.category.label} vẫn vượt ${formatMoney(-added)}."
                added == 0L -> "Vừa đủ bù phần đã vượt của ${change.to.category.label}."
                else -> "${change.to.category.label} còn ${formatMoney(advice.daily(added))}/ngày."
            }, style = MaterialTheme.typography.bodyMedium)
            if (added >= 0 && advice.daily(added) < change.dailyGoal) {
                Text("Chỉ đủ bù một phần mức chi bạn muốn.", style = MaterialTheme.typography.bodyMedium)
            }
            Text(when {
                change.from.limit == change.amount -> "${change.from.category.label} sẽ hết hạn mức và không còn trong danh sách phân loại."
                left == 0L -> "${change.from.category.label} sẽ dùng hết ngân sách."
                else -> "${change.from.category.label} còn ${formatMoney(left)} đến cuối tháng."
            }, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun LimitChange(row: CategorySummary, delta: Long) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(row.category.label, Modifier.padding(end = 8.dp), style = MaterialTheme.typography.labelLarge)
        Text((if (delta > 0) "+" else "−") + formatMoney(kotlin.math.abs(delta)), style = MaterialTheme.typography.titleMedium)
    }
    Text("${formatMoney(row.limit)} → ${formatMoney(row.limit + delta)}", style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun CategoryChoice(label: String, value: CategorySummary?, choices: List<CategorySummary>,
    enabled: Boolean, onSelect: (CategorySummary) -> Unit) {
    var expanded by remember(choices) { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
                Text(value?.category?.label ?: "Chọn danh mục", Modifier.weight(1f).padding(horizontal = 10.dp),
                    style = MaterialTheme.typography.titleMedium)
                Icon(SmartPayIcons.Chevron, null, Modifier.size(18.dp).rotate(90f))
            }
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            choices.forEach { row ->
                DropdownMenuItem(text = {
                    Column {
                        Text(row.category.label)
                        Text(if (row.remaining < 0) "Vượt ${formatMoney(-row.remaining)}" else "Còn ${formatMoney(row.remaining)}",
                            style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
                    }
                }, onClick = { expanded = false; onSelect(row) })
            }
        }
    }
}
