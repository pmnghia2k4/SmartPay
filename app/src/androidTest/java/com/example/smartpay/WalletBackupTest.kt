package com.example.smartpay

import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.*
import com.example.smartpay.notifications.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.util.UUID

class WalletBackupTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val date = LocalDate.of(2026, 11, 17)
    private fun databases(test: (WalletDatabase, WalletDatabase) -> Unit) {
        val names = listOf("backup-source-${UUID.randomUUID()}.db", "backup-target-${UUID.randomUUID()}.db")
        val source = WalletDatabase(context, names[0])
        val target = WalletDatabase(context, names[1])
        try { test(source, target) } finally { source.close(); target.close(); names.forEach { context.deleteDatabase(it) } }
    }
    private fun entries(index: Int) = NotificationIntake.prepare(NotificationEnvelope("test.bank", "notice-$index", 1000L + index, 1000L + index,
        text = "TK123 -50000 VND. Ma GD: FT${index.toString().padStart(10, '0')}"), "Test Bank")
    private fun seed(db: WalletDatabase) {
        db.insert(Transaction(0, "Lương", 8_000_000, date, isIncome = true))
        db.setBudget("2026-10", SpendingCategory.FOOD, 900_000)
        db.setBudget("2026-11", SpendingCategory.FOOD, 1_000_000)
        val inbox = NotificationInbox(db)
        inbox.stage(entries(1) + entries(2))
        inbox.processBatch(setOf("test.bank"))
        val deleted = db.snapshot("2026-11").transactions.first { !it.isIncome }
        db.deleteTransaction(deleted.id)
        inbox.stage(entries(3))
    }
    @Test fun restoreKeepsAllMonthsPendingQueueAndDeletionKeys() = databases { source, target ->
        seed(source)
        val backup = WalletBackupCodec.decode(WalletBackupCodec.encode(WalletBackupStore(source).snapshot()))
        WalletBackupStore(target).restoreToEmpty(backup)
        assertEquals(source.snapshot("2026-10"), target.snapshot("2026-10"))
        assertEquals(source.snapshot("2026-11"), target.snapshot("2026-11"))
        assertEquals(NotificationInbox(source).health(), NotificationInbox(target).health())
        assertTrue(target.wasDismissed(entries(1).single().dedupeKey!!) || target.wasDismissed(entries(2).single().dedupeKey!!))
        val inbox = NotificationInbox(target)
        inbox.stage(entries(1) + entries(2) + entries(3))
        inbox.processBatch(setOf("test.bank"))
        assertEquals(3, target.snapshot("2026-11").transactions.size)
        assertEquals(100_000L, target.snapshot("2026-11").transactions.expenseTotal())
    }
    @Test fun refusesSecondRestoreAndPreservesExistingWallet() = databases { source, target ->
        seed(source)
        val backup = WalletBackupStore(source).snapshot()
        WalletBackupStore(target).restoreToEmpty(backup)
        val before = target.snapshot("2026-11")
        assertThrows(BackupException::class.java) { WalletBackupStore(target).restoreToEmpty(backup) }
        assertEquals(before, target.snapshot("2026-11"))
    }

    @Test fun restoredLegacyReceiptWithoutAnAmountOrReferenceIsRemoved() = databases { source, target ->
        seed(source)
        val empty = entries(30).single().copy(state = ImportState.REVIEW, amount = null,
            hasReference = false, dedupeKey = null, referenceKey = null)
        NotificationInbox(source).stage(listOf(empty))
        val backup = WalletBackupCodec.decode(WalletBackupCodec.encode(WalletBackupStore(source).snapshot()))
        WalletBackupStore(target).restoreToEmpty(backup)
        val inbox = NotificationInbox(target)
        assertNull(inbox.entry(empty.id))
        assertEquals(0, inbox.health().review)
        assertEquals(source.snapshot("2026-11"), target.snapshot("2026-11"))
    }
    @Test fun rechecksEmptyWalletAfterPreviewEvenWithOnlyBudgetData() = databases { source, target ->
        seed(source)
        val previewed = WalletBackupStore(source).snapshot()
        target.setBudget("2026-11", SpendingCategory.HOUSING, 5_000_000)
        assertThrows(BackupException::class.java) { WalletBackupStore(target).restoreToEmpty(previewed) }
        assertEquals(mapOf(SpendingCategory.HOUSING to 5_000_000L), target.snapshot("2026-11").budgets)
        assertTrue(target.snapshot("2026-11").transactions.isEmpty())
    }
    @Test fun interruptedRestoreRollsBackEveryTableAndCanRetry() = databases { source, target ->
        seed(source)
        val backup = WalletBackupStore(source).snapshot()
        target.writableDatabase.execSQL("CREATE TRIGGER fail_restore BEFORE INSERT ON notification_inbox BEGIN SELECT RAISE(ABORT,'simulated full storage'); END")
        assertTrue(runCatching { WalletBackupStore(target).restoreToEmpty(backup) }.isFailure)
        assertTrue(target.snapshot("2026-11").transactions.isEmpty())
        assertTrue(target.snapshot("2026-11").budgets.isEmpty())
        assertEquals(0, NotificationInbox(target).health().received)
        assertFalse(target.wasDismissed(entries(1).single().dedupeKey!!))
        assertFalse(target.wasDismissed(entries(2).single().dedupeKey!!))
        target.writableDatabase.execSQL("DROP TRIGGER fail_restore")
        WalletBackupStore(target).restoreToEmpty(backup)
        assertEquals(source.snapshot("2026-11"), target.snapshot("2026-11"))
    }
}
