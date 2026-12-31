package com.example.smartpay

import com.example.smartpay.data.Transaction
import com.example.smartpay.data.forecastSpending
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToLong

/** Offline replay on synthetic wallets only. No device, network, or user data. */
class ForecastReplayTest {
    private val scenarios = mapOf<String, (LocalDate) -> Long>(
        "constant" to { 100_000L },
        "weekend" to { if (it.dayOfWeek.value > 5) 230_000L else 70_000L },
        "rent" to { 80_000L + if (it.dayOfMonth == 2) 3_000_000L else 0L },
        "sparse" to { if (it.toEpochDay() % 4L == 0L) 260_000L else 0L },
        "occasional" to {
            90_000L + if (it.dayOfMonth == 26 && it.monthValue in listOf(3, 7, 11)) 1_500_000L else 0L
        }
    )

    @Test fun replayMonthlySpendingAtThreeCutoffs() {
        for ((scenario, dailyAmount) in scenarios) {
            val start = LocalDate.of(2025, 1, 1).minusDays(56)
            val history = generateSequence(start) { it.plusDays(1) }
                .takeWhile { it.year <= 2025 }.mapNotNull { day ->
                    val amount = dailyAmount(day)
                    if (amount <= 0) null else Transaction(day.toEpochDay(), scenario, amount, day)
                }.toList()
            for (cutoff in listOf(7, 15, 23)) {
                var actualTotal = 0L
                var absoluteError = 0L
                var baselineError = 0L
                var signedError = 0L
                for (monthNumber in 1..12) {
                    val month = YearMonth.of(2025, monthNumber)
                    val day = month.atDay(cutoff)
                    val known = history.filter { it.date <= day }
                    val estimate = forecastSpending(day, known, emptyMap())
                    val projection = requireNotNull(estimate.projected)
                    val spent = known.filter { it.date >= month.atDay(1) }.sumOf { it.amount }
                    assertEquals(spent, estimate.spent)
                    assertTrue(projection >= spent)
                    // Including withheld rows must have no effect on a forecast as of the cutoff.
                    assertEquals(estimate, forecastSpending(day, history, emptyMap()))
                    val actual = history.filter { YearMonth.from(it.date) == month }.sumOf { it.amount }
                    val baseline = (spent.toDouble() * month.lengthOfMonth() / cutoff).roundToLong()
                    if (scenario == "constant") assertEquals(actual, projection)
                    actualTotal += actual
                    absoluteError += abs(projection - actual)
                    signedError += projection - actual
                    baselineError += abs(baseline - actual)
                }
                println("FORECAST_REPLAY,$scenario,$cutoff,12,$actualTotal,$absoluteError,$signedError,$baselineError")
            }
        }
    }
}
