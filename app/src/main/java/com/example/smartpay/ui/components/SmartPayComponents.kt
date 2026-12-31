package com.example.smartpay.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.smartpay.data.SpendingCategory
import com.example.smartpay.data.Transaction
import com.example.smartpay.data.MovementType
import com.example.smartpay.data.formatMoney
import com.example.smartpay.data.BudgetStatus
import com.example.smartpay.data.budgetStatus
import com.example.smartpay.ui.theme.SmartPayAmber
import com.example.smartpay.ui.theme.SmartPayExpense
import com.example.smartpay.ui.theme.SmartPayIncome
import com.example.smartpay.ui.theme.SmartPayMuted
import com.example.smartpay.ui.theme.SmartPayPurple
import com.example.smartpay.ui.theme.SmartPayPurpleInk
import com.example.smartpay.ui.theme.SmartPayPurpleSoft
import com.example.smartpay.ui.theme.SmartPaySurface
import com.example.smartpay.ui.theme.SmartPayWarningSurface
import com.example.smartpay.ui.theme.SmartPayWarningTrack
import com.example.smartpay.ui.theme.LocalAppearance
import java.time.format.DateTimeFormatter

fun SpendingCategory?.icon(): ImageVector = when (this) {
    SpendingCategory.FOOD -> SmartPayIcons.Coffee
    SpendingCategory.TRANSPORT -> SmartPayIcons.Car
    SpendingCategory.HOUSING -> SmartPayIcons.Home
    else -> SmartPayIcons.Bag
}

@Composable
fun SectionTitle(title: String, actionLabel: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (actionLabel != null) TextButton(onClick = onAction) {
            Text(actionLabel, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun SummaryCard(label: String, amount: Long, income: Boolean, modifier: Modifier = Modifier) {
    val dark = LocalAppearance.current.dark
    val accent = if (income) SmartPayIncome else SmartPayExpense
    Surface(modifier, shape = RoundedCornerShape(24.dp),
        color = if (dark) accent.copy(alpha = .15f) else accent,
        contentColor = if (dark) accent else Color.White) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(if (income) SmartPayIcons.Income else SmartPayIcons.Expense, null, Modifier.size(18.dp))
                Text(label, style = MaterialTheme.typography.bodySmall)
            }
            Text(formatMoney(amount), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun InsightCard(message: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SmartPayPurpleSoft, contentColor = SmartPayPurpleInk)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(SmartPayIcons.Sparkles, null, Modifier.size(20.dp))
                Text("Theo dõi ngân sách", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Xem gợi ý chi tiêu", style = MaterialTheme.typography.labelLarge)
                Icon(SmartPayIcons.Chevron, null, Modifier.size(16.dp))
            }
        }
    }
}

@Composable
fun TransactionRow(transaction: Transaction, onClick: () -> Unit, modifier: Modifier = Modifier, feesOnly: Boolean = false) {
    val bundledFee = feesOnly && transaction.type == MovementType.INTERNAL && transaction.transferFee > 0
    Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SmartPaySurface)) {
        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(42.dp).background(
                if (transaction.budgetCategory == SpendingCategory.FOOD) MaterialTheme.colorScheme.tertiaryContainer else SmartPayPurpleSoft,
                RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                Icon(when {
                    transaction.type == MovementType.INTERNAL -> SmartPayIcons.Transactions
                    transaction.isIncome -> SmartPayIcons.Income
                    else -> transaction.category.icon()
                }, null, Modifier.size(23.dp), tint = if (transaction.budgetCategory == SpendingCategory.FOOD) SmartPayAmber else SmartPayPurple)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(transaction.title, style = MaterialTheme.typography.titleMedium)
                Text(if (bundledFee) "Phí chuyển nội bộ" else transaction.displayType,
                    style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
            }
            Column(Modifier.weight(0.85f), horizontalAlignment = Alignment.End) {
                Text((if (transaction.isIncome) "+" else "−") + formatMoney(if (bundledFee) transaction.transferFee else transaction.amount),
                    color = if (!bundledFee && transaction.type == MovementType.INTERNAL) SmartPayPurpleInk else if (transaction.isIncome) SmartPayIncome else SmartPayExpense,
                    style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.End)
                Text(listOfNotNull(transaction.receiptTime, transaction.date.format(DateTimeFormatter.ofPattern("dd/MM"))).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = SmartPayMuted)
            }
        }
    }
}

@Composable
fun BudgetCard(category: SpendingCategory, spent: Long, limit: Long, onEdit: () -> Unit) {
    val status = budgetStatus(spent, limit)
    val warning = status in listOf(BudgetStatus.NEAR_LIMIT, BudgetStatus.EXHAUSTED, BudgetStatus.EXCEEDED)
    val accent = if (warning) SmartPayExpense else SmartPayPurple
    val percent = if (limit > 0) spent * 100 / limit else 0
    Surface(shape = RoundedCornerShape(20.dp), color = if (warning) SmartPayWarningSurface else SmartPaySurface) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(category.label, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.titleMedium)
                Text(if (limit > 0) "$percent%" else "Chưa đặt", color = accent,
                    style = MaterialTheme.typography.labelLarge)
            }
            Text(formatMoney(spent), style = MaterialTheme.typography.titleLarge)
            Text(if (limit > 0) "Hạn mức ${formatMoney(limit)}" else "Đặt hạn mức để bật cảnh báo", style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
            if (limit > 0) LinearProgressIndicator(
                progress = { (spent.toFloat() / limit).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp).clearAndSetSemantics {
                    contentDescription = "Đã dùng $percent phần trăm ngân sách ${category.label}"
                }, color = accent, trackColor = if (warning) SmartPayWarningTrack else SmartPayPurpleSoft
            )
            if (limit > 0) Text(when (status) {
                BudgetStatus.NEAR_LIMIT -> "Sắp hết · Còn ${formatMoney(limit - spent)}"
                BudgetStatus.EXHAUSTED -> "Đã dùng hết ngân sách"
                BudgetStatus.EXCEEDED -> "Vượt ${formatMoney(spent - limit)}"
                else -> "Còn ${formatMoney(limit - spent)}"
            }, style = MaterialTheme.typography.bodySmall, color = if (warning) SmartPayExpense else SmartPayMuted)
            TextButton(onClick = onEdit) { Text(if (limit > 0) "Sửa hạn mức" else "Đặt ngân sách") }
        }
    }
}

@Composable
fun EmptyTransactions(modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = SmartPaySurface) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Chưa có giao dịch", style = MaterialTheme.typography.titleMedium)
            Text("Bấm + để ghi khoản thu hoặc chi. Bạn cũng có thể bật ghi từ thông báo ngân hàng.", color = SmartPayMuted)
        }
    }
}
