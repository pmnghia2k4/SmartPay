package com.example.smartpay.data

import android.content.ContentValues
import android.database.Cursor
import androidx.core.database.sqlite.transaction
import com.example.smartpay.notifications.ImportEntry
import com.example.smartpay.notifications.ImportHealth
import com.example.smartpay.notifications.ImportState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Durable intake and atomic consumption. The repository serializes calls from listener, worker and UI. */
class NotificationInbox(private val wallet: WalletDatabase) {
    private val db get() = wallet.writableDatabase

    fun stage(entries: List<ImportEntry>) = db.transaction {
        entries.forEach { entry ->
            // Idempotent rescans do not inflate counters or resurrect resolved review items.
            val prior = this@NotificationInbox.entry(entry.id)
            if (prior != null) {
                if (prior.state == ImportState.REVIEW && prior.amount == null && entry.amount != null) {
                    update("notification_inbox", ContentValues().apply {
                        put("amount", entry.amount); put("income", if (entry.isIncome) 1 else 0)
                        put("movement_type", entry.type.name)
                        put("category", entry.category?.name); put("dedupe_key", entry.dedupeKey)
                        put("learning_key", entry.learningKey); put("personal_matches", entry.personalMatches)
                        put("reference_key", entry.referenceKey); put("has_reference", if (entry.hasReference) 1 else 0)
                        put("card_notice", if (entry.cardNotice) 1 else 0); put("related_entry", possibleCardMatch(entry))
                    }, "id=?", arrayOf(entry.id))
                } else if (prior.state == ImportState.REVIEW && prior.referenceKey == null && entry.referenceKey != null) {
                    update("notification_inbox", ContentValues().apply { put("reference_key", entry.referenceKey) }, "id=?", arrayOf(entry.id))
                }
                return@forEach
            }
            val related = possibleCardMatch(entry)
            insertOrThrow("notification_inbox", null, ContentValues().apply {
                put("id", entry.id); put("receipt_id", entry.receiptId); put("package_name", entry.packageName)
                put("source", entry.source); put("posted_at", entry.postTime); put("notification_key", entry.notificationKey)
                put("fingerprint", entry.fingerprint); put("dedupe_key", entry.dedupeKey)
                put("has_reference", if (entry.hasReference) 1 else 0); put("amount", entry.amount)
                put("movement_type", entry.type.name)
                put("income", if (entry.isIncome) 1 else 0); put("category", entry.category?.name)
                put("learning_key", entry.learningKey); put("personal_matches", entry.personalMatches)
                put("state", if (related == null) entry.state.name else ImportState.REVIEW.name)
                put("reason", if (related == null) entry.reason else "Có một thông báo cùng ngân hàng, cùng số tiền gần thời điểm thanh toán thẻ. Khoản này chưa được cộng thêm. Chỉ ghi nếu đây là giao dịch riêng.")
                put("recovered", if (entry.recovered) 1 else 0)
                put("reference_key", entry.referenceKey)
                put("card_notice", if (entry.cardNotice) 1 else 0); put("related_entry", related)
            })
        }
    }

    private fun possibleCardMatch(value: ImportEntry): String? {
        if (value.amount == null || value.isIncome || value.dedupeKey == null) return null
        if (value.hasReference) {
            db.rawQuery("SELECT related_entry FROM notification_inbox WHERE dedupe_key=? AND id<>? ORDER BY related_entry IS NULL DESC LIMIT 1",
                arrayOf(value.dedupeKey, value.id)).use { prior ->
                if (prior.moveToFirst()) return prior.getString(0)
            }
        }
        // Different card/ledger notifications can have different bank references. Proximity is a review hint only.
        val window = 10 * 60_000L
        return db.rawQuery("""SELECT n.id FROM notification_inbox n
            WHERE n.package_name=? AND n.amount=? AND n.income=0 AND n.posted_at BETWEEN ? AND ?
            AND (n.card_notice=1 OR ?='1') AND n.receipt_id<>? AND n.related_entry IS NULL
            AND n.state IN ('PENDING','SAVED','REVIEW') AND n.dedupe_key IS NOT NULL
            AND (n.reference_key IS NULL OR n.reference_key<>?)
            ORDER BY ABS(n.posted_at-?) LIMIT 1""", arrayOf(value.packageName, value.amount.toString(),
            (value.postTime - window).toString(), (value.postTime + window).toString(), if (value.cardNotice) "1" else "0",
            value.receiptId, value.referenceKey.orEmpty(), value.postTime.toString())).use { if (it.moveToFirst()) it.getString(0) else null }
    }

    fun entry(id: String): ImportEntry? = db.rawQuery("SELECT * FROM notification_inbox WHERE id=?", arrayOf(id)).use {
        if (it.moveToFirst()) it.toEntry() else null
    }

    fun hasPending(packages: Set<String>): Boolean {
        if (packages.isEmpty()) return false
        return db.rawQuery("SELECT 1 FROM notification_inbox WHERE state='PENDING' AND package_name IN (${packages.joinToString { "?" }}) LIMIT 1",
            packages.toTypedArray()).use { it.moveToFirst() }
    }

