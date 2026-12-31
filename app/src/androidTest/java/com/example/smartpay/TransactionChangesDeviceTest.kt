package com.example.smartpay

import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.*
import com.example.smartpay.notifications.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

class TransactionChangesDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.now()
    private val month = YearMonth.now().toString()
    private val owner = UUID.randomUUID().toString()
    private fun withWallet(block: (WalletDatabase) -> Unit) {
        val name = "change-test-${UUID.randomUUID()}.db"
        try { WalletDatabase(ctx, name).use(block) } finally { ctx.deleteDatabase(name) }
    }

    @Test fun editKeepsOriginalBankIdentityAndRecalculatesBothMonths() = withWallet { db ->
        val inbox = NotificationInbox(db)
        fun notification(key: String) = NotificationIntake.prepare(
            NotificationEnvelope("test.bank", key, System.currentTimeMillis(), 100, text = "TK ***123 -89.000 VND. Ref: ABC123456"), "Bank")
        inbox.stage(notification("first"))
        inbox.processBatch(setOf("test.bank"))
        val original = db.snapshot(month).transactions.single()
        val previous = today.withDayOfMonth(1).minusDays(1)
        val draft = TransactionDraft("qa", "Sửa ngày và số tiền", 120000, previous, null, income = true)
        db.applyChange(TransactionChange.Edit(original, draft))
        assertThrows(StaleTransaction::class.java) { db.applyChange(TransactionChange.Edit(original, draft)) }
        inbox.stage(notification("replay"))
        inbox.processBatch(setOf("test.bank"))
        val rows = db.snapshot(month).transactions
        val edited = rows.single()
        assertEquals(original.id, edited.id)
        assertEquals(original.source, edited.source)
        assertEquals(draft.title, edited.title)
        assertEquals(0L, rows.inMonth(today).expenseTotal())
        assertEquals(120000L, rows.inMonth(previous).incomeTotal())
        assertEquals(120000L, inbox.health().recentSaved.first().bookedAmount)
        assertEquals(1, inbox.health().duplicate)
        assertEquals(0, db.pendingReviewCount(today))
    }

    @Test fun pairingAndUnpairingSyncAndRestoreBothDirectionsAndFee() = withWallet { db ->
        withWallet { remote ->
            db.insert(Transaction(0,"Chi A",102000,today,SpendingCategory.FOOD,needsReview = true),"source-a")
            db.insert(Transaction(0,"Nhận B",100000,today,isIncome = true),"source-b")
            val rows = db.snapshot(month).transactions
            val debit = rows.first { !it.isIncome }
            val credit = rows.first { it.isIncome }
            assertThrows(IllegalArgumentException::class.java) { db.applyChange(TransactionChange.PairTransfer(debit,credit,0)) }
            assertEquals(1, db.pendingReviewCount(today))
            db.applyChange(TransactionChange.PairTransfer(debit, credit, 2000))
            val pair = db.snapshot(month).transactions
            assertNotNull(pair.first().transferId)
            assertEquals(pair.first().transferId, pair.last().transferId)
            assertEquals(0, db.pendingReviewCount(today))
            assertEquals(0L, pair.incomeTotal())
            assertEquals(2000L, pair.expenseTotal())
            assertThrows(IllegalStateException::class.java) { db.deleteTransaction(debit.id) }
            val local = WalletSyncStore(db)
            val target = WalletSyncStore(remote)
            val tx = WalletSyncStore.TRANSACTIONS
            fun mirror() {
                val batch = local.pending(tx, owner)
                assertEquals(2, batch.length())
                target.receive(tx, batch, owner)
                target.receive(tx, batch, owner)
                local.acknowledge(tx, batch)
            }
            mirror()
            assertEquals(2000L, remote.snapshot(month).transactions.expenseTotal())
            assertEquals(0, remote.pendingReviewCount(today))
            withWallet { restored ->
                val backup = WalletBackupCodec.decode(WalletBackupCodec.encode(WalletBackupStore(db).snapshot()))
                WalletBackupStore(restored).restoreToEmpty(backup)
                assertEquals(pair, restored.snapshot(month).transactions)
            }
            db.applyChange(TransactionChange.Unpair(pair.first()))
            assertEquals(rows, db.snapshot(month).transactions)
            mirror()
            assertEquals(1, remote.pendingReviewCount(today))
            assertEquals(102000L, remote.snapshot(month).transactions.expenseTotal())
            assertEquals(100000L, remote.snapshot(month).transactions.incomeTotal())
        }
    }

    @Test fun refundAndSeparateFeeRemainNetExpensesFromIntakeThroughSync() = withWallet { db ->
        val inbox = NotificationInbox(db)
        fun receipt(text: String, key: String) = NotificationIntake.prepare(
            NotificationEnvelope("test.bank",key,100,100,text = text), "Test")
        inbox.stage(receipt("TK **001 đã hoàn tiền +20.000 VND. Ref: R000001", "r") +
            receipt("TK **001 thu phí: -3.000 VND. Ref: F000001", "f"))
        val temp = transactionsForTotals(emptyList(), inbox.provisionalTransactions())
        assertEquals(0L, temp.incomeTotal())
        assertEquals(-17000L, temp.expenseTotal())
        assertEquals(2, inbox.processBatch(setOf("test.bank")))
        val saved = db.snapshot(month).transactions
        assertEquals(setOf(MovementType.REFUND, MovementType.FEE), saved.map { it.type }.toSet())
        assertEquals(-17000L, saved.expenseTotal())
        assertEquals(0L, saved.incomeTotal())
        withWallet { remote ->
            val kind = WalletSyncStore.TRANSACTIONS
            WalletSyncStore(remote).receive(kind, WalletSyncStore(db).pending(kind, owner), owner)
            assertEquals(-17000L, remote.snapshot(month).transactions.expenseTotal())
        }
    }

    @Test fun partialPairFailureRollsBackBothSides() = withWallet { db ->
        db.insert(Transaction(0, "Chi", 99000, today))
        db.insert(Transaction(0, "Thu", 99000, today, isIncome = true))
        val initial = db.snapshot(month).transactions
        db.writableDatabase.execSQL("CREATE TRIGGER refuse_pair BEFORE UPDATE ON transactions WHEN NEW.income=1 BEGIN SELECT RAISE(ABORT,'test'); END")
        val change = TransactionChange.PairTransfer(initial.first { !it.isIncome },initial.first { it.isIncome },0L)
        assertTrue(runCatching { db.applyChange(change) }.isFailure)
        assertEquals(initial, db.snapshot(month).transactions)
    }
}
