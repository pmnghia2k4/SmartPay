package com.example.smartpay.reminders

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.edit
import com.example.smartpay.MainActivity
import com.example.smartpay.R
import com.example.smartpay.data.WalletSnapshot

/** Called under ReviewReminders' per-account lock, independent of its daily alarm. */
internal class WalletAlerts(private val context: Context, owner: String, private val prefs: SharedPreferences) {
    private val manager = context.getSystemService(NotificationManager::class.java)!!
    private val identity = Uri.fromParts("smartpay-wallet", owner, null)
    private val tag = "wallet-$owner"
    val enabled get() = prefs.getBoolean(ENABLED, true)

    init {
        // Version 1.3 shared this channel with plan alerts. Keep the user's channel settings.
        manager.getNotificationChannel(CHANNEL)?.let { existing ->
            if (existing.name.toString() != CHANNEL_NAME) {
                existing.name = CHANNEL_NAME
                manager.createNotificationChannel(existing)
            }
        }
        if (prefs.getString(LAST, null)?.startsWith("plan-") == true) clear()
    }

    fun allowed() = manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE &&
        (Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    fun matches(intent: Intent) = intent.action == OPEN && intent.data == identity

    fun setEnabled(value: Boolean) {
        prefs.edit { putBoolean(ENABLED, value) }
        if (!value) clear()
    }

    fun clear() {
        prefs.edit { remove(LAST) }
        manager.cancel(tag, ID)
    }

    fun refresh(snapshot: WalletSnapshot) {
        if (!enabled || !snapshot.loaded) return
        val previous = prefs.getString(LAST, null)
        if (snapshot.balance.amount >= 0 || !allowed()) {
            if (previous != null) clear()
            return
        }
        // One alert per continuous episode, even across process restarts and provisional → saved.
        if (previous == NEGATIVE) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH))
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return
        val intent = Intent(context, MainActivity::class.java).apply {
            action = OPEN
            data = identity
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(context, ID, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = "Hãy kiểm tra giao dịch và đối chiếu số dư thực tế."
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_review_reminder)
            .setContentTitle("Số dư trong ví đang âm")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setCategory(Notification.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        manager.notify(tag, ID, notification)
        prefs.edit { putString(LAST, NEGATIVE) }
    }

    private companion object {
        const val CHANNEL = "wallet_balance_alerts"
        const val CHANNEL_NAME = "Cảnh báo số dư âm"
        const val NEGATIVE = "NEGATIVE"
        const val ID = 2102
        const val OPEN = "com.example.smartpay.WALLET_ALERT"
        const val ENABLED = "wallet_alerts"
        const val LAST = "wallet_alert_sent"
    }
}
