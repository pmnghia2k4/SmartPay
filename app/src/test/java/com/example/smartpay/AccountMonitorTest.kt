package com.example.smartpay

import com.example.smartpay.cloud.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class AccountMonitorTest {
    private val account = AccountSession("c1c95e66-9377-4ef2-b926-8f403ac96119", "qa@example.test",
        "fake-access", "fake-refresh", System.currentTimeMillis() + 600_000)

    @Test fun joinUsesOnlyThisProfileAndDoesNotSendRefreshToken() {
        val request = JSONObject(ProfileRealtime.join(account))
        assertEquals("phx_join", request.getString("event"))
        val payload = request.getJSONObject("payload")
        assertEquals(account.access, payload.getString("access_token"))
        assertFalse(request.toString().contains(account.refresh))
        val rules = payload.getJSONObject("config").getJSONArray("postgres_changes")
        assertEquals(1, rules.length())
        val rule = rules.getJSONObject(0)
        assertEquals("UPDATE", rule.getString("event"))
        assertEquals("profiles", rule.getString("table"))
        assertEquals("user_id=eq." + account.id, rule.getString("filter"))
    }

    @Test fun onlyAnExplicitLockForTheCurrentProfileCanForceLogout() {
        val row = JSONObject().put("user_id", account.id).put("is_active", false)
        val change = JSONObject().put("type", "UPDATE").put("schema", "public").put("table", "profiles").put("record", row)
        val frame = JSONObject().put("topic", "realtime:smartpay-account").put("event", "postgres_changes")
            .put("payload", JSONObject().put("data", change))
        fun locked() = ProfileRealtime.signal(frame, account.id) == ProfileRealtime.Signal.LOCKED
        assertTrue(locked())
        row.put("is_active", "f")
        assertTrue(locked())
        assertEquals(ProfileRealtime.Signal.IGNORE, ProfileRealtime.signal(frame, "another-user"))
        row.put("is_active", true)
        assertFalse(locked())
        row.remove("is_active")
        assertFalse(locked())
        row.put("is_active", false)
        frame.put("event", "broadcast")
        assertFalse(locked())
        frame.put("event", "postgres_changes")
        change.put("table", "wallet_transactions")
        assertFalse(locked())
        change.put("table", "profiles").put("type", "DELETE")
        assertFalse(locked())
    }

    @Test fun lockPushDoesNotWaitForAnInFlightHttpRequest() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val locked = CompletableDeferred<Unit>()
        val release = java.util.concurrent.CountDownLatch(1)
        val monitor = AccountMonitor(check = {
            started.complete(Unit)
            release.await(4, java.util.concurrent.TimeUnit.SECONDS)
            true
        }, listen = { _, ready -> ready(); started.await(); true })
        try {
            monitor.start({ account }) { locked.complete(Unit) }
            withTimeout(2_000) { locked.await() }
            assertEquals(1L, release.count)
        } finally { release.countDown(); monitor.stop() }
    }

    @Test fun missedLockDuringSubscriptionSetupIsReconciledImmediately() = runBlocking {
        val initial = CompletableDeferred<Unit>()
        val active = AtomicBoolean(true)
        val locked = CompletableDeferred<Unit>()
        val monitor = AccountMonitor(check = {
            val response = active.get()
            initial.complete(Unit)
            response
        }, listen = { _, ready ->
            initial.await()
            active.set(false)
            ready()
            awaitCancellation()
        })
        try {
            monitor.start({ account }) { locked.complete(Unit) }
            withTimeout(2_000) { locked.await() }
        } finally { monitor.stop() }
    }

    @Test fun offlineDoesNotSignOutAndResumeChecksWithoutWaitingForSync() = runBlocking {
        val locked = CompletableDeferred<Unit>()
        val count = AtomicInteger(0)
        val monitor = AccountMonitor(check = {
            if (count.getAndIncrement() == 0) throw IOException("offline")
            false
        }, listen = { _, _ -> awaitCancellation() })
        try {
            monitor.start({ account }) { locked.complete(Unit) }
            withTimeout(2_000) { while (monitor.checking.value) delay(10) }
            assertFalse(locked.isCompleted)
            monitor.visible(true)
            withTimeout(1_000) { locked.await() }
        } finally { monitor.stop() }
    }

    @Test fun foregroundFallsBackToStatusCheckWhenRealtimeIsDown() = runBlocking {
        val locked = CompletableDeferred<Unit>()
        val count = AtomicInteger(0)
        val monitor = AccountMonitor(check = { count.incrementAndGet() <= 2 }, listen = { _, _ -> false })
        try {
            monitor.visible(true)
            monitor.start({ account }) { locked.complete(Unit) }
            withTimeout(4_500) { locked.await() }
        } finally { monitor.stop() }
    }
}
