package com.example.smartpay.notifications

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.NotificationCompat
import com.example.smartpay.SmartPayApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class BankNotificationListener : NotificationListenerService() {
    private val accounts get() = (application as SmartPayApplication).accounts
    private val repository get() = accounts.wallet.value?.repository
    private var connected = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        scope.launch { accounts.wallet.collectLatest { wallet ->
            val repo = wallet?.repository ?: return@collectLatest
            repo.markConnection(connected)
            if (connected) recoverActive()
            repo.recoveryRequests.drop(1).collect { if (connected) recoverActive() }
        } }
    }

    override fun onListenerConnected() {
        connected = true
        repository?.markConnection(true)
        recoverActive()
        repository?.refresh()
    }

    override fun onListenerDisconnected() {
        connected = false
        repository?.markConnection(false)
        requestConnection(this)
    }

    override fun onDestroy() {
        scope.cancel()
        repository?.markConnection(false)
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = capture(sbn, recovered = false)

    private fun recoverActive() {
        val repository = repository ?: return
        if (!repository.settings.value.enabled || !repository.listenerConnected.value) return
        repository.recoveryRunning.value = true
        try {
            // Android returns outstanding notifications only, NOT the bank's entire notification history.
            activeNotifications.orEmpty().sortedBy { it.postTime }.forEach { capture(it, recovered = true) }
            repository.finishRecovery(true)
        } catch (_: Exception) { repository.finishRecovery(false) }
    }

    private fun capture(sbn: StatusBarNotification, recovered: Boolean) {
        val repository = repository ?: return
        if (!repository.accepts(sbn.packageName, sbn.postTime)) return
        val notification = sbn.notification
        val base = NotificationEnvelope(sbn.packageName, sbn.key, sbn.postTime,
            notification.`when`.takeIf { it > 0 } ?: sbn.postTime,
            isGroupSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            isPromotion = notification.category == Notification.CATEGORY_PROMO ||
                BankNotificationParser.isPromotionalChannel(notification.channelId.orEmpty()))
        val envelope = runCatching {
            val extras = notification.extras
            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() }.orEmpty()
            val messages = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
                ?.messages?.map { it.text.toString() }.orEmpty()
            base.copy(title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
                bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty(),
                lines = lines.ifEmpty { messages },
                additionalHeaders = listOf(Notification.EXTRA_TITLE_BIG, Notification.EXTRA_SUB_TEXT,
                    Notification.EXTRA_SUMMARY_TEXT).mapNotNull { extras.getCharSequence(it)?.toString() })
        }.getOrDefault(base) // A redacted/unreadable notification still gets a review marker.
        repository.capture(envelope, recovered)
    }

    companion object {
        fun accessGranted(context: Context): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            context.getSystemService(NotificationManager::class.java)
                .isNotificationListenerAccessGranted(ComponentName(context, BankNotificationListener::class.java))
        } else context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

        fun requestConnection(context: Context) {
            val repository = (context.applicationContext as SmartPayApplication).accounts.wallet.value?.repository ?: return
            if (repository.settings.value.enabled && accessGranted(context) && !repository.listenerConnected.value) {
                runCatching { requestRebind(ComponentName(context, BankNotificationListener::class.java)) }
            }
        }
    }
}
