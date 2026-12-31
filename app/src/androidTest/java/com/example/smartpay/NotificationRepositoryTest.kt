package com.example.smartpay

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.SpendingCategory
import com.example.smartpay.data.WalletRepository
import com.example.smartpay.notifications.NotificationEnvelope
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class NotificationRepositoryTest {
    @Test fun rejectedNoticesDoNotChangeIntakeCountersTimeQueueOrMoney() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "filter-test-${UUID.randomUUID()}"
        val scheduled = AtomicInteger()
        val repo = WalletRepository(context, "$name.db", name) { scheduled.incrementAndGet() }
        try {
            repo.selectPackage("test.bank", true)
            repo.setImportEnabled(true)
            val start = System.currentTimeMillis() + 1000
            fun event(offset: Long, title: String, text: String) = NotificationEnvelope("test.bank",
                "event-$offset", start + offset, start + offset, title = title, text = text)
            val promo = event(40, "Khuyến mãi", "TK123 +800000 VND")
            val failed = event(50, "Giao dịch thẻ", "TK123 -90000 VND. Trạng thái: từ chối")
            val real = event(10, "Biến động số dư", "TK123 -65000 VND. Ma GD: FT123456. ND: bún bò buổi trưa")
            repo.capture(promo); repo.capture(failed, recovered = true)
            repo.awaitIdle(); repo.refresh(); repo.awaitIdle()
            assertEquals(0, repo.importHealth.value.received)
            assertEquals(0L, repo.settings.value.lastReceivedAt)
            assertEquals(0, scheduled.get())

            repo.setBudget(SpendingCategory.FOOD, 200_000L)
            repo.capture(real); repo.capture(promo); repo.capture(failed)
            repo.awaitIdle(); repo.refresh(); repo.awaitIdle()
            assertEquals(real.postTime, repo.settings.value.lastReceivedAt)
            assertEquals(listOf(65_000L), repo.wallet.value.provisionalTransactions.map { it.amount })
            repo.processPendingBlocking()
            listOf(real, promo, failed).forEach { repo.capture(it, recovered = true) }
            repo.awaitIdle(); repo.refresh(); repo.awaitIdle()
            assertEquals(1, repo.importHealth.value.received)
            assertEquals(0, repo.importHealth.value.ignored)
            assertEquals(0, repo.importHealth.value.review)
            val expense = repo.wallet.value.transactions.single()
            assertEquals(65_000L, expense.amount)
            assertEquals(SpendingCategory.FOOD, expense.category)
            assertTrue(expense.needsReview)
            assertTrue(repo.wallet.value.provisionalTransactions.isEmpty())
        } finally {
            repo.close()
            context.deleteDatabase("$name.db")
            context.deleteSharedPreferences(name)
        }
    }

    @Test fun burstIsJournaledOnceScheduledInBatchesAndRecoveredAfterReopen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "repo-test-${UUID.randomUUID()}"
        val scheduled = AtomicInteger()
        var repo = WalletRepository(context, "$name.db", name) { scheduled.incrementAndGet() }
        try {
            repo.selectPackage("test.bank", true)
            repo.setImportEnabled(true)
            val time = System.currentTimeMillis() + 1000
            val events = (1..250).map { NotificationEnvelope("test.bank", "event-$it", time + it, time + it,
                text = "TK123 -50000 VND. Ma GD: FT${it.toString().padStart(10, '0')}") }
            events.forEach { repo.capture(it) }
            repo.awaitIdle()
            repo.refresh(); repo.awaitIdle()
            assertEquals(250, repo.importHealth.value.pending)
            assertEquals(1, scheduled.get())
            repo.close()
            repo = WalletRepository(context, "$name.db", name) { scheduled.incrementAndGet() }
            repo.awaitIdle()
            assertEquals(250, repo.importHealth.value.pending)
            repeat(3) { repo.processPendingBlocking() }
            assertEquals(250, repo.wallet.value.transactions.size)
            assertEquals(0, repo.importHealth.value.pending)
            events.forEach { repo.capture(it, recovered = true) }
            repo.awaitIdle(); repo.refresh(); repo.awaitIdle()
            assertEquals(250, repo.importHealth.value.received)
            assertEquals(250, repo.importHealth.value.saved)
            // No-op enable calls must not shift the recovery cutoff forward.
            val start = repo.settings.value.enabledAt
            repo.setImportEnabled(true)
            assertEquals(start, repo.settings.value.enabledAt)
        } finally {
            repo.close()
            context.deleteDatabase("$name.db")
            context.deleteSharedPreferences(name)
        }
    }

    @Test fun disabledOrUnselectedSourcesNeverEnterJournal() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "gate-test-${UUID.randomUUID()}"
        val repo = WalletRepository(context, "$name.db", name) {}
        try {
            val time = System.currentTimeMillis() + 1000
            val event = NotificationEnvelope("test.bank", "event", time, time, text = "TK123 -50000 VND")
            repo.capture(event)
            repo.selectPackage("test.bank", true)
            repo.setImportEnabled(true)
            repo.capture(event.copy(packageName = "unselected.bank"))
            repo.capture(event.copy(postTime = 1))
            repo.awaitIdle(); repo.refresh(); repo.awaitIdle()
            assertEquals(0, repo.importHealth.value.received)
            repo.addMissingTransaction(70_000, true, null, java.time.LocalDate.now())
            repo.awaitIdle()
            assertEquals(1, repo.wallet.value.transactions.size)
            assertTrue(repo.wallet.value.transactions.single().isIncome)
            assertEquals(0, repo.importHealth.value.received)
            repo.setImportEnabled(false)
            repo.capture(event)
            repo.awaitIdle(); repo.refresh(); repo.awaitIdle()
            assertEquals(0, repo.importHealth.value.received)
        } finally {
            repo.close()
            context.deleteDatabase("$name.db")
            context.deleteSharedPreferences(name)
        }
    }
}
