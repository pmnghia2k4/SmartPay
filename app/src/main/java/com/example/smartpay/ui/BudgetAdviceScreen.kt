package com.example.smartpay.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.smartpay.data.*
import com.example.smartpay.ui.components.SmartPayIcons
import com.example.smartpay.ui.components.icon
import com.example.smartpay.ui.theme.*

internal fun BudgetAdvice.homeMessage(forecast: SpendingForecast?): String {
    if (categories.isEmpty()) return "Đặt ngân sách tháng này để biết mỗi ngày bạn có thể chi bao nhiêu."
    if (remaining < 0) return "Bạn đã vượt ngân sách tháng ${formatMoney(-remaining)}. Xem lại các khoản chi và điều chỉnh kế hoạch."
    if (remaining == 0L) return "Bạn đã dùng hết ngân sách tháng này. Hãy xem lại kế hoạch trước khi chi thêm."
    if (days == 1) return "Hôm nay là ngày cuối tháng. Ngân sách còn ${formatMoney(remaining)}."
    val reserved = forecast?.upcoming ?: 0L
    if (reserved > 0) {
        val forOther = daily(remaining - reserved)
        return if (forOther > 0) "Nếu dành ${formatMoney(reserved)} cho các khoản hằng tháng, bạn còn khoảng ${formatMoney(forOther)}/ngày cho các khoản khác."
        else "Các khoản hằng tháng sắp tới có thể dùng hết ngân sách còn lại."
    }
    if (dailyTotal == 0L) return "Bạn còn ${formatMoney(remaining)} cho $days ngày cuối tháng."
    val note = when {
        priority != null -> " " + priority.attentionText()
        (forecast?.overBy ?: 0L) > 0 -> " Nếu giữ mức chi hiện tại, bạn có thể vượt ngân sách."
        else -> ""
    }
    return "Để vừa ngân sách, hãy giữ mức chi khoảng ${formatMoney(dailyTotal)}/ngày.$note"
}

private fun CategorySummary.attentionText() = when {
    remaining < 0 -> "${category.label} đã vượt ${formatMoney(-remaining)}."
    remaining == 0L -> "${category.label} đã hết ngân sách."
    else -> "${category.label} chỉ còn ${formatMoney(remaining)}."
}

