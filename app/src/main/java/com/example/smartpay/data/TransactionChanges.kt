package com.example.smartpay.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.abs

sealed class TransactionChange(val original: Transaction) {
    class Edit(row: Transaction, val draft: TransactionDraft) : TransactionChange(row)
    class PairTransfer(row: Transaction, val other: Transaction, val fee: Long) : TransactionChange(row)
    class Unpair(row: Transaction) : TransactionChange(row)
    class LinkRefund(row: Transaction, val purchase: Transaction?) : TransactionChange(row)
}

internal fun Transaction.canRefund(purchase: Transaction, returned: Long): Boolean =
    type == MovementType.REFUND && isIncome && amount > 0 && id != purchase.id &&
        purchase.type == MovementType.NORMAL && !purchase.isIncome && purchase.category != null &&
        !purchase.requiresReview && !purchase.date.isAfter(date) && returned >= 0 &&
        amount <= purchase.amount - returned

internal fun List<Transaction>.refundCandidates(refund: Transaction, allowed: List<SpendingCategory>): List<Transaction> {
    val returned = filter { it.type == MovementType.REFUND && it.refundForId != null && it.id != refund.id }
        .groupBy { it.refundForId }.mapValues { (_, rows) -> rows.sumOf { it.amount } }
    return filter { it.category in allowed && refund.canRefund(it, returned[it.id] ?: 0L) }
        .sortedWith(compareByDescending<Transaction> { it.amount == refund.amount }.thenByDescending { it.date }.thenByDescending { it.id })
}

internal class StaleTransaction : IllegalStateException()

// The user supplies the exact fee included in the debit. A separate fee notification is its own expense.
internal fun Transaction.canPairWith(other: Transaction, fee: Long): Boolean {
    if (type != MovementType.NORMAL || other.type != MovementType.NORMAL || id == other.id ||
        isIncome == other.isIncome || fee < 0 || abs(ChronoUnit.DAYS.between(date, other.date)) > 1) return false
    val debit = if (isIncome) other else this
    val credit = if (isIncome) this else other
    return debit.amount - credit.amount == fee
}

internal fun readTransactions(db: SQLiteDatabase, where: String = "1", args: Array<String>? = null): List<Transaction> =
    db.rawQuery("""SELECT id,title,amount,date,category,income,review,source,learning_key,personal_matches,
        movement_type,transfer_id,transfer_fee,notified_at,
        (SELECT p.id FROM transactions p WHERE p.dedupe_key=transactions.refund_for AND p.movement_type='NORMAL' AND p.income=0)
        FROM transactions WHERE $where ORDER BY date DESC,id DESC""", args).use { c ->
        buildList {
            while (c.moveToNext()) add(Transaction(
                c.getLong(0), c.getString(1), c.getLong(2), LocalDate.parse(c.getString(3)),
                c.getString(4)?.let(SpendingCategory::valueOf), c.getInt(5) == 1, c.getInt(6) == 1,
                c.getString(7), c.getString(8), c.getInt(9), MovementType.valueOf(c.getString(10)),
                c.getString(11), c.getLong(12), if (c.isNull(13)) null else c.getLong(13),
                if (c.isNull(14)) null else c.getLong(14)))
        }
    }

internal fun WalletDatabase.saveDraft(draft: TransactionDraft, original: Transaction? = null) = writableDatabase.transaction {
    if (original != null) {
        require(original.transferId == null)
        requireCurrent(original)
        requireNoRefundLink(original.id)
    }
    val ordinaryExpense = draft.type == MovementType.NORMAL && !draft.income
    val acceptsCategory = ordinaryExpense || draft.type == MovementType.FEE || draft.type == MovementType.REFUND
    val month = java.time.YearMonth.from(draft.date).toString()
    val hasLimits = rawQuery("SELECT 1 FROM budgets WHERE month=? AND amount>0 AND category<>'OTHER' LIMIT 1",
        arrayOf(month)).use { it.moveToFirst() }
    require(draft.valid(LocalDate.now(), allowUncategorized = !hasLimits || original != null))
    val category = if (acceptsCategory) fundedCategory(draft.date, draft.category) else null
    if (original != null && acceptsCategory && draft.category != null && category == null) throw StaleTransaction()
    val row = Transaction(0, draft.title.trim(), draft.amount, draft.date, category, draft.income,
        needsReview = draft.requiresReview(category, original), type = draft.type)
    if (original == null) {
        this@saveDraft.insert(row, "manual:${draft.requestId}")
    } else {
        // A correction is an UPDATE, preserving the event identity, bank source and sync record.
        val values = ContentValues().apply {
            put("title", row.title); put("amount", row.amount); put("date", row.date.toString())
            put("income", row.isIncome); put("category", row.category?.name); put("review", row.needsReview)
            put("movement_type", row.type.name)
            putNull("refund_for")
            if (row.title != original.title) putNull("learning_key")
            put("personal_matches", 0)
        }
        check(update("transactions", values, "id=?", arrayOf(original.id.toString())) == 1)
    }
    Unit
}

