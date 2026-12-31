package com.example.smartpay.cloud

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow

internal const val ACCOUNT_LOCKED = "Tài khoản đã bị tạm khóa. Vui lòng liên hệ quản trị viên SmartPay."

/** One monitor per open wallet. Realtime and REST checks run independently so a slow request
 * cannot delay receipt of a lock. Network failures alone must not destroy an offline session. */
internal class AccountMonitor(
    private val check: (AccountSession) -> Boolean = SupabaseApi::isActive,
    private val listen: suspend (AccountSession, () -> Unit) -> Boolean = ProfileRealtime::listen
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val checks = Channel<Unit>(Channel.CONFLATED)
    private val reconnect = Channel<Unit>(Channel.CONFLATED)
    private val resumeVersion = java.util.concurrent.atomic.AtomicLong()
    @Volatile private var foreground = false
    @Volatile private var connected = false
    val checking = MutableStateFlow(true)

    fun visible(visible: Boolean) {
        foreground = visible
        if (visible) {
            resumeVersion.incrementAndGet()
            checking.value = true
            checks.trySend(Unit)
            if (!connected) reconnect.trySend(Unit)
        }
    }

    fun start(context: Context, token: (String?) -> AccountSession, onLocked: () -> Unit) {
        val network = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                // A socket on the old network can look healthy until its next heartbeat.
                connected = false
            }
            override fun onAvailable(network: Network) {
                checks.trySend(Unit)
                reconnect.trySend(Unit)
            }
        }
        if (network != null && runCatching { network.registerDefaultNetworkCallback(callback) }.isSuccess) {
            scope.coroutineContext.job.invokeOnCompletion { runCatching { network.unregisterNetworkCallback(callback) } }
        }
        start(token, onLocked)
    }

    internal fun start(token: (String?) -> AccountSession, onLocked: () -> Unit) {
        scope.launch {
            while (isActive) {
                val version = resumeVersion.get()
                try {
                    val session = token(null)
                    val active = try { check(session) } catch (error: ApiFailure) {
                        if (error.status != 401) throw error
                        check(token(session.access))
                    }
                    ensureActive()
                    if (!active) {
                        onLocked()
                        return@launch
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: AccountClosed) { return@launch }
                catch (_: Exception) { /* Retain offline access. Try again on reconnect. */ }
                if (version == resumeVersion.get()) checking.value = false
                val interval = when {
                    foreground && !connected -> 2_500L
                    foreground -> 30_000L
                    !connected -> 60_000L
                    else -> 300_000L
                }
                withTimeoutOrNull(interval) { checks.receive() }
            }
        }
        scope.launch {
            var backoff = 1_000L
            while (isActive) {
                reconnect.tryReceive()
                try {
                    val account = token(null)
                    val untilRenewal = (account.expires - System.currentTimeMillis() - 55_000L).coerceAtLeast(1_000L)
                    val locked = withTimeoutOrNull(untilRenewal) {
                        listen(account) {
                            connected = true
                            checks.trySend(Unit) // Cover changes committed before the subscription became ready.
                        }
                    }
                    if (locked == true) {
                        ensureActive()
                        onLocked()
                        return@launch
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: AccountClosed) { return@launch }
                catch (_: Exception) { /* Polling continues while the socket is unavailable. */ }
                if (connected) {
                    connected = false
                    backoff = 1_000L
                    checks.trySend(Unit)
                }
                withTimeoutOrNull(backoff) { reconnect.receive() }
                backoff = (backoff * 2).coerceAtMost(if (foreground) 30_000L else 120_000L)
            }
        }
    }

    fun stop() = scope.cancel()
}
