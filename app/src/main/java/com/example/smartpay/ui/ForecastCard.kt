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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ForecastCard(forecast: SpendingForecast) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val total = forecast.projected
    val gap = forecast.overBy
    val ended = forecast.remainingDays == 0
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = SmartPaySurface, contentColor = SmartPayInk) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp,
            bottom = if (total == null || ended) 16.dp else 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(SmartPayIcons.Sparkles, null, Modifier.size(20.dp), tint = SmartPayPurple)
                Text(if (ended) "Đã chi trong tháng" else "Dự báo cuối tháng", style = MaterialTheme.typography.titleMedium)
            }
            if (total == null) {
                val missing = 3 - forecast.spendingDays
                Text("Cần thêm $missing ngày có chi tiêu để ước tính tổng chi cuối tháng.",
                    style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
                return@Column
            }
            if (!ended) Text("Tổng chi nếu bạn giữ mức chi hiện tại",
                style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
            Text(formatMoney(total), style = MaterialTheme.typography.titleLarge)
            if (ended) return@Column
            val warning = when {
                gap == null -> null
                forecast.spent > forecast.limit -> "Cuối tháng, bạn có thể vượt ngân sách khoảng ${formatMoney(gap)}."
                gap > 0 && forecast.overDate != null -> "Có thể vượt hạn mức từ ngày ${forecast.overDate.dayOfMonth}, cuối tháng vượt khoảng ${formatMoney(gap)}."
                gap > 0 -> "Có thể vượt ngân sách khoảng ${formatMoney(gap)}."
                gap == 0L -> "Vừa đủ ngân sách tháng này."
                else -> "Dự kiến còn dư ${formatMoney(-gap)} trong ngân sách."
            }
            if (warning != null) Text(warning, style = MaterialTheme.typography.bodyMedium,
                color = if (gap != null && gap > 0) SmartPayExpense else SmartPayIncome)
            if (forecast.upcoming > 0) Text("Đã gồm ${formatMoney(forecast.upcoming)} dự kiến cho các khoản hằng tháng.",
                style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
            if (forecast.cautious) Text("Ước tính sơ bộ vì lịch sử chi tiêu còn ít.",
                style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
            TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(0.dp)) {
                Text(if (expanded) "Thu gọn" else "Cách tính dự báo")
            }
            if (expanded) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ForecastAmount("Đã chi tháng này", forecast.spent, Modifier.weight(1f))
                    ForecastAmount("Ước chi thêm", requireNotNull(forecast.expectedExtra), Modifier.weight(1f))
                }
                val method = if (forecast.method == ForecastMethod.WEEKDAY)
                    "SmartPay tính riêng từng thứ trong tuần để phản ánh thói quen chi tiêu của bạn."
                else "SmartPay dùng mức chi trung bình mỗi ngày, ưu tiên các ngày gần đây."
                Text("Có chi tiêu trong ${forecast.spendingDays}/${forecast.observedDays} ngày theo dõi. $method",
                    style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
                if (forecast.bills.isNotEmpty()) Text(
                    "SmartPay tách các khoản hằng tháng khỏi mức chi thường ngày. Khoản đã trả chỉ tính vào thực chi, khoản sắp đến hạn chỉ tính một lần.",
                    style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
                Text("Tổng dự báo gồm số đã chi và số ước chi trong ${forecast.remainingDays} ngày từ ngày mai. " +
                    "Ngày thiếu giao dịch được tính là 0 đ. Một khoản chi lớn có thể làm dự báo tăng.",
                    modifier = Modifier.padding(bottom = 12.dp), color = SmartPayMuted, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ForecastAmount(label: String, amount: Long, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = SmartPayMuted, style = MaterialTheme.typography.bodySmall)
        Text(formatMoney(amount), style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
internal fun LearningNote(history: List<Transaction>) {
    val count by produceState<Int?>(null, history) {
        value = withContext(Dispatchers.Default) { PersonalCategories(history).exampleCount }
    }
    val examples = count ?: return
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("Gợi ý danh mục cá nhân", style = MaterialTheme.typography.titleMedium)
        Text(if (examples == 0) "Khi bạn chọn danh mục cho khoản chi có mô tả cụ thể, SmartPay sẽ học để gợi ý cho lần sau."
            else "SmartPay đang dùng $examples khoản chi đã xác nhận trong ví này. Sửa danh mục hoặc xóa giao dịch sẽ cập nhật các gợi ý tiếp theo.",
            style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
    }
}
