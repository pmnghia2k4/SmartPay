package com.example.smartpay.data

import android.content.ContentValues
import androidx.core.database.sqlite.transaction
import com.example.smartpay.notifications.ImportState
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

class BackupException(message: String) : Exception(message)

data class BackupPreview(val createdAt: Long, val transactions: Int, val budgets: Int, val journal: Int, val pending: Int)

/** Validated, immutable input. The exact bytes previewed are the bytes restored. */
class WalletBackup internal constructor(internal val payload: String, val preview: BackupPreview)

object WalletBackupCodec {
    const val MAX_BYTES = 16 * 1024 * 1024
    internal const val MAX_ROWS = 50_000
    internal val tables = linkedMapOf(
        "transactions" to listOf("id", "title", "amount", "date", "category", "income", "review", "source", "dedupe_key",
            "movement_type", "transfer_id", "transfer_fee", "notified_at", "refund_for"),
        "budgets" to listOf("month", "category", "amount"),
        "wallet_balances" to listOf("record_key", "amount", "net_at_save", "previous_balance"),
        "dismissed_events" to listOf("dedupe_key"),
        "notification_inbox" to listOf("id", "receipt_id", "package_name", "source", "posted_at", "notification_key", "fingerprint",
            "dedupe_key", "has_reference", "amount", "income", "category", "state", "reason", "recovered", "reference_key", "card_notice", "related_entry", "movement_type")
    )

