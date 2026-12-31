package com.example.smartpay.data

import com.example.smartpay.notifications.ImportEntry
import com.example.smartpay.notifications.ImportState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** An inbox amount included in totals while its original review state stays intact. */
data class ProvisionalTransaction(
    val importId: String,
    val amount: Long,
    val date: LocalDate,
    val category: SpendingCategory?,
    val isIncome: Boolean,
    val type: MovementType = MovementType.NORMAL
)

internal fun selectProvisionalTransactions(
    entries: List<ImportEntry>,
    savedKeys: Set<String>,
    dismissedKeys: Set<String>,
    savedReferences: Set<String>,
    zone: ZoneId = ZoneId.systemDefault()
): List<ProvisionalTransaction> {
    val seenKeys = mutableSetOf<String>()
    val seenReferences = mutableSetOf<String>()
    return entries.sortedWith(compareBy<ImportEntry> { it.postTime }.thenBy { it.id }).mapNotNull { entry ->
        if (entry.state != ImportState.PENDING && entry.state != ImportState.REVIEW) return@mapNotNull null
        if (entry.relatedEntry != null) return@mapNotNull null
        // Intake supplies amount and direction together. A masked/ambiguous amount must not become zero or an assumed expense.
        val amount = entry.amount?.takeIf { it > 0 } ?: return@mapNotNull null
        val key = entry.dedupeKey ?: return@mapNotNull null
        val reviewKey = "review:${entry.id}"
        if (key in savedKeys || key in dismissedKeys || reviewKey in savedKeys || reviewKey in dismissedKeys) return@mapNotNull null
        val reference = entry.referenceKey
        if (reference != null && (reference in savedReferences || reference in seenReferences)) return@mapNotNull null
        if (!seenKeys.add(key)) return@mapNotNull null
        reference?.let(seenReferences::add)
        ProvisionalTransaction(entry.id, amount, Instant.ofEpochMilli(entry.postTime).atZone(zone).toLocalDate(),
            if (entry.isIncome) null else entry.category, entry.isIncome, entry.type)
    }
}

/** Calculation input only; provisional rows have no database ID and must not be used as editable history rows. */
fun transactionsForTotals(saved: List<Transaction>, provisional: List<ProvisionalTransaction>): List<Transaction> =
    saved + provisional.map { Transaction(0, "Chờ xác nhận", it.amount, it.date, it.category, it.isIncome, type = it.type) }
