package com.example.smartpay.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.smartpay.data.*
import com.example.smartpay.ui.components.SmartPayIcons
import com.example.smartpay.ui.theme.*

internal fun ExpenseSuggestion.explanation(): String = when (basis) {
    SuggestionBasis.HISTORY -> "Dựa trên $examples khoản chi tương tự bạn đã xác nhận."
    SuggestionBasis.BUDGET_NAME -> "Mô tả có tên ngân sách “${category.label}” của tháng giao dịch."
    SuggestionBasis.PURPOSE -> "Mục đích chi khớp với ngân sách “${category.label}” của tháng giao dịch."
    SuggestionBasis.KEYWORD -> evidence?.let { "Cụm từ “$it” thường thuộc mục ${category.label}." }
        ?: "Từ khóa trong mô tả khớp với mục ${category.label}."
    SuggestionBasis.MODEL -> evidence?.let { "AI nhận thấy từ “$it” trong mô tả nghiêng về mục ${category.label}." }
        ?: "AI nhận thấy mô tả này giống các ví dụ thuộc mục ${category.label}."
}

@Composable
internal fun BillCard(forecast: SpendingForecast) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = SmartPaySurface, contentColor = SmartPayInk) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(SmartPayIcons.Calendar, null, Modifier.size(20.dp), tint = SmartPayPurple)
                Text("Khoản chi hằng tháng", style = MaterialTheme.typography.titleMedium)
            }
            if (forecast.upcoming > 0L) {
                Text("Dự kiến chi thêm ${formatMoney(forecast.upcoming)}", style = MaterialTheme.typography.titleSmall)
            }
            val bills = forecast.bills
            for (bill in if (expanded) bills else bills.take(2)) {
                HorizontalDivider(color = SmartPayOutline)
                Text(bill.label, style = MaterialTheme.typography.titleSmall)
                Text((if (bill.paid) "Đã chi" else "Dự kiến") + " ngày ${bill.date.dayOfMonth} · ${formatMoney(bill.amount)}",
                    color = if (bill.paid) SmartPayMuted else SmartPayPurpleInk,
                    style = MaterialTheme.typography.bodyMedium)
            }
            if (bills.size > 2) TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Thu gọn" else "Xem cả ${bills.size} khoản")
            }
            Text("Dựa trên 3 tháng liên tiếp có khoản chi tương tự. SmartPay chỉ trừ tiền trong ví khi ghi nhận giao dịch.",
                color = SmartPayMuted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun UnusualExpenseCard(findings: List<UnusualExpense>, onOpen: (Long) -> Unit) {
    if (findings.isEmpty()) return
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = SmartPayWarningSurface, contentColor = SmartPayInk) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Khoản chi cao hơn thường lệ", style = MaterialTheme.typography.titleMedium)
            for (finding in findings) {
                val row = finding.row
                Text("${row.title} · ${formatMoney(row.amount)}", style = MaterialTheme.typography.titleSmall)
                Text("Ngày ${row.date.dayOfMonth} · ${row.category?.label}. Mức thường chi là ${formatMoney(finding.usual)} mỗi lần, dựa trên ${finding.samples} khoản trước đó.",
                    style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { onOpen(row.id) }, contentPadding = PaddingValues(0.dp)) {
                    Text("Kiểm tra giao dịch")
                }
            }
        }
    }
}