    fun read(input: InputStream): WalletBackup {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count == -1) break
            if (bytes.size() + count > MAX_BYTES) throw BackupException("Tệp vượt giới hạn 16 MB. Chưa thay đổi dữ liệu trên máy.")
            bytes.write(buffer, 0, count)
        }
        return decode(bytes.toByteArray())
    }

    fun encode(backup: WalletBackup): ByteArray {
        val bytes = JSONObject().put("format", "smartpay-backup").put("version", 5)
            .put("payload", backup.payload).put("sha256", digest(backup.payload)).toString().toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_BYTES) throw BackupException("Dữ liệu vượt giới hạn sao lưu 16 MB của phiên bản này.")
        return bytes
    }

    fun decode(bytes: ByteArray): WalletBackup {
        if (bytes.size > MAX_BYTES) throw BackupException("Tệp vượt giới hạn 16 MB.")
        try {
            val root = jsonObject(bytes.toString(Charsets.UTF_8))
            require(root.get("format") == "smartpay-backup")
            val version = root.get("version")
            if (version !is Int || version !in 1..5) throw BackupException("Phiên bản bản sao lưu chưa được hỗ trợ. Hãy dùng phiên bản SmartPay phù hợp.")
            val payload = root.get("payload") as String
            require(root.get("sha256") == digest(payload))
            if (version < 5) {
                val legacy = jsonObject(payload)
                if (version < 4) legacy.put("wallet_balances", JSONArray())
                val transactions = legacy.getJSONArray("transactions")
                for (index in 0 until transactions.length()) transactions.getJSONObject(index)
                    .put("notified_at", JSONObject.NULL).put("refund_for", JSONObject.NULL)
                if (version >= 3) return validate(legacy.toString())
                for (index in 0 until transactions.length()) transactions.getJSONObject(index)
                    .put("movement_type", "NORMAL").put("transfer_id", JSONObject.NULL).put("transfer_fee", 0)
                val rows = legacy.getJSONArray("notification_inbox")
                for (index in 0 until rows.length()) rows.getJSONObject(index).put("movement_type", "NORMAL")
                if (version == 1) for (index in 0 until rows.length()) rows.getJSONObject(index).put("card_notice", 0).put("related_entry", JSONObject.NULL)
                return validate(legacy.toString())
            }
            return validate(payload)
        } catch (failure: BackupException) { throw failure }
        catch (_: Exception) { throw BackupException("Tệp không hợp lệ hoặc bị hỏng. Dữ liệu trên máy chưa thay đổi.") }
    }

    internal fun validate(payload: String): WalletBackup {
        val root = jsonObject(payload)
        val createdAt = root.number("created_at")
        require(createdAt > 0)
        Instant.ofEpochMilli(createdAt)
        var total = 0
        for ((table, columns) in tables) {
            val rows = root.getJSONArray(table)
            total += rows.length()
            require(total <= MAX_ROWS)
            val identities = mutableSetOf<String>()
            val transactionKeys = mutableSetOf<String>()
            for (index in 0 until rows.length()) {
                val row = rows.getJSONObject(index)
                require(row.keys().asSequence().toSet() == columns.toSet())
                val identity = when (table) {
                    "transactions" -> {
                        require(row.number("id") > 0)
                        row.text("title", 256); row.money(); row.day("date"); row.category(nullable = true)
                        row.bit("income"); row.bit("review"); row.text("source", 256)
                        val type = MovementType.valueOf(row.getString("movement_type"))
                        val incoming = row.number("income") == 1L
                        val pair = row.text("transfer_id", 36, true)
                        val fee = row.number("transfer_fee")
                        require(type != MovementType.REFUND || incoming)
                        require(type != MovementType.FEE || !incoming)
                        if (!row.isNull("notified_at")) require(row.number("notified_at") > 0)
                        row.text("refund_for", 200, true)?.let {
                            require(type == MovementType.REFUND && !row.isNull("category") && it != row.optString("dedupe_key"))
                        }
                        require(pair == null || type == MovementType.INTERNAL && java.util.UUID.fromString(pair).toString() == pair)
                        require(fee == 0L || pair != null && !incoming && fee in 1 until row.number("amount"))
                        row.text("dedupe_key", 160, true)?.let { require(transactionKeys.add(it)) }
                        row.number("id").toString()
                    }
                    "budgets" -> {
                        val month = row.text("month", 7)!!
                        require(YearMonth.parse(month).toString() == month)
                        row.category(nullable = false); row.money(allowZero = true)
                        "$month|${row.getString("category")}"
                    }
                    "wallet_balances" -> BalanceChange(row.text("record_key", 52)!!, row.number("amount"),
                        row.number("net_at_save"), if (row.isNull("previous_balance")) null else row.number("previous_balance")).key
                    "dismissed_events" -> row.text("dedupe_key", 160)!!
                    else -> {
                        row.text("receipt_id", 64); row.text("package_name", 256); row.text("source", 256)
                        require(row.number("posted_at") > 0)
                        row.text("notification_key", 64); row.text("fingerprint", 64)
                        row.text("dedupe_key", 160, true); row.bit("has_reference")
                        if (!row.isNull("amount")) row.money()
                        row.bit("income"); row.category(nullable = true)
                        val type = MovementType.valueOf(row.getString("movement_type"))
                        require(type == MovementType.NORMAL || type == if (row.number("income") == 1L) MovementType.REFUND else MovementType.FEE)
                        val state = ImportState.valueOf(row.text("state", 20)!!)
                        row.text("reason", 1000); row.bit("recovered"); row.text("reference_key", 64, true)
                        row.bit("card_notice"); row.text("related_entry", 64, true)
                        if (state == ImportState.PENDING) require(!row.isNull("amount") && !row.isNull("dedupe_key"))
                        if (row.number("has_reference") == 1L) require(!row.isNull("dedupe_key"))
                        row.text("id", 64)!!
                    }
                }
                require(identities.add(identity))
            }
        }
        val journal = root.getJSONArray("notification_inbox")
        val pending = (0 until journal.length()).count { journal.getJSONObject(it).getString("state") == "PENDING" }
        return WalletBackup(payload, BackupPreview(createdAt, root.getJSONArray("transactions").length(), root.getJSONArray("budgets").length(), journal.length(), pending))
    }

    private fun jsonObject(value: String): JSONObject {
        // Reject excessive nesting before the recursive JSON parser touches an imported file.
        var depth = 0
        var quoted = false
        var escaped = false
        for (character in value) {
            if (quoted) {
                when {
                    escaped -> escaped = false
                    character == '\\' -> escaped = true
                    character == '"' -> quoted = false
                }
            } else when (character) {
                '"' -> quoted = true
                '{', '[' -> { depth++; require(depth <= 16) }
                '}', ']' -> { depth--; require(depth >= 0) }
            }
        }
        require(!quoted && depth == 0)
        val parser = JSONTokener(value)
        val result = parser.nextValue() as JSONObject
        require(parser.nextClean() == '\u0000')
        return result
    }
    private fun digest(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
    private fun JSONObject.number(key: String): Long {
        val value = get(key)
        require(value is Int || value is Long)
        return (value as Number).toLong()
    }
    private fun JSONObject.bit(key: String) { require(number(key) in 0..1) }
    private fun JSONObject.money(allowZero: Boolean = false) { require(number("amount") in (if (allowZero) 0L else 1L)..999_999_999_999L) }
    private fun JSONObject.text(key: String, limit: Int, nullable: Boolean = false): String? {
        if (nullable && isNull(key)) return null
        val value = get(key) as String
        require(value.isNotBlank() && value.length <= limit)
        return value
    }
    private fun JSONObject.day(key: String) {
        val value = text(key, 10)!!
        require(LocalDate.parse(value).toString() == value)
    }
    private fun JSONObject.category(nullable: Boolean) {
        text("category", 87, nullable)?.let(SpendingCategory::valueOf)
    }
}

