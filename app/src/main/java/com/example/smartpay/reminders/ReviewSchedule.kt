package com.example.smartpay.reminders

import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A single scheduled reminder covers the whole month on its last calendar day. */
internal data class ReviewPeriod(val day: LocalDate) {
    val month: YearMonth? = YearMonth.from(day).takeIf { day == it.atEndOfMonth() }
    val start: LocalDate = month?.atDay(1) ?: day
    // Let the user finish the closing month's review the following morning.
    val expiresOn: LocalDate = day.plusDays(if (month == null) 1 else 2)
    fun activeOn(today: LocalDate) = today >= day && today < expiresOn
    val title: String get() = month?.let { "Phân loại giao dịch tháng ${it.monthValue}/${it.year}" }
        ?: "Phân loại giao dịch hôm nay"
}

internal data class ReviewSchedule(val enabled: Boolean = false, val minute: Int = 20 * 60) {
    init { require(minute in 0 until 1440) }

    val time: LocalTime get() = LocalTime.of(minute / 60, minute % 60)
    val label: String get() = time.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))

    /** Resolve the next local wall-clock occurrence, including days with a DST change. */
    fun next(now: ZonedDateTime, lastSent: Long): ZonedDateTime? {
        if (!enabled) return null
        val today = now.toLocalDate()
        val target = today.atTime(time).atZone(now.zone)
        return if (target.isAfter(now) && today.toEpochDay() != lastSent) target
            else today.plusDays(1).atTime(time).atZone(now.zone)
    }

    fun due(now: ZonedDateTime, alarmDay: Long, alarmMinute: Int, lastSent: Long): Boolean =
        enabled && minute == alarmMinute && alarmDay == now.toLocalDate().toEpochDay() &&
            alarmDay != lastSent && !now.toLocalTime().isBefore(time)
}

internal data class ReminderState(
    val schedule: ReviewSchedule = ReviewSchedule(),
    val allowed: Boolean = true,
    val precise: Boolean = true,
    val walletEnabled: Boolean = true,
    val walletAllowed: Boolean = true
) {
    val summary: String get() = when {
        !schedule.enabled -> "Tắt nhắc phân loại"
        !allowed -> "Android đang chặn thông báo"
        else -> "Nhắc phân loại lúc ${schedule.label}"
    }
}
