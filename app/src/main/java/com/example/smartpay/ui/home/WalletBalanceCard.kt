package com.example.smartpay.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.smartpay.data.formatMoney
import com.example.smartpay.ui.components.SmartPayIcons

@Composable
internal fun WalletBalanceCard(amount: Long, hidden: Boolean, estimated: Boolean, onToggle: () -> Unit, onAdjust: () -> Unit,
    modifier: Modifier = Modifier, guest: Boolean = false) {
    val shape = RoundedCornerShape(24.dp)
    val colors = when {
        guest || hidden || amount > 0 -> listOf(Color(0xFF440693), Color(0xFF6807D8), Color(0xFF922EFF))
        amount < 0 -> listOf(Color(0xFF850E32), Color(0xFFBC163D), Color(0xFFE42C50))
        else -> listOf(Color(0xFF893700), Color(0xFFAB4900), Color(0xFFD66A10))
    }
    Column(modifier.fillMaxWidth()
        .shadow(9.dp, shape, ambientColor = colors[1], spotColor = colors[1])
        .clip(shape)
        .background(Brush.linearGradient(colors))
        .drawBehind {
            val w = size.width
            val h = size.height
            val ribbon = Path().apply {
                moveTo(w * .42f, h)
                cubicTo(w * .62f, h * .7f, w * .8f, h * .78f, w, h * .48f)
                lineTo(w, h * .72f)
                cubicTo(w * .80f, h * .71f, w * .68f, h, w * .53f, h)
                close()
            }
            drawPath(ribbon, Brush.verticalGradient(listOf(Color.White.copy(.38f), Color.White.copy(.05f)), h * .55f, h))
            drawPath(Path().apply {
                moveTo(w * .61f, h)
                cubicTo(w * .78f, h * .92f, w * .82f, h * .64f, w, h * .42f)
                lineTo(w, h); close()
            }, Brush.horizontalGradient(listOf(Color.White.copy(.24f), Color.White.copy(.03f)), w * .7f, w))
        }.padding(start = 21.dp, end = 14.dp, top = 9.dp, bottom = 11.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(SmartPayIcons.Wallet, null, tint = Color.White, modifier = Modifier.size(25.dp))
            Spacer(Modifier.width(9.dp))
            Text("Số dư trong ví", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f))
            IconButton(onClick = onToggle) {
                Icon(if (hidden) SmartPayIcons.EyeOff else SmartPayIcons.Eye,
                    if (hidden) "Hiện số dư" else "Ẩn số dư", tint = Color.White)
            }
        }
        val text = if (hidden) "•••••• đ" else formatMoney(amount)
        Box(Modifier.heightIn(min = 55.dp).padding(end = 6.dp), contentAlignment = Alignment.CenterStart) {
            BasicText(text, modifier = Modifier.fillMaxWidth().clearAndSetSemantics {
                contentDescription = if (hidden) "Số dư đã ẩn" else "Số dư trong ví $text"
            }, style = MaterialTheme.typography.headlineLarge.copy(color = Color.White, fontWeight = FontWeight.Bold,
                lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified),
                maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 42.sp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onAdjust, border = BorderStroke(1.dp, Color.White.copy(.76f)),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White.copy(.16f), contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 15.dp, vertical = 6.dp)) {
                Icon(SmartPayIcons.Pencil, null, Modifier.size(17.dp))
                Spacer(Modifier.width(7.dp))
                Text("Điều chỉnh", fontWeight = FontWeight.SemiBold)
            }
            if (guest) {
                Icon(SmartPayIcons.Lock, null, Modifier.size(16.dp), tint = Color.White)
                Text("Xem trước", color = Color.White, style = MaterialTheme.typography.bodyMedium)
            } else if (!hidden && (amount <= 0 || estimated)) Text(when {
                amount < 0 && estimated -> "Tạm tính · Ví âm"
                amount < 0 -> "Số dư âm"
                amount == 0L && !estimated -> "Ví đã hết tiền"
                else -> "Tạm tính"
            }, color = Color.White, style = MaterialTheme.typography.bodySmall)
        }
    }
}
