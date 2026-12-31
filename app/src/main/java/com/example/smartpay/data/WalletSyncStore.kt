package com.example.smartpay.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import org.json.JSONArray
import org.json.JSONObject

/** Revisions and edits commit together, including writes made by the notification worker. */
internal class WalletSyncStore(private val wallet: WalletDatabase) {
    private val db get() = wallet.writableDatabase

    companion object {
        const val TRANSACTIONS = "wallet_transactions"
        const val BUDGETS = "wallet_budgets"
        const val BALANCES = "wallet_balances"

        fun install(db: SQLiteDatabase) {
            db.execSQL("""CREATE TABLE sync_records(kind TEXT NOT NULL, record_key TEXT NOT NULL,
                version TEXT NOT NULL, dirty INTEGER NOT NULL, deleted INTEGER NOT NULL, PRIMARY KEY(kind,record_key))""")
            db.execSQL("CREATE INDEX sync_dirty ON sync_records(kind,dirty)")
            db.execSQL("CREATE TABLE sync_control(applying INTEGER NOT NULL)")
            db.execSQL("INSERT INTO sync_control VALUES(0)")
            db.execSQL("UPDATE transactions SET dedupe_key='local:'||lower(hex(randomblob(16))) WHERE dedupe_key IS NULL")
            val active = "(SELECT applying FROM sync_control)=0"
            fun track(trigger: String, event: String, table: String, kind: String, key: String, deleted: Int, guard: String = "1") {
                val previous = "(SELECT CAST(substr(version,1,15) AS INTEGER)+1 FROM sync_records WHERE kind='$kind' AND record_key=$key)"
                val now = "CAST((julianday('now')-2440587.5)*86400000 AS INTEGER)"
                val version = "printf('%015d',max($now,coalesce($previous,0)))||'-'||lower(hex(randomblob(18)))"
                db.execSQL("""CREATE TRIGGER $trigger AFTER $event ON $table WHEN $active AND $guard BEGIN
                    INSERT OR REPLACE INTO sync_records VALUES('$kind',$key,$version,1,$deleted); END""")
            }
            // Older backup files can contain manual entries without a bank or request identifier.
            db.execSQL("""CREATE TRIGGER sync_assign_key AFTER INSERT ON transactions WHEN NEW.dedupe_key IS NULL BEGIN
                UPDATE transactions SET dedupe_key='local:'||lower(hex(randomblob(16))) WHERE id=NEW.id; END""")
            track("sync_tx_insert", "INSERT", "transactions", TRANSACTIONS, "NEW.dedupe_key", 0, "NEW.dedupe_key IS NOT NULL")
            track("sync_tx_update", "UPDATE", "transactions", TRANSACTIONS, "NEW.dedupe_key", 0, "NEW.dedupe_key IS NOT NULL")
            track("sync_tx_delete", "DELETE", "transactions", TRANSACTIONS, "OLD.dedupe_key", 1)
            track("sync_budget_insert", "INSERT", "budgets", BUDGETS, "NEW.month||'/'||NEW.category", 0)
            track("sync_budget_update", "UPDATE", "budgets", BUDGETS, "NEW.month||'/'||NEW.category", 0)
            // Include deletions predating account sync, so replays on another phone remain suppressed.
            db.execSQL("""INSERT INTO sync_records SELECT '$TRANSACTIONS',dedupe_key,
                '000000000000001-'||lower(hex(randomblob(18))),1,1 FROM dismissed_events WHERE dedupe_key IS NOT NULL""")
            db.execSQL("UPDATE transactions SET title=title")
            db.execSQL("UPDATE budgets SET amount=amount")
        }
    }

    fun dirty(): Boolean = db.rawQuery("SELECT 1 FROM sync_records WHERE dirty=1 LIMIT 1", null).use { it.moveToFirst() }

    fun pending(kind: String, owner: String): JSONArray {
        if (kind == BALANCES) return JSONArray().apply {
            db.rawQuery("""SELECT b.record_key,b.amount,b.net_at_save,b.previous_balance
                FROM wallet_balances b JOIN sync_records s ON b.record_key=s.record_key
                WHERE s.kind=? AND s.dirty=1 ORDER BY b.record_key DESC LIMIT 100""", arrayOf(kind)).use { c ->
                while (c.moveToNext()) put(JSONObject().put("user_id", owner).put("record_key", c.getString(0))
                    .put("amount", c.getLong(1)).put("net_at_save", c.getLong(2))
                    .put("previous_balance", if (c.isNull(3)) JSONObject.NULL else c.getLong(3)))
            }
        }
        require(kind == TRANSACTIONS || kind == BUDGETS)
        val join = if (kind == TRANSACTIONS) "LEFT JOIN transactions t ON t.dedupe_key=s.record_key"
            else "LEFT JOIN budgets t ON t.month=substr(s.record_key,1,7) AND t.category=substr(s.record_key,9)"
        val columns = if (kind == TRANSACTIONS)
            ",t.title,t.date,t.category,t.income,t.review,t.source,t.movement_type,t.transfer_id,t.transfer_fee,t.notified_at,t.refund_for" else ""
        return JSONArray().apply {
            db.rawQuery("""SELECT s.record_key,s.version,s.deleted,t.amount$columns FROM sync_records s $join
                WHERE s.kind=? AND s.dirty=1 ORDER BY s.record_key LIMIT 100""", arrayOf(kind)).use { c ->
                while (c.moveToNext()) {
                    val row = JSONObject().put("user_id", owner).put("record_key", c.getString(0)).put("version", c.getString(1))
                    row.put("amount", if (c.isNull(3)) JSONObject.NULL else c.getLong(3))
                    if (kind == TRANSACTIONS) {
                        row.put("deleted", c.getInt(2) == 1)
                        row.put("movement_type", c.getString(10) ?: MovementType.NORMAL.name)
                        row.put("transfer_id", c.getString(11) ?: JSONObject.NULL)
                        row.put("transfer_fee", if (c.isNull(12)) 0L else c.getLong(12))
                        row.put("notified_at", if (c.isNull(13)) JSONObject.NULL else c.getLong(13))
                        row.put("refund_for", c.getString(14) ?: JSONObject.NULL)
                        listOf("title","date","category","income","review","source").forEachIndexed { i, field ->
                            row.put(field, when {
                                c.isNull(i + 4) -> JSONObject.NULL
                                field == "income" || field == "review" -> c.getInt(i + 4) == 1
                                else -> c.getString(i + 4)
                            })
                        }
                    }
                    put(row)
                }
            }
        }
    }

