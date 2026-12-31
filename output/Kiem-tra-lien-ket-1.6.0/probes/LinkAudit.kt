package com.example.smartpay

import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.*
import com.example.smartpay.notifications.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

class LinkAudit {
    private val runner get() = InstrumentationRegistry.getInstrumentation()
    private val day = LocalDate.now()
    private val month = YearMonth.from(day)
    private val food = SpendingCategory.FOOD
    private val study = requireNotNull(SpendingCategory.custom("Học tập"))
    private fun probe(line: String) = runner.sendStatus(2, Bundle().apply { putString("stream", "AUDIT $line\n") })
    private fun testDb(block: (WalletDatabase) -> Unit) {
        val ctx = runner.targetContext
        check(ctx.packageName == "com.example.smartpay.qa")
        val name = "link-audit-${UUID.randomUUID()}.db"
        try { WalletDatabase(ctx, name).use(block) } finally { ctx.deleteDatabase(name) }
    }
    private fun WalletDatabase.read() = snapshot(month.toString())
    private fun WalletSnapshot.totals() = transactionsForTotals(transactions, provisionalTransactions)
    private fun WalletSnapshot.summary() = summarizeMonth(totals(), month, budgets)
    private fun WalletSnapshot.step() = nextSpendingStep(transactions, budgets, budgetHistory, ImportHealth(),
        ImportSettings(), true, true, day)

    @Test fun balanceAdjustmentWithLocalReviewAndSecondDevice() = testDb { db ->
        db.setBalance(db.read().balance, 1_000_000, true)
        val now = System.currentTimeMillis()
        val notice = NotificationEnvelope("test.bank", "group", now, now, isGroupSummary = true,
            lines = listOf("TK123 -100.000 VND. ND: thanh toan"))
        val entry = NotificationIntake.prepare(notice, "Test Bank").single()
        val inbox = NotificationInbox(db)
        inbox.stage(listOf(entry))
        val pending = db.read()
        assertEquals(1, inbox.health().review)
        assertEquals(900_000L, pending.balance.amount)
        assertEquals(100_000L, pending.summary().expense)
        assertEquals(pending.summary().expense, forecastSpending(day, pending.totals(), pending.budgets).spent)
        db.setBalance(pending.balance, 1_000_000, false)
        val adjusted = db.read().balance.amount
        testDb { peer ->
            val outbox = WalletSyncStore(db)
            val other = WalletSyncStore(peer)
            for (kind in listOf(WalletSyncStore.TRANSACTIONS, WalletSyncStore.BALANCES)) {
                other.receive(kind, outbox.pending(kind, "qa"), "qa")
            }
            val remote = peer.read().balance.amount
            inbox.dismiss(entry.id)
            val final = db.read()
            probe("before=${pending.balance.amount} adjusted=$adjusted mirror=$remote dismissed=${final.balance.amount} expense=${final.summary().expense}")
            assertEquals(0L, final.summary().expense)
        }
    }

    @Test fun reviewReclassificationAndBudgetAdvice() = testDb { db ->
        db.setBalance(db.read().balance, 1_000_000, true)
        db.setBudget(month.toString(), food, 100_000)
        db.setBudget(month.toString(), study, 600_000)
        db.saveDraft(TransactionDraft("learn", "Cà phê lớp vẽ", 95_000L, day, food, false,
            categoryChoice = CategoryChoice.SUGGESTION))
        val a = db.read()
        val x = a.summary()
        assertEquals(0, a.personal.exampleCount)
        assertEquals(1, db.pendingReviewCount(day))
        assertEquals(LoopAction.REVIEW_CATEGORIES, a.step().action)
        val priorAdvice = BudgetAdvice(day, x)
        assertTrue(db.confirmCategory(a.transactions.single().id, study))
        val b = db.read()
        val y = b.summary()
        assertEquals(1, b.personal.exampleCount)
        assertEquals(0, db.pendingReviewCount(day))
        assertEquals(x.expense, y.expense)
        assertEquals(a.balance.amount, b.balance.amount)
        assertEquals(905_000L, b.balance.amount)
        assertEquals(x.budgetRemaining, y.budgetRemaining)
        assertEquals(0L, b.transactions.spentIn(food))
        assertEquals(95_000L, b.transactions.spentIn(study))
        assertEquals(y.expense, forecastSpending(day, b.totals(), b.budgets).spent)
        probe("pendingPriority=${priorAdvice.priority?.category?.name} confirmedPriority=${BudgetAdvice(day,y).priority?.category?.name} wallet=${b.balance.amount} total=${y.expense}")
        db.deleteTransaction(b.transactions.single().id)
        assertEquals(1_000_000L, db.read().balance.amount)
        assertEquals(0, db.read().personal.exampleCount)
        assertEquals(0L, db.read().summary().expense)
    }

    @Test fun priorMonthWithoutAnyBudget() = testDb { db ->
        val oldDay = day.minusMonths(1)
        db.saveDraft(TransactionDraft("past", "Bữa trưa", 45_000L, oldDay, null, false))
        db.setBudget(month.toString(), food, 300_000)
        val w = db.read()
        val old = YearMonth.from(oldDay)
        val before = summarizeMonth(w.transactions, old, emptyMap())
        val reviewed = filteredTransactions(w.transactions, TransactionFilter.REVIEW, old, null)
        val canConfirm = db.confirmCategory(reviewed.single().id, food)
        probe("previousMonthReview=${before.review} canConfirmUsingCurrentMonth=$canConfirm nextStep=${w.step().action} priorMonthBudget=${w.budgetHistory[old.toString()]}")
        assertEquals(0L, w.summary().expense)
        assertEquals(45000L, before.expense)
        assertFalse(canConfirm)
    }

    @Test fun reviewFilterAfterRefundShortcut() = testDb { db ->
        db.setBudget(month.toString(), food, 300_000)
        db.insert(Transaction(0,"pending",120_000,day,food,needsReview=true))
        db.insert(Transaction(0,"refund",20_000,day,isIncome=true,type=MovementType.REFUND))
        val w = db.read()
        val banner = filteredTransactions(w.transactions, TransactionFilter.REFUND, month, null).count { it.requiresReview }
        val clicked = filteredTransactions(w.transactions, TransactionFilter.REVIEW, month, null).size
        probe("refundReviewBanner=$banner afterClick=$clicked dayCount=${db.pendingReviewCount(day)} netExpense=${w.summary().expense}")
        assertEquals(100000L, w.summary().expense)
        assertEquals(w.summary().review, db.pendingReviewCount(day))
    }
}
