package com.example.smartpay.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Small local vector set; no downloaded assets or extra icon dependency. */
object SmartPayIcons {
    private fun icon(name: String, draw: PathBuilder.() -> Unit) = ImageVector.Builder(
        name = name, defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f
    ).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = draw)
    }.build()

    val Sun = icon("Sun") {
        moveTo(17f, 12f); curveTo(17f, 18.67f, 7f, 18.67f, 7f, 12f)
        curveTo(7f, 5.33f, 17f, 5.33f, 17f, 12f); close()
        moveTo(12f, 2f); verticalLineTo(4f); moveTo(12f, 20f); verticalLineTo(22f)
        moveTo(2f, 12f); horizontalLineTo(4f); moveTo(20f, 12f); horizontalLineTo(22f)
        moveTo(5f, 5f); lineTo(6.4f, 6.4f); moveTo(17.6f, 17.6f); lineTo(19f, 19f)
        moveTo(19f, 5f); lineTo(17.6f, 6.4f); moveTo(6.4f, 17.6f); lineTo(5f, 19f)
    }
    val Moon = icon("Moon") {
        moveTo(21f, 14f); curveTo(19f, 22f, 8f, 24f, 4f, 16f)
        curveTo(1f, 10f, 5f, 4f, 10f, 3f); curveTo(7f, 10f, 14f, 17f, 21f, 14f); close()
    }
    val Device = icon("Device") {
        moveTo(8f, 2f); horizontalLineTo(16f); curveTo(17.1f, 2f, 18f, 2.9f, 18f, 4f)
        verticalLineTo(20f); curveTo(18f, 21.1f, 17.1f, 22f, 16f, 22f)
        horizontalLineTo(8f); curveTo(6.9f, 22f, 6f, 21.1f, 6f, 20f)
        verticalLineTo(4f); curveTo(6f, 2.9f, 6.9f, 2f, 8f, 2f); close()
        moveTo(10.5f, 18f); horizontalLineTo(13.5f)
    }
    val Wallet = icon("Wallet") {
        moveTo(18f, 7f); lineTo(16.5f, 3f); lineTo(5f, 5.5f)
        curveTo(3f, 6f, 3f, 7f, 3f, 9f); verticalLineTo(18f)
        curveTo(3f, 20f, 4f, 21f, 6f, 21f); horizontalLineTo(19f)
        curveTo(20.5f, 21f, 21f, 20f, 21f, 19f); verticalLineTo(9f)
        curveTo(21f, 8f, 20f, 7f, 19f, 7f); horizontalLineTo(4f)
        moveTo(21f, 12f); horizontalLineTo(16f); curveTo(13f, 12f, 13f, 16f, 16f, 16f); horizontalLineTo(21f)
    }
    private fun PathBuilder.eyeOutline() {
        moveTo(2f, 12f); curveTo(7f, 3f, 17f, 3f, 22f, 12f); curveTo(17f, 21f, 7f, 21f, 2f, 12f); close()
        moveTo(15f, 12f); curveTo(15f, 16f, 9f, 16f, 9f, 12f); curveTo(9f, 8f, 15f, 8f, 15f, 12f); close()
    }
    val Eye = icon("Eye") { eyeOutline() }
    val EyeOff = icon("EyeOff") { eyeOutline(); moveTo(3f, 3f); lineTo(21f, 21f) }
    val Pencil = icon("Pencil") {
        moveTo(4f, 16f); lineTo(16f, 4f); curveTo(18f, 2f, 22f, 6f, 20f, 8f)
        lineTo(8f, 20f); lineTo(3f, 21f); close(); moveTo(14f, 6f); lineTo(18f, 10f)
    }
    val Calendar = icon("Calendar") {
        moveTo(3f, 5f); horizontalLineTo(21f); verticalLineTo(21f); horizontalLineTo(3f); close()
        moveTo(3f, 10f); horizontalLineTo(21f); moveTo(8f, 3f); verticalLineTo(7f); moveTo(16f, 3f); verticalLineTo(7f)
    }
    val Home = icon("Home") {
        moveTo(3f, 10f); lineTo(12f, 3f); lineTo(21f, 10f)
        moveTo(5f, 9f); verticalLineTo(21f); horizontalLineTo(10f); verticalLineTo(14f)
        horizontalLineTo(14f); verticalLineTo(21f); horizontalLineTo(19f); verticalLineTo(9f)
    }
    val Transactions = icon("Transactions") {
        moveTo(3f, 7f); horizontalLineTo(21f); moveTo(17f, 3f); lineTo(21f, 7f); lineTo(17f, 11f)
        moveTo(21f, 17f); horizontalLineTo(3f); moveTo(7f, 13f); lineTo(3f, 17f); lineTo(7f, 21f)
    }
    val Plus = icon("Plus") { moveTo(12f, 5f); verticalLineTo(19f); moveTo(5f, 12f); horizontalLineTo(19f) }
    val Bell = icon("Bell") {
        moveTo(5f, 10f); curveTo(5f, 1f, 19f, 1f, 19f, 10f)
        verticalLineTo(14f); lineTo(21f, 17f); horizontalLineTo(3f); lineTo(5f, 14f); close()
        moveTo(10f, 20f); curveTo(11f, 22f, 13f, 22f, 14f, 20f)
    }
    val Budget = icon("Budget") {
        moveTo(10f, 3f); curveTo(5.4f, 3.6f, 2f, 7.5f, 3f, 13f)
        curveTo(3.7f, 18f, 8f, 21.5f, 13f, 21f); curveTo(17.5f, 20.4f, 20.5f, 17f, 21f, 13f)
        horizontalLineTo(10f); close()
        moveTo(14f, 3f); verticalLineTo(9f); horizontalLineTo(21f); curveTo(20f, 5.5f, 17.5f, 3.5f, 14f, 3f); close()
    }
    val Profile = icon("Profile") {
        moveTo(16f, 7f); curveTo(16f, 12.3f, 8f, 12.3f, 8f, 7f); curveTo(8f, 1.7f, 16f, 1.7f, 16f, 7f); close()
        moveTo(4f, 21f); verticalLineTo(19f); curveTo(4f, 12f, 20f, 12f, 20f, 19f); verticalLineTo(21f)
    }
    val Sparkles = icon("Sparkles") {
        moveTo(10f, 3f); lineTo(12.4f, 9.6f); lineTo(19f, 12f); lineTo(12.4f, 14.4f)
        lineTo(10f, 21f); lineTo(7.6f, 14.4f); lineTo(1f, 12f); lineTo(7.6f, 9.6f); close()
        moveTo(19f, 2f); verticalLineTo(8f); moveTo(16f, 5f); horizontalLineTo(22f)
    }
    val Income = icon("Income") {
        moveTo(18f, 6f); lineTo(6f, 18f); moveTo(6f, 8f); verticalLineTo(18f); horizontalLineTo(16f)
    }
    val Expense = icon("Expense") {
        moveTo(6f, 18f); lineTo(18f, 6f); moveTo(8f, 6f); horizontalLineTo(18f); verticalLineTo(16f)
    }
    val Coffee = icon("Coffee") {
        moveTo(4f, 9f); horizontalLineTo(17f); verticalLineTo(15f); curveTo(17f, 21f, 4f, 21f, 4f, 15f); close()
        moveTo(17f, 9f); curveTo(23f, 8f, 23f, 15f, 17f, 15f)
        moveTo(7f, 3f); verticalLineTo(6f); moveTo(11f, 3f); verticalLineTo(6f); moveTo(15f, 3f); verticalLineTo(6f)
    }
    val Bag = icon("Bag") {
        moveTo(4f, 7f); horizontalLineTo(20f); verticalLineTo(21f); horizontalLineTo(4f); close()
        moveTo(8f, 9f); verticalLineTo(6f); curveTo(8f, 0.7f, 16f, 0.7f, 16f, 6f); verticalLineTo(9f)
    }
    val Car = icon("Car") {
        moveTo(3f, 11f); lineTo(6f, 4f); horizontalLineTo(18f); lineTo(21f, 11f); verticalLineTo(18f)
        horizontalLineTo(3f); close(); moveTo(3f, 11f); horizontalLineTo(21f)
        moveTo(6f, 18f); verticalLineTo(21f); moveTo(18f, 18f); verticalLineTo(21f)
        moveTo(6f, 14f); horizontalLineTo(8f); moveTo(16f, 14f); horizontalLineTo(18f)
    }
    val Chevron = icon("Chevron") { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) }
    val Lock = icon("Lock") {
        moveTo(5f, 10f); horizontalLineTo(19f); verticalLineTo(21f); horizontalLineTo(5f); close()
        moveTo(8f, 10f); verticalLineTo(7f); curveTo(8f, 1f, 16f, 1f, 16f, 7f); verticalLineTo(10f)
        moveTo(12f, 14f); verticalLineTo(17f)
    }
    val Bank = icon("Bank") {
        moveTo(2f, 8f); lineTo(12f, 3f); lineTo(22f, 8f); close()
        moveTo(6f, 11f); verticalLineTo(17f); moveTo(12f, 11f); verticalLineTo(17f)
        moveTo(18f, 11f); verticalLineTo(17f); moveTo(3f, 21f); horizontalLineTo(21f)
    }
    val Check = icon("Check") { moveTo(4f, 12f); lineTo(9f, 17f); lineTo(20f, 6f) }
}