    fun acknowledge(kind: String, rows: JSONArray) = db.transaction {
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            execSQL("UPDATE sync_records SET dirty=0 WHERE kind=? AND record_key=? AND version=?",
                arrayOf(kind, row.getString("record_key"), row.getString(if (kind == BALANCES) "record_key" else "version")))
        }
    }

    fun receive(kind: String, rows: JSONArray, owner: String) = db.transaction {
        execSQL("UPDATE sync_control SET applying=1")
        val fillReceiptDetails = mutableListOf<String>()
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            require(row.getString("user_id") == owner)
            val key = row.getString("record_key")
            val version = if (kind == BALANCES) key else row.getString("version")
            val local = rawQuery("SELECT version FROM sync_records WHERE kind=? AND record_key=?", arrayOf(kind, key)).use {
                if (it.moveToFirst()) it.getString(0) else ""
            }
            // After the server is upgraded, fill missing metadata only on an identical ledger revision.
            if (version == local && kind == TRANSACTIONS && !row.getBoolean("deleted") &&
                row.has("notified_at") && row.has("refund_for") &&
                (row.isNull("notified_at") || row.isNull("refund_for"))) {
                val missing = rawQuery("""SELECT 1 FROM transactions WHERE dedupe_key=? AND
                    ((?='true' AND notified_at IS NOT NULL) OR (?='true' AND refund_for IS NOT NULL))""",
                    arrayOf(key, row.isNull("notified_at").toString(), row.isNull("refund_for").toString())).use { it.moveToFirst() }
                if (missing) fillReceiptDetails.add(key)
            }
            if (version <= local) continue
            val deleted = kind == TRANSACTIONS && row.getBoolean("deleted")
            when {
                kind == BALANCES -> {
                    val entry = BalanceChange(key, row.getLong("amount"), row.getLong("net_at_save"),
                        if (row.isNull("previous_balance")) null else row.getLong("previous_balance"))
                    execSQL("INSERT INTO wallet_balances(record_key,amount,net_at_save,previous_balance) VALUES(?,?,?,?)",
                        arrayOf(entry.key, entry.amount, entry.netAtSave, entry.previousBalance))
                }
                deleted -> {
                    delete("transactions", "dedupe_key=?", arrayOf(key))
                    execSQL("INSERT OR IGNORE INTO dismissed_events VALUES(?)", arrayOf(key))
                }
                kind == TRANSACTIONS -> {
                    val values = ContentValues().apply {
                        put("dedupe_key", key); put("title", row.getString("title")); put("date", row.getString("date"))
                        put("source", row.getString("source")); put("amount", row.getLong("amount"))
                        put("category", if (row.isNull("category")) null else SpendingCategory.valueOf(row.getString("category")).name)
                        put("income", row.getBoolean("income")); put("review", row.getBoolean("review"))
                        put("movement_type", MovementType.valueOf(row.optString("movement_type", "NORMAL")).name)
                        put("transfer_id", if (row.isNull("transfer_id")) null else row.getString("transfer_id"))
                        put("transfer_fee", row.optLong("transfer_fee", 0L))
                        if (!row.isNull("notified_at")) put("notified_at", row.getLong("notified_at"))
                        if (row.has("refund_for") || row.optString("movement_type") != "REFUND" || row.isNull("category")) {
                            put("refund_for", if (row.isNull("refund_for")) null else row.getString("refund_for"))
                        }
                    }
                    delete("dismissed_events", "dedupe_key=?", arrayOf(key))
                    if (update("transactions", values, "dedupe_key=?", arrayOf(key)) == 0) insertOrThrow("transactions", null, values)
                }
                kind == BUDGETS -> wallet.setBudget(key.substringBefore('/'), SpendingCategory.valueOf(key.substringAfter('/')), row.getLong("amount"))
                else -> error("Unknown wallet table")
            }
            execSQL("INSERT OR REPLACE INTO sync_records VALUES(?,?,?,0,?)", arrayOf(kind,key,version,if (deleted) 1 else 0))
        }
        execSQL("UPDATE sync_control SET applying=0")
        for (key in fillReceiptDetails) execSQL("UPDATE transactions SET notified_at=notified_at WHERE dedupe_key=?", arrayOf(key))
    }
}