private fun SQLiteDatabase.requireCurrent(row: Transaction) {
    if (readTransactions(this, "id=?", arrayOf(row.id.toString())).singleOrNull() != row) throw StaleTransaction()
}

internal fun SQLiteDatabase.requireNoRefundLink(id: Long) {
    val linked = rawQuery("""SELECT 1 FROM transactions t WHERE t.id=? AND
        (EXISTS (SELECT 1 FROM transactions r WHERE r.refund_for=t.dedupe_key)
        OR EXISTS (SELECT 1 FROM transactions p WHERE p.dedupe_key=t.refund_for AND p.movement_type='NORMAL' AND p.income=0))""",
        arrayOf(id.toString())).use { it.moveToFirst() }
    if (linked) throw StaleTransaction()
}

internal fun WalletDatabase.applyChange(change: TransactionChange) = writableDatabase.transaction {
    val first = change.original
    when (change) {
        is TransactionChange.Edit -> this@applyChange.saveDraft(change.draft, first)
        is TransactionChange.LinkRefund -> {
            requireCurrent(first)
            require(first.type == MovementType.REFUND && first.isIncome)
            val purchase = change.purchase
            val values = ContentValues()
            if (purchase == null) {
                require(first.refundForId != null)
                values.putNull("refund_for")
                values.putNull("category")
            } else {
                requireCurrent(purchase)
                val key = rawQuery("SELECT dedupe_key FROM transactions WHERE id=?", arrayOf(purchase.id.toString()))
                    .use { check(it.moveToFirst()); it.getString(0) }
                val returned = rawQuery("SELECT coalesce(sum(amount),0) FROM transactions WHERE refund_for=? AND id<>?",
                    arrayOf(key, first.id.toString())).use { it.moveToFirst(); it.getLong(0) }
                if (!first.canRefund(purchase, returned) ||
                    this@applyChange.fundedCategory(first.date, purchase.category) == null) throw StaleTransaction()
                values.put("refund_for", key)
                values.put("category", requireNotNull(purchase.category).name)
            }
            values.put("review", 0)
            check(update("transactions", values, "id=?", arrayOf(first.id.toString())) == 1)
        }
        is TransactionChange.PairTransfer -> {
            val second = change.other
            require(first.canPairWith(second, change.fee))
            requireCurrent(first)
            requireCurrent(second)
            requireNoRefundLink(first.id)
            requireNoRefundLink(second.id)
            val pair = UUID.randomUUID().toString()
            for (row in listOf(first, second)) {
                // Keep the previous category and review flag so unlinking is lossless.
                val values = ContentValues().apply {
                    put("movement_type", MovementType.INTERNAL.name)
                    put("transfer_id", pair)
                    put("transfer_fee", if (row.isIncome) 0L else change.fee)
                }
                check(update("transactions", values, "id=?", arrayOf(row.id.toString())) == 1)
            }
        }
        is TransactionChange.Unpair -> {
            requireCurrent(first)
            val pair = requireNotNull(first.transferId)
            val restored = ContentValues().apply {
                put("movement_type", MovementType.NORMAL.name)
                putNull("transfer_id")
                put("transfer_fee", 0)
            }
            // Also allow recovering a lone side if the other device deleted its counterpart.
            check(update("transactions", restored, "transfer_id=?", arrayOf(pair)) in 1..2)
        }
    }
}
