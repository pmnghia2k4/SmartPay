package com.example.smartpay.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.unit.sp
import com.example.smartpay.ui.components.SmartPayIcons
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.smartpay.data.monthLabel
import com.example.smartpay.data.inMonth
import com.example.smartpay.data.SpendingCategory
import com.example.smartpay.data.Transaction
import com.example.smartpay.data.ProvisionalTransaction
import com.example.smartpay.data.transactionsForTotals
import com.example.smartpay.data.expenseTotal
import com.example.smartpay.data.formatMoney
import com.example.smartpay.data.incomeTotal
import com.example.smartpay.data.newestFirst
import com.example.smartpay.data.spentIn
import com.example.smartpay.ui.components.EmptyTransactions
import com.example.smartpay.ui.components.InsightCard
import com.example.smartpay.ui.components.SectionTitle
import com.example.smartpay.ui.components.SummaryCard
import com.example.smartpay.ui.components.TransactionRow
import com.example.smartpay.ui.theme.SmartPayCream
import com.example.smartpay.ui.theme.SmartPayMuted
import com.example.smartpay.ui.theme.SmartPayPurple
import com.example.smartpay.ui.theme.SmartPayPurpleSoft
import com.example.smartpay.ui.theme.SmartPayTheme
import java.time.LocalDate

@Composable
fun HomeScreen(
    transactions: List<Transaction>, onShowAll: () -> Unit,
    onShowInsight: () -> Unit, onSelectTransaction: (Transaction) -> Unit,
    modifier: Modifier = Modifier,
    today: LocalDate = LocalDate.now(),
    insight: String = "Đặt ngân sách của bạn để theo dõi chi tiêu.",
    loopContent: (@Composable () -> Unit)? = null,
    provisionalTransactions: List<ProvisionalTransaction> = emptyList(),
    onCheckImports: () -> Unit = {},
    balance: Long = transactions.incomeTotal() - transactions.expenseTotal(),
    balanceHidden: Boolean = false,
    estimatedBalance: Boolean = false,
    onToggleBalance: () -> Unit = {},
    onAdjustBalance: () -> Unit = {},
    onGuestAction: (() -> Unit)? = null
) {
    val totals = transactionsForTotals(transactions, provisionalTransactions)
    val monthly = totals.inMonth(today)
    val provisionalCount = provisionalTransactions.count { it.date.year == today.year && it.date.month == today.month }
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(SmartPayCream, MaterialTheme.colorScheme.background)))
                .padding(start = 20.dp, end = 20.dp, top = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                WalletBalanceCard(balance, balanceHidden, estimatedBalance, onToggleBalance, onAdjustBalance,
                    guest = onGuestAction != null, modifier = Modifier.guestAction(onGuestAction))
                Spacer(Modifier.height(16.dp))
                Row(Modifier.guestAction(onGuestAction), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(SmartPayIcons.Calendar, null, Modifier.size(19.dp))
                    Text(monthLabel(today), style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(4.dp))
                Text("Thu trừ chi", style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
                Text(formatMoney(monthly.incomeTotal() - monthly.expenseTotal()),
                    modifier = Modifier.fillMaxWidth().guestAction(onGuestAction).padding(vertical = 2.dp),
                    style = MaterialTheme.typography.headlineSmall, fontSize = 26.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SummaryCard("Thu nhập", monthly.incomeTotal(), true, Modifier.weight(1f).guestAction(onGuestAction))
                    SummaryCard("Chi tiêu", monthly.expenseTotal(), false, Modifier.weight(1f).guestAction(onGuestAction))
                }
                if (provisionalCount > 0) TextButton(onClick = onCheckImports) { Text("Đã gồm $provisionalCount khoản tạm tính") }
            }
        }
        loopContent?.let { content -> item { content() } }
        item {
            Column(Modifier.padding(horizontal = 20.dp).guestAction(onGuestAction), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionTitle("Chi tiêu 7 ngày")
                SpendingChart(totals, today)
            }
        }
        item { InsightCard(insight, onShowInsight, Modifier.padding(horizontal = 20.dp)) }
        item {
            Box(Modifier.padding(horizontal = 20.dp)) {
                SectionTitle("Giao dịch gần đây", "Xem tất cả", onShowAll)
            }
        }
        items(transactions.newestFirst().take(3), key = { it.id }) { transaction ->
            TransactionRow(transaction, { onSelectTransaction(transaction) }, Modifier.padding(horizontal = 20.dp))
        }
        if (transactions.isEmpty()) item { EmptyTransactions(Modifier.padding(horizontal = 20.dp).guestAction(onGuestAction)) }
    }
}

private fun Modifier.guestAction(action: (() -> Unit)?): Modifier =
    if (action == null) this else clickable(onClickLabel = "Đăng nhập", onClick = action)

@Composable
private fun SpendingChart(transactions: List<Transaction>, today: LocalDate) {
    val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val amounts = days.map { day -> transactions.filter { it.date == day }.expenseTotal() }
    val maximum = amounts.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val barHeight = if (height < 850.dp) 64f else 90f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Đơn vị: nghìn đồng", style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = days.zip(amounts).joinToString("; ") { (day, amount) ->
                "Ngày ${day.dayOfMonth}: ${formatMoney(amount)}"
            }
        }, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            days.forEachIndexed { index, day ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().height((barHeight + 26).dp), contentAlignment = Alignment.BottomCenter) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("${amounts[index] / 1_000}", style = MaterialTheme.typography.labelSmall, color = SmartPayMuted)
                            Box(Modifier.width(22.dp).height((amounts[index].toFloat() / maximum * barHeight).coerceAtLeast(2f).dp)
                                .background(if (index == days.lastIndex) SmartPayPurple else SmartPayPurpleSoft,
                                    RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("${day.dayOfMonth}/${day.monthValue}", style = MaterialTheme.typography.labelSmall, color = SmartPayMuted)
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun HomeScreenPreview() {
    SmartPayTheme { HomeScreen(emptyList(), {}, {}, {}) }
}
