package com.example.smartpay.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.smartpay.data.BudgetStatus
import com.example.smartpay.data.MonthSummary
import com.example.smartpay.data.budgetStatus
import com.example.smartpay.data.formatMoney
import com.example.smartpay.ui.components.SmartPayIcons
import com.example.smartpay.ui.theme.*

@Composable
internal fun MonthlyBudgetSummary(summary: MonthSummary, onAdvice: () -> Unit) {
    val limit = summary.budgetLimit
    val remaining = summary.budgetRemaining
    val status = budgetStatus(summary.expense, limit)
    val warning = status == BudgetStatus.NEAR_LIMIT || status == BudgetStatus.EXHAUSTED || status == BudgetStatus.EXCEEDED
    val accent = if (warning) SmartPayExpense else SmartPayPurpleInk
    val background = if (warning) SmartPayExpense.copy(alpha = .055f) else SmartPayPurpleSoft.copy(alpha = .66f)
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = background,
        border = BorderStroke(1.dp, accent.copy(.14f))) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(SmartPayIcons.Budget, null, Modifier.size(21.dp), tint = accent)
                    Text("Đã chi tháng này", style = MaterialTheme.typography.titleMedium)
                }
                BasicText(formatMoney(summary.expense), modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.headlineLarge.copy(color = accent, lineHeight = TextUnit.Unspecified),
                    autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 34.sp),
                    maxLines = 1, softWrap = false)
            }
            if (limit > 0) {
                LinearProgressIndicator(
                    progress = { (summary.expense.toFloat() / limit).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(7.dp),
                    color = if (warning) SmartPayExpense else SmartPayPurple,
                    trackColor = accent.copy(alpha = .12f))
                BudgetDetail(if (remaining < 0) "Vượt ngân sách tháng" else "Ngân sách còn lại",
                    kotlin.math.abs(remaining), warning)
            } else {
                Text("Đặt hạn mức để theo dõi tiến độ chi tiêu.", style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
            }
            BudgetDetail("Tổng hạn mức", limit)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Cảnh báo từ 90% hạn mức", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
        TextButton(onClick = onAdvice) {
            Icon(SmartPayIcons.Sparkles, null, Modifier.size(18.dp))
            Text("Gợi ý chi tiêu", Modifier.padding(start = 5.dp))
        }
    }
}

@Composable
private fun BudgetDetail(label: String, amount: Long, warning: Boolean = false) {
    FlowRow(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, modifier = Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium,
            color = if (warning) SmartPayExpense else SmartPayMuted)
        Text(formatMoney(amount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            color = if (warning) SmartPayExpense else SmartPayInk)
    }
}
