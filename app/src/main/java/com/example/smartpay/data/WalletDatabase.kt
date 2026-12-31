package com.example.smartpay.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.LocalDate
import java.time.YearMonth
import androidx.core.database.sqlite.transaction

/** All calls are serialized on the repository's IO queue. No seeded data. */
class WalletDatabase(context: Context, name: String = "smartpay.db") : SQLiteOpenHelper(context, name, null, 9) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE transactions (
            id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, amount INTEGER NOT NULL CHECK(amount > 0),
            date TEXT NOT NULL, category TEXT, income INTEGER NOT NULL, review INTEGER NOT NULL,
            source TEXT NOT NULL, dedupe_key TEXT UNIQUE)""")
        db.execSQL("CREATE TABLE budgets (month TEXT NOT NULL, category TEXT NOT NULL, amount INTEGER NOT NULL, PRIMARY KEY(month, category))")
        db.execSQL("CREATE TABLE dismissed_events (dedupe_key TEXT PRIMARY KEY)")
        createInbox(db)
        addCardMatching(db)
        addPersonalization(db)
        addMovementTypes(db)
        createNotificationHistory(db)
        WalletSyncStore.install(db)
        installBalances(db)
        addReceiptDetails(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createInbox(db)
        if (oldVersion < 3) WalletSyncStore.install(db)
        if (oldVersion < 4) addCardMatching(db)
        if (oldVersion < 5) {
            createNotificationHistory(db)
            removeUnmatchableReviews(db)
        }
        if (oldVersion < 6) addPersonalization(db)
        if (oldVersion < 7) addMovementTypes(db)
        if (oldVersion < 8) installBalances(db)
        if (oldVersion < 9) addReceiptDetails(db)
    }

    private fun addReceiptDetails(db: SQLiteDatabase) {
        val columns = db.rawQuery("PRAGMA table_info(transactions)", null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(1)) }
        }
        if ("notified_at" !in columns) db.execSQL("ALTER TABLE transactions ADD COLUMN notified_at INTEGER")
        if ("refund_for" !in columns) db.execSQL("ALTER TABLE transactions ADD COLUMN refund_for TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS wallet_refunds ON transactions(refund_for) WHERE refund_for IS NOT NULL")
        backfillReceiptTimes(db)
    }

    private fun installBalances(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS wallet_balances (
            record_key TEXT PRIMARY KEY NOT NULL, amount INTEGER NOT NULL CHECK(amount BETWEEN 0 AND 999999999999),
            net_at_save INTEGER NOT NULL, previous_balance INTEGER)""")
        db.execSQL("""CREATE TRIGGER IF NOT EXISTS sync_balance_insert AFTER INSERT ON wallet_balances
            WHEN (SELECT applying FROM sync_control)=0 BEGIN
            INSERT INTO sync_records VALUES('wallet_balances',NEW.record_key,NEW.record_key,1,0); END""")
    }

    private fun addMovementTypes(db: SQLiteDatabase) {
        val columns = db.rawQuery("PRAGMA table_info(transactions)", null).use { rows ->
            buildSet { while (rows.moveToNext()) add(rows.getString(1)) }
        }
        if ("movement_type" !in columns) db.execSQL("ALTER TABLE transactions ADD COLUMN movement_type TEXT NOT NULL DEFAULT 'NORMAL'")
        if ("transfer_id" !in columns) db.execSQL("ALTER TABLE transactions ADD COLUMN transfer_id TEXT")
        if ("transfer_fee" !in columns) db.execSQL("ALTER TABLE transactions ADD COLUMN transfer_fee INTEGER NOT NULL DEFAULT 0")
        val hasInboxType = db.rawQuery("PRAGMA table_info(notification_inbox)", null).use { rows ->
            var found = false
            while (rows.moveToNext()) if (rows.getString(1) == "movement_type") found = true
            found
        }
        if (!hasInboxType) db.execSQL("ALTER TABLE notification_inbox ADD COLUMN movement_type TEXT NOT NULL DEFAULT 'NORMAL'")
        db.execSQL("CREATE INDEX IF NOT EXISTS wallet_pair ON transactions(transfer_id) WHERE transfer_id IS NOT NULL")
    }

    // Local-only features. Existing rows need no backfill and no change to sync keys.
    private fun addPersonalization(db: SQLiteDatabase) {
        for (table in listOf("transactions", "notification_inbox")) {
            val columns = db.rawQuery("PRAGMA table_info($table)", null).use { rows ->
                val name = rows.getColumnIndexOrThrow("name")
                buildSet { while (rows.moveToNext()) add(rows.getString(name)) }
            }
            if ("learning_key" !in columns) db.execSQL("ALTER TABLE $table ADD COLUMN learning_key TEXT")
            if ("personal_matches" !in columns)
                db.execSQL("ALTER TABLE $table ADD COLUMN personal_matches INTEGER NOT NULL DEFAULT 0")
        }
    }

    private fun createNotificationHistory(db: SQLiteDatabase) {
        // Older manually confirmed notifications can have their only known amount in the wallet.
        db.execSQL("""CREATE VIEW notification_history AS
            SELECT n.*, t.id AS booked_id,t.amount AS booked_amount,t.income AS booked_income
            FROM notification_inbox n LEFT JOIN transactions t ON t.id=COALESCE(
                (SELECT id FROM transactions WHERE dedupe_key='review:'||n.id),
                (SELECT id FROM transactions WHERE dedupe_key=n.dedupe_key),
                (SELECT b.id FROM notification_inbox p JOIN transactions b ON b.dedupe_key IN ('review:'||p.id,p.dedupe_key)
                    WHERE n.state='REVIEW' AND p.state='SAVED' AND (p.id=n.related_entry OR p.reference_key=n.reference_key)
                    ORDER BY p.posted_at DESC,p.id LIMIT 1))
            WHERE n.amount IS NOT NULL OR t.amount IS NOT NULL""")
    }

    companion object {
        // A local historical timestamp must never overwrite a newer edit on another device.
        internal fun backfillReceiptTimes(db: SQLiteDatabase) {
            db.execSQL("UPDATE sync_control SET applying=1")
            try {
                db.execSQL("""UPDATE transactions SET notified_at=coalesce(
                    (SELECT min(n.posted_at) FROM notification_inbox n WHERE n.state='SAVED'
                        AND n.dedupe_key=transactions.dedupe_key AND n.posted_at>0),
                    (SELECT n.posted_at FROM notification_inbox n WHERE n.state='SAVED'
                        AND n.id=substr(transactions.dedupe_key,8) AND n.posted_at>0 AND transactions.dedupe_key LIKE 'review:%')
                    ) WHERE notified_at IS NULL""")
            } finally { db.execSQL("UPDATE sync_control SET applying=0") }
        }

        internal fun removeUnmatchableReviews(db: SQLiteDatabase) {
            db.execSQL("""DELETE FROM notification_inbox WHERE state='REVIEW' AND amount IS NULL
                AND reference_key IS NULL AND related_entry IS NULL AND dedupe_key IS NULL
                AND NOT EXISTS (SELECT 1 FROM transactions WHERE dedupe_key='review:'||notification_inbox.id)""")
        }
    }

    private fun addCardMatching(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE notification_inbox ADD COLUMN card_notice INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE notification_inbox ADD COLUMN related_entry TEXT")
        db.execSQL("CREATE INDEX inbox_card_match ON notification_inbox(package_name,amount,income,posted_at)")
    }

    private fun createInbox(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE notification_inbox (
            id TEXT PRIMARY KEY, receipt_id TEXT NOT NULL, package_name TEXT NOT NULL, source TEXT NOT NULL,
            posted_at INTEGER NOT NULL, notification_key TEXT NOT NULL, fingerprint TEXT NOT NULL,
            dedupe_key TEXT, has_reference INTEGER NOT NULL, amount INTEGER, income INTEGER NOT NULL,
            category TEXT, state TEXT NOT NULL, reason TEXT NOT NULL, recovered INTEGER NOT NULL, reference_key TEXT)""")
        db.execSQL("CREATE INDEX inbox_state ON notification_inbox(state,posted_at)")
        db.execSQL("CREATE INDEX inbox_dedupe ON notification_inbox(dedupe_key)")
        db.execSQL("CREATE INDEX inbox_notification ON notification_inbox(notification_key,fingerprint)")
        db.execSQL("CREATE INDEX inbox_reference ON notification_inbox(reference_key)")
    }

    internal fun pendingReviewCount(day: LocalDate, through: LocalDate = day): Int =
        readableDatabase.rawQuery("""SELECT COUNT(*) FROM transactions WHERE date BETWEEN ? AND ? AND
            ((income=0 AND review=1 AND movement_type='NORMAL') OR (movement_type='REFUND' AND category IS NULL))""",
            arrayOf(day.toString(), through.toString())).use { it.moveToFirst(); it.getInt(0) }

    fun snapshot(month: String): WalletSnapshot = readableDatabase.transaction(exclusive = false) {
        val transactions = readTransactions(readableDatabase)
        val history = mutableMapOf<String, MutableMap<SpendingCategory, Long>>()
        // Older wallets and sync peers can still contain an OTHER limit. It is now only a transaction category.
        readableDatabase.rawQuery("SELECT month,category,amount FROM budgets WHERE category <> ?", arrayOf(SpendingCategory.OTHER.name)).use { cursor ->
            while (cursor.moveToNext()) history.getOrPut(cursor.getString(0)) { mutableMapOf() }[SpendingCategory.valueOf(cursor.getString(1))] = cursor.getLong(2)
        }
        val balances = rawQuery("SELECT record_key, amount, net_at_save, previous_balance FROM wallet_balances ORDER BY record_key DESC", null).use { rows ->
            buildList {
                while (rows.moveToNext()) add(BalanceChange(rows.getString(0), rows.getLong(1), rows.getLong(2),
                    if (rows.isNull(3)) null else rows.getLong(3)))
            }
        }
        val previous = rawQuery("SELECT 1 FROM sync_records LIMIT 1", null).use { it.moveToFirst() }
        WalletSnapshot(transactions, history[month].orEmpty(), history, NotificationInbox(this@WalletDatabase).provisionalTransactions(),
            balances, previous, loaded = true)
    }

    fun setBalance(expected: WalletBalance, target: Long, opening: Boolean) = writableDatabase.transaction {
        // Re-read in the same transaction so a bank notification or cloud refresh cannot be overwritten unnoticed.
        val current = snapshot(java.time.YearMonth.now().toString())
        if (expected.latest?.key != current.balance.latest?.key || expected.net != current.balance.net ||
            opening != current.needsOpeningBalance) throw StaleBalance()
        val entry = current.balance.checkpoint(target, opening)
        execSQL("INSERT INTO wallet_balances(record_key,amount,net_at_save,previous_balance) VALUES(?,?,?,?)",
            arrayOf(entry.key, entry.amount, entry.netAtSave, entry.previousBalance))
    }

    fun insert(transaction: Transaction, dedupeKey: String? = null): Boolean {
        if (dedupeKey != null && readableDatabase.rawQuery("SELECT 1 FROM transactions WHERE dedupe_key=?", arrayOf(dedupeKey)).use { it.moveToFirst() }) return false
        val values = ContentValues().apply {
            put("title", transaction.title); put("amount", transaction.amount); put("date", transaction.date.toString())
            put("category", transaction.category?.name); put("income", if (transaction.isIncome) 1 else 0)
            put("review", if (transaction.needsReview) 1 else 0); put("source", transaction.source); put("dedupe_key", dedupeKey)
            put("learning_key", transaction.learningKey); put("personal_matches", transaction.personalMatches)
            put("movement_type", transaction.type.name); put("transfer_id", transaction.transferId)
            put("notified_at", transaction.notifiedAt)
            put("transfer_fee", transaction.transferFee)
        }
        writableDatabase.insertOrThrow("transactions", null, values)
        return true
    }

    internal fun fundedCategory(date: LocalDate, category: SpendingCategory?): SpendingCategory? {
        if (category == null || category == SpendingCategory.OTHER) return null
        val month = java.time.YearMonth.from(date).toString()
        return readableDatabase.rawQuery("SELECT 1 FROM budgets WHERE month=? AND category=? AND amount>0",
            arrayOf(month, category.name)).use { if (it.moveToFirst()) category else null }
    }

    fun confirmCategory(id: Long, category: SpendingCategory): Boolean {
        if (category == SpendingCategory.OTHER) return false
        // The limit may have changed through sync while the picker was open.
        return writableDatabase.update("transactions", ContentValues().apply { put("category", category.name); put("review", 0) },
            """id=? AND ((income=0 AND movement_type<>'INTERNAL') OR (income=1 AND movement_type='REFUND'))
                AND NOT EXISTS (SELECT 1 FROM transactions r WHERE r.refund_for=transactions.dedupe_key)
                AND NOT EXISTS (SELECT 1 FROM transactions p WHERE p.dedupe_key=transactions.refund_for AND p.movement_type='NORMAL' AND p.income=0)
                AND EXISTS (SELECT 1 FROM budgets b
                WHERE b.month=substr(transactions.date,1,7) AND b.category=? AND b.amount>0)""",
            arrayOf(id.toString(), category.name)) == 1
    }

    fun deleteTransaction(id: Long) {
        // Retain the event key as a tombstone so a listener reconnect cannot re-add a dismissed entry.
        writableDatabase.beginTransaction()
        try {
            check(readTransactions(writableDatabase, "id=?", arrayOf(id.toString())).singleOrNull()?.transferId == null)
            writableDatabase.requireNoRefundLink(id)
            writableDatabase.execSQL("INSERT OR IGNORE INTO dismissed_events SELECT dedupe_key FROM transactions WHERE id=? AND dedupe_key IS NOT NULL", arrayOf(id))
            writableDatabase.delete("transactions", "id=?", arrayOf(id.toString()))
            writableDatabase.setTransactionSuccessful()
        } finally { writableDatabase.endTransaction() }
    }

    fun wasDismissed(key: String): Boolean {
        return readableDatabase.rawQuery("SELECT 1 FROM dismissed_events WHERE dedupe_key=?", arrayOf(key)).use { it.moveToFirst() }
    }

    fun setBudget(month: String, category: SpendingCategory, amount: Long) {
        writableDatabase.insertWithOnConflict("budgets", null, ContentValues().apply {
            put("month", month); put("category", category.name); put("amount", amount)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun createBudget(month: String, category: SpendingCategory, amount: Long) = writableDatabase.transaction {
        require(category !in SpendingCategory.entries && amount in 1..999_999_999_999L)
        rawQuery("SELECT category FROM budgets WHERE month=?", arrayOf(month)).use { cursor ->
            while (cursor.moveToNext()) require(!SpendingCategory.valueOf(cursor.getString(0)).label.equals(category.label, true))
        }
        insertOrThrow("budgets", null, ContentValues().apply {
            put("month", month); put("category", category.name); put("amount", amount)
        })
        Unit
    }

    fun setBudgetPlan(month: String, amounts: Map<SpendingCategory, Long>, forPastReview: Boolean = false) = writableDatabase.transaction {
        val plan = amounts - SpendingCategory.OTHER
        require(plan.keys.containsAll(SpendingCategory.budgetCategories()) && plan.values.all { it in 0..999_999_999_999L })
        if (forPastReview) {
            // A remote update may have supplied the missing plan while the dialog was open.
            val period = YearMonth.parse(month)
            require(plan.values.any { it > 0 })
            val hasPlan = rawQuery("SELECT 1 FROM budgets WHERE month=? AND amount>0 AND category<>'OTHER' LIMIT 1",
                arrayOf(month)).use { it.moveToFirst() }
            if (hasPlan || pendingReviewCount(period.atDay(1), period.atEndOfMonth()) == 0)
                throw StaleReviewPlan()
        }
        plan.forEach { (category, amount) -> setBudget(month, category, amount) }
    }

    fun applyBudgetTransfer(transfer: BudgetTransfer) = writableDatabase.transaction {
        val today = LocalDate.now()
        if (transfer.date != today) throw StaleBudgetAdvice()
        val month = java.time.YearMonth.from(today)
        val wallet = snapshot(month.toString())
        val totals = transactionsForTotals(wallet.transactions, wallet.provisionalTransactions)
        val advice = BudgetAdvice(today, summarizeMonth(totals, month, wallet.budgets))
        if (advice.proposal(transfer.to.category, transfer.from.category, transfer.dailyGoal) != transfer) {
            throw StaleBudgetAdvice()
        }
        fun updateLimit(row: CategorySummary, amount: Long) {
            val values = ContentValues().apply { put("amount", amount) }
            check(update("budgets", values, "month=? AND category=? AND amount=?",
                arrayOf(month.toString(), row.category.name, row.limit.toString())) == 1)
        }
        updateLimit(transfer.from, transfer.from.limit - transfer.amount)
        updateLimit(transfer.to, transfer.to.limit + transfer.amount)
    }
}