@Composable
internal fun BudgetAdviceScreen(advice: BudgetAdvice, provisionalCount: Int, state: WalletSaveState,
    forecast: SpendingForecast?, history: List<Transaction>, unusual: List<UnusualExpense>,
    onOpenTransaction: (Long) -> Unit, onBack: () -> Unit, onPlan: () -> Unit,
    onReview: () -> Unit, onApply: (BudgetTransfer) -> Unit) {
    val summary = advice.summary
    val listState = rememberLazyListState()
    var editing by rememberSaveable(advice.today.toString()) { mutableStateOf(false) }
    val showEditor = editing && advice.canRedistribute
    val leave = { if (!state.saving) { if (showEditor) editing = false else onBack() } }
    BackHandler { leave() }
    Scaffold(topBar = {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = leave, enabled = !state.saving) {
                Icon(SmartPayIcons.Chevron, "Quay lại", Modifier.rotate(180f).size(22.dp))
            }
            Text(if (showEditor) "Chia lại ngân sách" else "Gợi ý chi tiêu",
                style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (!showEditor && advice.categories.isNotEmpty() && advice.remaining > 0) {
                TextButton(onClick = onPlan) { Text("Sửa kế hoạch") }
            }
        }
    }) { padding ->
        val content = Modifier.fillMaxSize().padding(padding)
        if (showEditor) {
            TransferEditor(advice, state, onApply, content)
        } else LazyColumn(content, state = listState, contentPadding = PaddingValues(start = 20.dp, end = 20.dp,
            top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { DailyAllowance(advice, forecast?.upcoming ?: 0L, onPlan) }
            if (unusual.isNotEmpty()) item { UnusualExpenseCard(unusual, onOpenTransaction) }
            if (advice.priority != null && advice.remaining > 0) item {
                if (advice.priority.review > 0) {
                    Surface(shape = RoundedCornerShape(18.dp), color = SmartPayWarningSurface, contentColor = SmartPayInk) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text("${advice.priority.category.label} có ${advice.priority.review} khoản chờ xác nhận. Kiểm tra danh mục trước khi chia lại ngân sách.")
                            TextButton(onClick = onReview) { Text("Kiểm tra danh mục") }
                        }
                    }
                } else AttentionCard(advice, advice.priority, onPlan) { editing = true }
            }
            if (forecast != null) {
                item { ForecastCard(forecast) }
                if (forecast.bills.isNotEmpty()) item { BillCard(forecast) }
            }
            if (provisionalCount > 0 || summary.uncategorized > 0 || summary.unassignedRefunds > 0 || summary.review > 0) item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (provisionalCount > 0) Text("Đã tính cả $provisionalCount khoản chi tạm tính.",
                        style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
                    if (summary.uncategorized > 0) Text("Tổng chi đã gồm ${formatMoney(summary.uncategorized)} chưa phân loại.",
                        style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
                    if (summary.unassignedRefunds > 0) Text("Đã trừ ${formatMoney(summary.unassignedRefunds)} tiền hoàn khỏi tổng chi. Chọn danh mục để cập nhật từng ngân sách.",
                        style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
                    if (summary.review > 0 && advice.categories.isNotEmpty()) {
                        TextButton(onClick = onReview) { Text("Phân loại ${summary.review} giao dịch") }
                    }
                }
            }
            if (advice.categories.isNotEmpty()) {
                item {
                    Text("Ngân sách từng mục", style = MaterialTheme.typography.titleLarge)
                    if (advice.dailyTotal > 0 && advice.categories.sumOf { it.remaining.coerceAtLeast(0) } > advice.remaining) {
                        Text("Tổng chi của tất cả các mục nên giữ trong ${formatMoney(advice.dailyTotal)}/ngày.",
                            modifier = Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
                    }
                    if (advice.priority == null && advice.canRedistribute) {
                        OutlinedButton(onClick = { editing = true }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                            Text("Chia lại ngân sách")
                        }
                    }
                }
                items(advice.categories, key = { it.category.name }) { row -> CategoryAllowance(row, advice) }
            }
            if (state.error != null) item { Text(state.error, color = SmartPayExpense) }
            item { LearningNote(history) }
        }
    }
}

@Composable
private fun DailyAllowance(advice: BudgetAdvice, reserved: Long, onPlan: () -> Unit) {
    val noPlan = advice.categories.isEmpty()
    val depleted = !noPlan && advice.remaining <= 0
    val accent = if (depleted) SmartPayExpense else SmartPayPurpleInk
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
        color = if (depleted) SmartPayWarningSurface else SmartPayPurpleSoft, contentColor = accent) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(SmartPayIcons.Calendar, null, Modifier.size(19.dp))
                Text(when {
                    noPlan || depleted -> "Ngân sách tháng ${advice.today.monthValue}"
                    reserved > 0 -> "Mức chi mỗi ngày cho các khoản khác"
                    advice.days == 1 -> "Còn lại cho hôm nay"
                    advice.dailyTotal == 0L -> "Còn lại đến cuối tháng"
                    else -> "Để không vượt ngân sách tháng ${advice.today.monthValue}"
                }, style = MaterialTheme.typography.titleMedium)
            }
            when {
                noPlan -> {
                    Text("Bạn muốn chi bao nhiêu trong tháng này?", style = MaterialTheme.typography.headlineSmall)
                    Text("Đặt hạn mức cho các mục bạn cần. SmartPay sẽ tính mức chi mỗi ngày.")
                }
                depleted -> {
                    Text(if (advice.remaining == 0L) "Đã dùng hết ngân sách" else "Đã vượt ${formatMoney(-advice.remaining)}",
                        style = MaterialTheme.typography.headlineSmall)
                    Text("Bạn đã chi ${formatMoney(advice.summary.expense)} trên hạn mức ${formatMoney(advice.summary.budgetLimit)}.",
                        style = MaterialTheme.typography.bodyMedium)
                }
                reserved > 0 -> {
                    val available = advice.remaining - reserved
                    Text("${formatMoney(advice.daily(available))}/ngày", style = MaterialTheme.typography.headlineMedium)
                    Text("Ngân sách còn ${formatMoney(advice.remaining)}. Nếu dành ${formatMoney(reserved)} cho các khoản hằng tháng, " +
                        when {
                            available < 0 -> "bạn có thể thiếu ${formatMoney(-available)}."
                            available == 0L -> "bạn sẽ dùng hết phần còn lại."
                            else -> "bạn còn ${formatMoney(available)} cho ${advice.days} ngày, tính cả hôm nay."
                        }, style = MaterialTheme.typography.bodyMedium)
                }
                else -> {
                    val dayAmount = advice.days > 1 && advice.dailyTotal > 0
                    BasicText(if (dayAmount) "${formatMoney(advice.dailyTotal)}/ngày" else formatMoney(advice.remaining),
                        modifier = Modifier.fillMaxWidth(), maxLines = 1, softWrap = false,
                        style = MaterialTheme.typography.headlineLarge.copy(color = accent, lineHeight = TextUnit.Unspecified),
                        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 34.sp))
                    Text(when {
                        advice.days == 1 -> "Hôm nay là ngày cuối cùng của tháng."
                        !dayAmount -> "Còn ${advice.days} ngày, tính cả hôm nay."
                        else -> "Chia đều ${formatMoney(advice.remaining)} còn lại cho ${advice.days} ngày, tính cả hôm nay."
                    }, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (noPlan || depleted) Button(onClick = onPlan, modifier = Modifier.fillMaxWidth()) {
                Text(if (noPlan) "Lập kế hoạch tháng này" else "Sửa kế hoạch")
            }
        }
    }
}