/** Repository serial queue owns access; each snapshot and restore is one SQL transaction. */
class WalletBackupStore(private val wallet: WalletDatabase) {
    fun snapshot(): WalletBackup = wallet.writableDatabase.transaction {
        val root = JSONObject().put("created_at", System.currentTimeMillis())
        var total = 0
        for ((table, columns) in WalletBackupCodec.tables) {
            val rows = JSONArray()
            query(table, columns.toTypedArray(), null, null, null, null, null).use { cursor ->
                while (cursor.moveToNext()) {
                    if (++total > WalletBackupCodec.MAX_ROWS) throw BackupException("Dữ liệu vượt giới hạn sao lưu 50.000 bản ghi của phiên bản này.")
                    val row = JSONObject()
                    columns.forEachIndexed { index, column -> row.put(column, when (cursor.getType(index)) {
                        android.database.Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                        android.database.Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(index)
                        else -> cursor.getString(index)
                    }) }
                    rows.put(row)
                }
            }
            root.put(table, rows)
        }
        WalletBackupCodec.validate(root.toString())
    }

    fun restoreToEmpty(backup: WalletBackup) = wallet.writableDatabase.transaction {
        // Recheck at commit time; a wallet may have changed while the preview was open.
        for (table in WalletBackupCodec.tables.keys) {
            val occupied = rawQuery("SELECT 1 FROM $table LIMIT 1", null).use { it.moveToFirst() }
            if (occupied) throw BackupException("Ví đã có dữ liệu. Chỉ khôi phục vào ví trống để tránh ghi đè hoặc cộng trùng.")
        }
        val root = JSONObject(backup.payload)
        for ((table, columns) in WalletBackupCodec.tables) {
            val rows = root.getJSONArray(table)
            for (index in 0 until rows.length()) {
                val row = rows.getJSONObject(index)
                val values = ContentValues()
                columns.forEach { key -> when (val value = row.get(key)) {
                    JSONObject.NULL -> values.putNull(key)
                    is Number -> values.put(key, value.toLong())
                    is String -> values.put(key, value)
                    else -> error("Invalid backup value")
                } }
                insertOrThrow(table, null, values)
            }
        }
        WalletDatabase.removeUnmatchableReviews(this)
        WalletDatabase.backfillReceiptTimes(this)
    }
}