    /** A failed commit leaves BOTH the journal status and wallet unchanged for a later retry. */
    fun processBatch(allowedPackages: Set<String>, limit: Int = 100): Int {
        if (allowedPackages.isEmpty()) return 0
        val placeholders = allowedPackages.joinToString { "?" }
        val entries = db.rawQuery("SELECT * FROM notification_inbox WHERE state='PENDING' AND package_name IN ($placeholders) ORDER BY posted_at,id LIMIT ?",
            (allowedPackages.toList() + limit.toString()).toTypedArray()).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.toEntry()) } }
        db.transaction {
            entries.forEach { value ->
                if (entry(value.id)?.state != ImportState.PENDING) return@forEach
                val key = requireNotNull(value.dedupeKey)
                val existing = rawQuery("SELECT 1 FROM transactions WHERE dedupe_key=?", arrayOf(key)).use { it.moveToFirst() }
                val priorSameKey = rawQuery("SELECT 1 FROM notification_inbox WHERE notification_key=? AND fingerprint=? AND state='SAVED' AND id<>? LIMIT 1",
                    arrayOf(value.notificationKey, value.fingerprint, value.id)).use { it.moveToFirst() }
                val conflictingReference = value.referenceKey != null && rawQuery(
                    "SELECT 1 FROM notification_inbox WHERE reference_key=? AND state='SAVED' AND dedupe_key IS NOT ? LIMIT 1",
                    arrayOf(value.referenceKey, key)).use { it.moveToFirst() }
                when {
                    wallet.wasDismissed(key) -> updateState(value.id, ImportState.IGNORED, "Giao dịch này đã được bạn xóa.")
                    existing && value.hasReference -> updateState(value.id, ImportState.DUPLICATE, "Mã giao dịch đã được ghi; không cộng tiền lần nữa.")
                    conflictingReference && sameBookedMovement(value.referenceKey, value.amount!!, value.isIncome) ->
                        updateState(value.id, ImportState.DUPLICATE, "Giao dịch cùng mã và số tiền đã được ghi.")
                    conflictingReference -> updateState(value.id, ImportState.REVIEW, "Cùng mã giao dịch nhưng số tiền hoặc chiều thu/chi đã thay đổi. Hãy đối chiếu ngân hàng trước khi ghi thêm.")
                    existing || (!value.hasReference && priorSameKey) -> updateState(value.id, ImportState.REVIEW,
                        "Ứng dụng ngân hàng dùng lại thông báo nhưng thiếu mã giao dịch. Có thể là cập nhật hoặc một khoản khác; hãy đối chiếu trước khi ghi.")
                    else -> {
                        wallet.insert(value.transaction(requireNotNull(value.amount), value.isIncome, value.category), key)
                        updateState(value.id, ImportState.SAVED, "Đã lưu giao dịch.")
                    }
                }
            }
        }
        return entries.size
    }

    fun resolve(id: String, amount: Long, income: Boolean, category: SpendingCategory?, date: LocalDate) = db.transaction {
        require(amount in 1..999_999_999_999L)
        val value = entry(id)?.takeIf { it.state == ImportState.REVIEW } ?: return@transaction
        if (value.amount == null && !rawQuery("SELECT 1 FROM notification_history WHERE id=?", arrayOf(id)).use { it.moveToFirst() }) return@transaction
        val key = if (value.hasReference) value.dedupeKey!! else "review:${value.id}"
        if (wallet.wasDismissed(key)) {
            updateState(id, ImportState.IGNORED, "Giao dịch này đã được bạn xóa.")
        } else if (sameBookedMovement(value.referenceKey, amount, income)) {
            updateState(id, ImportState.DUPLICATE, "Giao dịch cùng mã và số tiền đã được ghi.")
        } else {
            val selected = if (income) null else wallet.fundedCategory(date, category)
            val resolved = value.transaction(amount, income, selected)
            val saved = wallet.insert(resolved.copy(date = date, needsReview = resolved.needsReview && selected == null), key)
            if (saved) update("notification_inbox", ContentValues().apply {
                put("amount", amount); put("income", if (income) 1 else 0); put("category", selected?.name)
                put("movement_type", resolved.type.name)
                putNull("related_entry")
            }, "id=?", arrayOf(id))
            updateState(id, if (saved) ImportState.SAVED else ImportState.DUPLICATE,
                if (saved) "Đã ghi theo xác nhận của bạn." else "Giao dịch đã tồn tại.")
        }
    }

    fun dismiss(id: String) {
        db.update("notification_inbox", ContentValues().apply {
            put("state", ImportState.IGNORED.name); put("reason", "Bạn đã đánh dấu không cần ghi.")
        }, "id=? AND state='REVIEW'", arrayOf(id))
    }

    fun health(): ImportHealth {
        val counts = mutableMapOf<String, Int>()
        db.rawQuery("""SELECT state,COUNT(*) FROM notification_inbox
            WHERE amount IS NOT NULL OR state NOT IN ('SAVED','REVIEW')
               OR id IN (SELECT id FROM notification_history WHERE amount IS NULL AND state IN ('SAVED','REVIEW'))
            GROUP BY state""", null)
            .use { while (it.moveToNext()) counts[it.getString(0)] = it.getInt(1) }
        val received = db.rawQuery("SELECT COUNT(DISTINCT receipt_id) FROM notification_inbox", null).use { it.moveToFirst(); it.getInt(0) }
        val recovered = db.rawQuery("SELECT COUNT(*) FROM notification_history WHERE recovered=1 AND state='SAVED'", null).use { it.moveToFirst(); it.getInt(0) }
        return ImportHealth(received, counts["SAVED"] ?: 0, counts["PENDING"] ?: 0, counts["REVIEW"] ?: 0,
            counts["DUPLICATE"] ?: 0, counts["IGNORED"] ?: 0, recovered, recentEntries(ImportState.REVIEW), recentEntries(ImportState.SAVED))
    }

    private fun sameBookedMovement(reference: String?, amount: Long, income: Boolean): Boolean {
        if (reference == null) return false
        return db.rawQuery("""SELECT 1 FROM notification_inbox n JOIN transactions t
            ON t.dedupe_key IN (n.dedupe_key,'review:'||n.id)
            WHERE n.reference_key=? AND n.state='SAVED' AND t.amount=? AND t.income=? LIMIT 1""",
            arrayOf(reference, amount.toString(), if (income) "1" else "0")).use { it.moveToFirst() }
    }

    private fun recentEntries(state: ImportState): List<ImportEntry> {
        val sql = "SELECT * FROM notification_history WHERE state=? ORDER BY posted_at DESC,id LIMIT 100"
        return db.rawQuery(sql, arrayOf(state.name)).use { rows ->
            buildList {
                while (rows.moveToNext()) add(rows.toEntry().copy(bookedAmount = rows.optionalLong("booked_amount"),
                    bookedIncome = rows.getInt(rows.getColumnIndexOrThrow("booked_income")) == 1,
                    bookedTransactionId = rows.optionalLong("booked_id")))
            }
        }
    }

    fun provisionalTransactions(): List<ProvisionalTransaction> {
        // All candidates, not the health screen's latest 100 review items; bursts must not truncate totals.
        val candidates = db.rawQuery("SELECT * FROM notification_inbox WHERE state IN ('PENDING','REVIEW') AND amount IS NOT NULL", null).use {
            buildList { while (it.moveToNext()) add(it.toEntry()) }
        }
        if (candidates.isEmpty()) return emptyList()
        fun keys(sql: String): Set<String> = db.rawQuery(sql, null).use {
            buildSet { while (it.moveToNext()) add(it.getString(0)) }
        }
        return selectProvisionalTransactions(candidates,
            keys("SELECT dedupe_key FROM transactions WHERE dedupe_key IS NOT NULL"),
            keys("SELECT dedupe_key FROM dismissed_events"),
            keys("SELECT DISTINCT reference_key FROM notification_inbox WHERE state='SAVED' AND reference_key IS NOT NULL"))
    }

    private fun updateState(id: String, state: ImportState, reason: String) {
        db.update("notification_inbox", ContentValues().apply { put("state", state.name); put("reason", reason) }, "id=?", arrayOf(id))
    }

    private fun ImportEntry.transaction(amount: Long, income: Boolean, category: SpendingCategory?): Transaction {
        val kind = if (income == isIncome) type else MovementType.NORMAL
        val label = when (kind) {
            MovementType.REFUND -> "Hoàn tiền"
            MovementType.FEE -> "Phí ngân hàng"
            else -> if (income) "Nhận tiền" else "Chi tiền"
        }
        return Transaction(0, "$label · $source", amount,
            Instant.ofEpochMilli(postTime).atZone(ZoneId.systemDefault()).toLocalDate(),
            if (income) null else category, income, needsReview = !income && kind == MovementType.NORMAL, source = source,
            learningKey = if (income) null else learningKey, personalMatches = if (income) 0 else personalMatches,
            type = kind, notifiedAt = postTime.takeIf { it > 0 })
    }

    private fun Cursor.optionalLong(column: String): Long? {
        val index = getColumnIndexOrThrow(column)
        return if (isNull(index)) null else getLong(index)
    }

    private fun Cursor.toEntry(): ImportEntry {
        fun string(name: String) = getString(getColumnIndexOrThrow(name))
        fun number(name: String) = getLong(getColumnIndexOrThrow(name))
        return ImportEntry(string("id"), string("receipt_id"), string("package_name"), string("source"), number("posted_at"),
            string("notification_key"), string("fingerprint"), string("dedupe_key"), number("has_reference") == 1L,
            optionalLong("amount"), number("income") == 1L,
            string("category")?.let(SpendingCategory::valueOf), ImportState.valueOf(string("state")), string("reason"), number("recovered") == 1L, string("reference_key"),
            number("card_notice") == 1L, string("related_entry"),
            learningKey = string("learning_key"), personalMatches = number("personal_matches").toInt(),
            type = MovementType.valueOf(string("movement_type")))
    }
}
