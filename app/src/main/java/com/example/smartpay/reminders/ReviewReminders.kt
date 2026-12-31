package com.example.smartpay.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.edit
import com.example.smartpay.MainActivity
import com.example.smartpay.R
import com.example.smartpay.SmartPayApplication
import com.example.smartpay.data.WalletSnapshot
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.concurrent.Executors

private const val FIRE = "com.example.smartpay.REMIND_REVIEW"
private const val OPEN = "com.example.smartpay.REVIEW_TODAY"
private const val DAY = "review_day"
private const val MINUTE = "minute"
private const val CHANNEL = "daily_category_review"
private const val NOTICE_ID = 2101
private const val ALARM_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT

/** One active schedule per signed-in wallet. Settings survive logout, pending alerts do not. */
internal class ReviewReminders(private val context: Context, private val owner: String,
    private val clock: () -> ZonedDateTime = { ZonedDateTime.now() }) {
    private val prefs = context.getSharedPreferences("review-reminder-$owner", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)!!
    private val notifications = context.getSystemService(NotificationManager::class.java)!!
    private val identity = Uri.fromParts("smartpay-review", owner, null)
    private val tag = "review-$owner"
    private val walletAlerts = WalletAlerts(context, owner, prefs)
    private var closed = false
    private val lastSent get() = prefs.getLong("sent_day", Long.MIN_VALUE)
    private val schedule get() = ReviewSchedule(prefs.getBoolean("enabled", false), prefs.getInt(MINUTE, ReviewSchedule().minute))
    private fun precise() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
    private fun allowed() = notifications.areNotificationsEnabled() &&
        notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE &&
        (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED)

    fun state() = ReminderState(schedule, allowed(), precise(), walletAlerts.enabled, walletAlerts.allowed())

    @Synchronized fun setWalletAlerts(enabled: Boolean) {
        if (!closed) walletAlerts.setEnabled(enabled)
    }

    fun isWalletAlert(intent: Intent) = walletAlerts.matches(intent)

    private fun alarmIntent() = Intent(context, ReviewReminderReceiver::class.java).apply {
        action = FIRE
        data = identity
    }

    internal fun alarmIntent(day: LocalDate, minute: Int) =
        alarmIntent().putExtra(DAY, day.toEpochDay()).putExtra(MINUTE, minute)

    private fun existing() = PendingIntent.getBroadcast(context, 0, alarmIntent(),
        ALARM_FLAGS or PendingIntent.FLAG_NO_CREATE)

    @Synchronized fun update(value: ReviewSchedule) {
        if (closed) return
        prefs.edit {
            putBoolean("enabled", value.enabled)
            putInt(MINUTE, value.minute)
        }
        if (!value.enabled) cancelPending() else {
            notifications.createNotificationChannel(NotificationChannel(CHANNEL,
                "Nhắc phân loại giao dịch", NotificationManager.IMPORTANCE_DEFAULT))
            reschedule()
        }
    }

    @Synchronized fun ensureScheduled() {
        if (!closed && schedule.enabled && existing() == null) reschedule()
    }

    @Synchronized fun reschedule() {
        if (closed) return
        val config = schedule
        val next = config.next(clock(), lastSent) ?: return
        val intent = alarmIntent(next.toLocalDate(), config.minute)
        val alarm = PendingIntent.getBroadcast(context, 0, intent, ALARM_FLAGS or PendingIntent.FLAG_CANCEL_CURRENT)
        val trigger = next.toInstant().toEpochMilli()
        if (precise()) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, alarm)
                return
            } catch (_: SecurityException) {
                // The system may revoke Alarms & reminders access between the check and the call.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, alarm)
    }

    @Synchronized fun close() {
        closed = true
        walletAlerts.clear()
        cancelPending()
    }

    private fun cancelPending() {
        existing()?.let { alarms.cancel(it); it.cancel() }
        notifications.cancel(tag, NOTICE_ID)
    }

    private fun activePeriod(today: LocalDate): ReviewPeriod? {
        val sent = lastSent
        if (sent !in today.toEpochDay() - 1..today.toEpochDay()) return null
        return ReviewPeriod(LocalDate.ofEpochDay(sent)).takeIf { it.activeOn(today) }
    }

    /** A refresh after confirmation, deletion, or sync can finish the reminder's review. */
    @Synchronized fun onWalletUpdated(snapshot: WalletSnapshot) {
        if (closed) return
        // Notification permissions or a system service failure must never prevent a wallet commit/sync.
        runCatching { walletAlerts.refresh(snapshot) }
        if (!schedule.enabled || lastSent == Long.MIN_VALUE) return
        val now = clock()
        val period = activePeriod(now.toLocalDate()) ?: return
        val remaining = snapshot.transactions.count { it.date in period.start..period.day && it.requiresReview }
        if (remaining == 0) {
            notifications.cancel(tag, NOTICE_ID)
        } else if (period.month != null) {
            // Only refresh a still-visible reminder. Do not recreate one the user dismissed.
            runCatching {
                val visible = notifications.activeNotifications.firstOrNull { it.tag == tag && it.id == NOTICE_ID }
                if (visible != null && visible.notification.number != remaining && allowed()) {
                    notifications.notify(tag, NOTICE_ID, notice(now, period, remaining))
                }
            }
        }
    }

    fun reviewDate(intent: Intent): LocalDate? {
        if (closed || !schedule.enabled || intent.action != OPEN || intent.data != identity) return null
        return activePeriod(clock().toLocalDate())?.day?.takeIf {
            intent.getLongExtra(DAY, Long.MIN_VALUE) == it.toEpochDay()
        }
    }

    private fun notice(now: ZonedDateTime, period: ReviewPeriod, count: Int): Notification {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = OPEN
            data = identity
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(DAY, period.day.toEpochDay())
        }
        val open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val midnight = period.expiresOn.atStartOfDay(now.zone).toInstant()
        return Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_review_reminder)
            .setContentTitle(period.title)
            .setContentText("Bạn còn $count giao dịch cần phân loại. Chạm để kiểm tra.")
            .setNumber(count)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setTimeoutAfter((midnight.toEpochMilli() - now.toInstant().toEpochMilli()).coerceAtLeast(1L))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
    }

    /** Final checks and the persistent daily claim are serialized with time changes and logout. */
    @Synchronized private fun deliver(day: Long, minute: Int, count: Int): Boolean {
        val now = clock()
        if (closed || count <= 0 || !schedule.due(now, day, minute, lastSent) || !allowed()) return false
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return false
        val notification = notice(now, ReviewPeriod(now.toLocalDate()), count)
        val previous = lastSent
        if (!prefs.edit().putLong("sent_day", day).commit()) return false
        return try {
            notifications.notify(tag, NOTICE_ID, notification)
            true
        } catch (_: SecurityException) {
            prefs.edit { putLong("sent_day", previous) }
            false
        }
    }

    internal fun onAlarm(intent: Intent, countForPeriod: (ReviewPeriod) -> Int): Boolean {
        if (intent.action != FIRE || intent.data != identity) return false
        val day = intent.getLongExtra(DAY, Long.MIN_VALUE)
        val minute = intent.getIntExtra(MINUTE, -1)
        return try {
            val now = clock()
            schedule.due(now, day, minute, lastSent) &&
                deliver(day, minute, countForPeriod(ReviewPeriod(now.toLocalDate())))
        } finally {
            reschedule()
        }
    }
}

class ReviewReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        executor.execute {
            try {
                val app = context.applicationContext as SmartPayApplication
                val wallet = app.accounts.wallet.value ?: return@execute
                if (intent.action == FIRE) {
                    wallet.reminders.onAlarm(intent) { wallet.repository.pendingReviewCount(it.start, it.day) }
                } else {
                    wallet.reminders.reschedule()
                }
            } finally {
                result.finish()
            }
        }
    }

    private companion object { val executor = Executors.newSingleThreadExecutor() }
}
