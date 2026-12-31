package com.example.smartpay.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.smartpay.R
import kotlinx.coroutines.delay

@Composable
internal fun StartupSplash(onFinished: () -> Unit) {
    val window = LocalActivity.current?.window
    val view = LocalView.current
    LaunchedEffect(Unit) {
        if (window != null) {
            val bars = WindowCompat.getInsetsController(window, view)
            bars.isAppearanceLightStatusBars = false
            bars.isAppearanceLightNavigationBars = false
        }
        delay(1000)
        onFinished()
    }
    val purple = colorResource(R.color.smartpay_splash)
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(
        listOf(Color(0xFF4915AC), purple, Color(0xFF843FFF)))), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawCircle(Color.White.copy(alpha = .04f), w * .68f, Offset(w * .01f, -w * .16f))
            drawPath(Path().apply {
                moveTo(0f, h * .85f)
                cubicTo(w * .38f, h * .72f, w * .76f, h * .96f, w, h * .76f)
                lineTo(w, h); lineTo(0f, h); close()
            }, Brush.verticalGradient(listOf(Color.White.copy(.12f), Color.White.copy(.02f)), h * .74f, h))
            drawPath(Path().apply {
                moveTo(0f, h * .96f)
                cubicTo(w * .34f, h * .74f, w * .62f, h * .92f, w, h * .82f)
                lineTo(w, h); lineTo(0f, h); close()
            }, Color.White.copy(.075f))
        }
        // Match the mark's native launch position and safe area across Android versions.
        val compact = maxHeight < 440.dp
        Image(painterResource(R.drawable.smartpay_mark), null, Modifier.size(if (compact) 76.dp else 112.dp))
        Column(Modifier.align(Alignment.TopCenter).padding(top = maxHeight / 2 + if (compact) 42.dp else 72.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("SmartPay", color = Color.White, fontSize = if (compact) 28.sp else 37.sp,
                fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
            if (!compact) Text("Quản lý chi tiêu cá nhân", color = Color.White.copy(.9f),
                fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}