@Composable
private fun AttentionCard(advice: BudgetAdvice, target: CategorySummary, onPlan: () -> Unit, onEdit: () -> Unit) {
    val donor = advice.suggestedDonor(target, advice.initialGoal(target))
    val canMove = advice.canRedistribute && advice.donorsFor(target.category).isNotEmpty()
    Surface(shape = RoundedCornerShape(18.dp), color = SmartPaySurface, contentColor = SmartPayInk,
        border = BorderStroke(1.dp, SmartPayOutline)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = CircleShape, color = SmartPayWarningSurface) {
                    Icon(target.category.icon(), null, Modifier.padding(9.dp).size(20.dp), tint = SmartPayExpense)
                }
                Text(target.attentionText(), style = MaterialTheme.typography.titleMedium)
            }
            Text(when {
                donor != null && canMove -> "Bạn có thể giảm hạn mức ${donor.category.label} để tăng cho ${target.category.label}."
                canMove -> "Bạn có thể giảm hạn mức của một mục khác để dành thêm cho mục này."
                else -> "Nếu còn cần chi cho mục này, hãy xem lại hạn mức trong kế hoạch."
            }, style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
            Button(onClick = if (canMove) onEdit else onPlan, modifier = Modifier.fillMaxWidth()) {
                Text(if (canMove) "Chia lại ngân sách" else "Xem lại hạn mức")
            }
        }
    }
}

@Composable
private fun CategoryAllowance(row: CategorySummary, advice: BudgetAdvice) {
    val warning = budgetStatus(row.spent, row.limit) != BudgetStatus.NORMAL
    val accent = if (warning) SmartPayExpense else SmartPayPurpleInk
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = SmartPaySurface, contentColor = SmartPayInk) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(row.category.label, Modifier.padding(end = 10.dp), style = MaterialTheme.typography.titleMedium)
                Text(when {
                    row.remaining < 0 -> "Vượt ${formatMoney(-row.remaining)}"
                    row.remaining == 0L -> "Đã hết"
                    else -> "Còn ${formatMoney(row.remaining)}"
                }, color = accent, style = MaterialTheme.typography.titleMedium)
            }
            LinearProgressIndicator(progress = { (row.spent.toFloat() / row.limit).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp).clearAndSetSemantics {},
                color = if (warning) SmartPayExpense else SmartPayPurple,
                trackColor = if (warning) SmartPayWarningTrack else SmartPayPurpleSoft)
            Text("Đã chi ${formatMoney(row.spent)} trên ${formatMoney(row.limit)}", color = SmartPayMuted,
                style = MaterialTheme.typography.bodySmall)
            if (advice.dailyFor(row) > 0 && advice.days > 1) {
                Text("Tính riêng mục này, khoảng ${formatMoney(advice.dailyFor(row))}/ngày.",
                    color = SmartPayMuted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
