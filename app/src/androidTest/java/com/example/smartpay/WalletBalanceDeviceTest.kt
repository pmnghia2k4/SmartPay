package com.example.smartpay

import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.*
import com.example.smartpay.notifications.NotificationEnvelope
import com.example.smartpay.notifications.NotificationIntake
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

class WalletBalanceDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.now()
    private val month = YearMonth.now().toString()
    private val owner = UUID.randomUUID().toString()

    private fun wallet(block: (WalletDatabase, String) -> Unit) {
        val name = "balance-test-${UUID.randomUUID()}.db"
        try { WalletDatabase(ctx, name).use { block(it, name) } } finally { ctx.deleteDatabase(name) }
    }

    @Test fun initialZeroPersistsPerAccountAndAdjustmentsDoNotCreateIncomeOrExpense() = wallet { db, name ->
        val empty = db.snapshot(month)
        assertTrue(empty.loaded && empty.needsOpeningBalance)
        db.setBalance(empty.balance, 0, true)
        assertThrows(StaleBalance::class.java) { db.setBalance(empty.balance, 0, true) }
        db.insert(Transaction(0, "Thu", 50_000, today.minusMonths(1), isIncome = true))
        db.insert(Transaction(0, "Chi", 20_000, today, needsReview = true))
        val before = db.snapshot(month)
        assertEquals(30_000L, before.balance.amount)
        db.setBalance(before.balance, 90_000, false)
        db.close()
        WalletDatabase(ctx, name).use { opened ->
            val after = opened.snapshot(month)
            assertFalse(after.needsOpeningBalance)
            assertEquals(90_000L, after.balance.amount)
            assertEquals(30_000L, after.balance.latest!!.previousBalance)
            assertEquals(2, after.balanceHistory.size)
            assertEquals(before.transactions, after.transactions)
            assertEquals(1, opened.pendingReviewCount(today))
            opened.deleteTransaction(after.transactions.first { !it.isIncome }.id)
            assertEquals(110_000L, opened.snapshot(month).balance.amount)
        }
        wallet { other, _ -> assertTrue(other.snapshot(month).needsOpeningBalance) }
    }

    @Test fun pendingBankNoticeProcessingAndReplayDeductOnceAndRejectStaleEdits() = wallet { db, _ ->
        db.setBalance(db.snapshot(month).balance, 500_000, true)
        val old = db.snapshot(month).balance
        val inbox = NotificationInbox(db)
        fun notification(key: String) = NotificationIntake.prepare(
            NotificationEnvelope("test.bank", key, System.currentTimeMillis(), 100, text = "TK ***123 -89.000 VND. Ref: ABC123456"), "Bank")
        inbox.stage(notification("original"))
        assertEquals(411_000L, db.snapshot(month).balance.amount)
        assertThrows(StaleBalance::class.java) { db.setBalance(old, 300_000, false) }
        inbox.processBatch(setOf("test.bank"))
        inbox.stage(notification("replay"))
        inbox.processBatch(setOf("test.bank"))
        assertEquals(411_000L, db.snapshot(month).balance.amount)
        assertEquals(1, db.snapshot(month).transactions.size)
    }

    @Test fun mirrorRetryCrossAccountRejectionAndBackupPreserveBothCheckpoints() = wallet { db, _ ->
        wallet { second, _ ->
            db.setBalance(db.snapshot(month).balance, 2_000_000, true)
            db.insert(Transaction(0, "Thu", 600_000, today, isIncome = true))
            db.setBalance(db.snapshot(month).balance, 1_500_000, false)
            db.insert(Transaction(0, "Chi", 250_000, today))
            val sent = WalletSyncStore(db)
            val received = WalletSyncStore(second)
            for (kind in listOf(WalletSyncStore.TRANSACTIONS, WalletSyncStore.BALANCES)) {
                val batch = sent.pending(kind, owner)
                assertEquals(2, batch.length())
                assertThrows(IllegalArgumentException::class.java) { received.receive(kind, batch, "other") }
                received.receive(kind, batch, owner)
                received.receive(kind, batch, owner)
                sent.acknowledge(kind, batch)
            }
            assertFalse(sent.dirty())
            assertFalse(received.dirty())
            assertEquals(1_250_000L, second.snapshot(month).balance.amount)
            assertEquals(db.snapshot(month).balanceHistory, second.snapshot(month).balanceHistory)
        }
        val bytes = WalletBackupCodec.encode(WalletBackupStore(db).snapshot())
        wallet { restored, _ ->
            WalletBackupStore(restored).restoreToEmpty(WalletBackupCodec.decode(bytes))
            assertEquals(db.snapshot(month).balance, restored.snapshot(month).balance)
            assertEquals(2, WalletSyncStore(restored).pending(WalletSyncStore.BALANCES, owner).length())
        }
    }

    @Test fun v7LedgerRemainsIntactAndCanBeReconciledExactlyOnce() = wallet { db, name ->
        db.insert(Transaction(0, "Chi cũ", 60_000, today))
        val rows = db.snapshot(month).transactions
        db.writableDatabase.execSQL("DROP TABLE wallet_balances")
        db.writableDatabase.version = 7
        db.close()
        WalletDatabase(ctx, name).use { upgraded ->
            val old = upgraded.snapshot(month)
            assertFalse(old.needsOpeningBalance)
            assertEquals(-60_000L, old.balance.amount)
            upgraded.setBalance(old.balance, 500_000, false)
            assertEquals(500_000L, upgraded.snapshot(month).balance.amount)
            assertEquals(rows, upgraded.snapshot(month).transactions)
        }
    }
}
