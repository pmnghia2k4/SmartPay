package com.example.smartpay

import com.example.smartpay.data.*
import com.example.smartpay.notifications.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class ProvisionalTotalsTest {
    private val zone = ZoneId.of("Asia/Ho_Chi_Minh")
    private val day = LocalDate.of(2026, 11, 18)
    private fun entry(id: String, state: ImportState = ImportState.REVIEW, date: LocalDate = day) = ImportEntry(
        id, "receipt-$id", "bank", "Bank", date.atStartOfDay(zone).toInstant().toEpochMilli(), "notification-$id",
        "fingerprint", "dedupe-$id", false, 50_000L, false, null, state, "")
    private fun select(vararg entries: ImportEntry) = selectProvisionalTransactions(entries.toList(), emptySet(), emptySet(), emptySet(), zone)

    @Test fun unclassifiedPendingAndReviewAmountsContributeWithTheirCorrectDirection() {
        val provisional = select(entry("expense"), entry("income", ImportState.PENDING).copy(amount = 200_000, isIncome = true))
        val totals = transactionsForTotals(emptyList(), provisional)
        assertEquals(50_000L, totals.expenseTotal())
        assertEquals(200_000L, totals.incomeTotal())
        assertEquals(150_000L, totals.incomeTotal() - totals.expenseTotal())
        assertTrue(totals.all { it.category == null })
    }

    @Test fun unreadableAmountsAndTerminalStatesNeverBecomeProvisionalMoney() {
        val excluded = listOf(entry("masked").copy(amount = null, dedupeKey = null), entry("zero").copy(amount = 0),
            entry("negative").copy(amount = -1), entry("no-key").copy(dedupeKey = null)) +
            listOf(ImportState.SAVED, ImportState.IGNORED, ImportState.DUPLICATE).map { entry(it.name, it) }
        assertTrue(select(*excluded.toTypedArray()).isEmpty())
    }

    @Test fun groupedCopiesAndReferenceCorrectionsCountOnlyOneCandidateDeterministically() {
        val first = entry("a").copy(hasReference = true, referenceKey = "ref")
        val copy = first.copy(id = "b")
        val changed = first.copy(id = "c", dedupeKey = "changed", amount = 75_000)
        assertEquals(listOf("a"), select(changed, copy, first).map { it.importId })
        assertEquals(50_000L, select(first, copy, changed).sumOf { it.amount })
        assertEquals(1, select(entry("x"), entry("y").copy(dedupeKey = "dedupe-x")).size)
    }

    @Test fun savedDismissedAndManuallyResolvedKeysCannotBeCountedAgain() {
        val rows = listOf(entry("saved"), entry("deleted"), entry("resolved"), entry("resolved-deleted"),
            entry("changed").copy(hasReference = true, referenceKey = "saved-ref"), entry("new"))
        val result = selectProvisionalTransactions(rows, setOf("dedupe-saved", "review:resolved"),
            setOf("dedupe-deleted", "review:resolved-deleted"), setOf("saved-ref"), zone)
        assertEquals(listOf("new"), result.map { it.importId })
    }

    @Test fun distinctEventsWithSameUnreferencedTextRemainProvisionalUntilReviewed() {
        // Equal amounts/text alone cannot prove two payments are duplicates.
        val result = select(entry("first"), entry("second").copy(notificationKey = "notification-first"))
        assertEquals(100_000L, result.sumOf { it.amount })
    }

    @Test fun pendingDatesUseTheSameLocalMonthAsSavedTransactions() {
        val boundary = entry("boundary").copy(postTime = java.time.Instant.parse("2026-10-31T18:00:00Z").toEpochMilli())
        assertEquals(LocalDate.of(2026, 11, 1), select(boundary).single().date)
        val totals = transactionsForTotals(emptyList(), select(boundary, entry("old", date = day.minusMonths(1))))
        assertEquals(50_000L, totals.inMonth(day).expenseTotal())
    }

    @Test fun summariesIncludeUnclassifiedMoneyWithoutPretendingItsCategoryIsConfirmed() {
        val saved = listOf(Transaction(1, "Saved", 20_000, day, needsReview = true))
        val provisional = select(entry("unclassified"), entry("food").copy(amount = 90_000, category = SpendingCategory.FOOD),
            entry("old", date = day.minusMonths(1)))
        val summary = summarizeMonth(transactionsForTotals(saved, provisional), YearMonth.from(day), mapOf(SpendingCategory.FOOD to 100_000L))
        assertEquals(3, summary.count)
        assertEquals(160_000L, summary.expense)
        assertEquals(70_000L, summary.uncategorized)
        assertEquals(1, summary.review)
        val food = summary.categories.first { it.category == SpendingCategory.FOOD }
        assertEquals(BudgetStatus.NEAR_LIMIT, budgetStatus(food.spent, food.limit))
        assertEquals(1, saved.size)
    }
}
