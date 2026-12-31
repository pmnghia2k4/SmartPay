package com.example.smartpay

import com.example.smartpay.data.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream

class WalletBackupCodecTest {
    private fun transaction(id: Long = 1) = JSONObject().put("id", id).put("title", "Cà phê sáng")
        .put("amount", 35_000L).put("date", "2026-11-17").put("category", "FOOD")
        .put("income", 0).put("review", 0).put("source", "Nhập tay").put("dedupe_key", JSONObject.NULL)
        .put("movement_type", "NORMAL").put("transfer_id", JSONObject.NULL).put("transfer_fee", 0)
        .put("notified_at", JSONObject.NULL).put("refund_for", JSONObject.NULL)
    private fun payload() = JSONObject().put("created_at", 1_795_000_000_000L)
        .put("transactions", JSONArray().put(transaction()))
        .put("wallet_balances", JSONArray())
        .put("budgets", JSONArray().put(JSONObject().put("month", "2026-11").put("category", "FOOD").put("amount", 1_000_000)))
        .put("notification_inbox", JSONArray()).put("dismissed_events", JSONArray())
    private fun encoded(root: JSONObject) = WalletBackupCodec.encode(WalletBackup(root.toString(), BackupPreview(1, 0, 0, 0, 0)))
    private fun rejected(bytes: ByteArray) {
        assertThrows(BackupException::class.java) { WalletBackupCodec.decode(bytes) }
    }

    @Test fun roundTripKeepsVietnameseMoneyAndCounts() {
        val original = payload()
        val decoded = WalletBackupCodec.read(ByteArrayInputStream(encoded(original)))
        assertEquals(original.toString(), decoded.payload)
        assertEquals(1, decoded.preview.transactions)
        assertEquals(1, decoded.preview.budgets)
        assertEquals(0, decoded.preview.pending)
    }
    @Test fun acceptsLegacyRowsAndRejectsInvalidAdjustments() {
        val legacy = payload()
        val row = legacy.getJSONArray("transactions").getJSONObject(0)
        for (key in listOf("movement_type", "transfer_id", "transfer_fee")) row.remove(key)
        val v2 = JSONObject(String(encoded(legacy))).put("version", 2)
        val restored = JSONObject(WalletBackupCodec.decode(v2.toString().toByteArray()).payload)
        assertEquals("NORMAL", restored.getJSONArray("transactions").getJSONObject(0).getString("movement_type"))
        rejected(encoded(payload().apply { getJSONArray("transactions").getJSONObject(0).put("transfer_fee", 100) }))
        rejected(encoded(payload().apply { getJSONArray("transactions").getJSONObject(0).put("movement_type", "REFUND") }))
    }
    @Test fun migratingVersionThreePreservesMovementTypesAndDoesNotInventAnOpeningBalance() {
        val legacy = payload()
        legacy.remove("wallet_balances")
        legacy.getJSONArray("transactions").getJSONObject(0).put("movement_type", "FEE")
        val oldFile = JSONObject(String(encoded(legacy))).put("version", 3)
        val restored = JSONObject(WalletBackupCodec.decode(oldFile.toString().toByteArray()).payload)
        assertEquals(0, restored.getJSONArray("wallet_balances").length())
        assertEquals("FEE", restored.getJSONArray("transactions").getJSONObject(0).getString("movement_type"))
    }
    @Test fun versionFourKeepsTheWalletAndDoesNotInventReceiptDetails() {
        val original = payload()
        val row = original.getJSONArray("transactions").getJSONObject(0)
        row.remove("notified_at")
        row.remove("refund_for")
        val file = JSONObject(String(encoded(original))).put("version", 4)
        val restored = JSONObject(WalletBackupCodec.decode(file.toString().toByteArray()).payload)
        val restoredRow = restored.getJSONArray("transactions").getJSONObject(0)
        assertTrue(restoredRow.isNull("notified_at"))
        assertTrue(restoredRow.isNull("refund_for"))
        assertEquals(35000L, restoredRow.getLong("amount"))
    }
    @Test fun rejectsBrokenOrDuplicateBalanceEntries() {
        val row = JSONObject().put("record_key", WalletBalance(0).checkpoint(0, true).key)
            .put("amount", 0).put("net_at_save", 0).put("previous_balance", JSONObject.NULL)
        rejected(encoded(payload().apply { getJSONArray("wallet_balances").put(row).put(row) }))
        rejected(encoded(payload().apply { getJSONArray("wallet_balances").put(row.put("amount", -1)) }))
        rejected(encoded(payload().apply { getJSONArray("wallet_balances").put(row.put("amount", 0).put("record_key", "bad")) }))
    }
    @Test fun rejectsChangedPayloadEvenWhenItIsValidJson() {
        val root = JSONObject(String(encoded(payload()), Charsets.UTF_8))
        root.put("payload", root.getString("payload").replace("35000", "45000"))
        rejected(root.toString().toByteArray())
    }
    @Test fun rejectsUnknownFormatAndFutureVersion() {
        val root = JSONObject(String(encoded(payload()), Charsets.UTF_8))
        rejected(root.put("format", "another-app").toString().toByteArray())
        rejected(root.put("format", "smartpay-backup").put("version", 99).toString().toByteArray())
    }
    @Test fun rejectsMissingTableAndUnexpectedRowColumn() {
        rejected(encoded(payload().apply { remove("dismissed_events") }))
        rejected(encoded(payload().apply { getJSONArray("transactions").getJSONObject(0).put("unknown", "value") }))
    }
    @Test fun rejectsInvalidMoneyTypeDateAndCategory() {
        for ((field, value) in listOf("amount" to -1, "amount" to 1.5, "amount" to "35000", "income" to 2,
            "date" to "2026-02-30", "category" to "UNKNOWN", "id" to 0)) {
            rejected(encoded(payload().apply { getJSONArray("transactions").getJSONObject(0).put(field, value) }))
        }
    }
    @Test fun rejectsDuplicateTransactionIdsAndEventKeys() {
        rejected(encoded(payload().apply { getJSONArray("transactions").put(transaction()) }))
        rejected(encoded(payload().apply {
            getJSONArray("transactions").getJSONObject(0).put("dedupe_key", "event")
            getJSONArray("transactions").put(transaction(2).put("dedupe_key", "event"))
        }))
    }
    @Test fun rejectsDuplicateBudgetAndInvalidMonth() {
        rejected(encoded(payload().apply { getJSONArray("budgets").put(getJSONArray("budgets").getJSONObject(0)) }))
        rejected(encoded(payload().apply { getJSONArray("budgets").getJSONObject(0).put("month", "2026-13") }))
    }
    @Test fun rejectsTruncatedAndTrailingContent() {
        val bytes = encoded(payload())
        rejected(bytes.copyOf(bytes.size / 2))
        rejected(bytes + "garbage".toByteArray())
    }
    @Test fun rejectsOversizedInputBeforeParsing() {
        assertThrows(BackupException::class.java) { WalletBackupCodec.read(ByteArrayInputStream(ByteArray(WalletBackupCodec.MAX_BYTES + 1))) }
    }
    @Test fun rejectsExcessiveNestingWithoutRecursiveParserFailure() {
        rejected(("{" + "\"nested\":" + "[".repeat(1000) + "0" + "]".repeat(1000) + "}").toByteArray())
    }
    @Test fun quotedBracesAndEscapedQuotesDoNotAffectNestingCheck() {
        val root = payload().apply { getJSONArray("transactions").getJSONObject(0).put("title", "Cà phê {\"A\"} \\ B") }
        assertEquals(root.toString(), WalletBackupCodec.decode(encoded(root)).payload)
    }
    @Test fun rejectsTooManyRecords() {
        val root = payload()
        root.put("dismissed_events", JSONArray().apply { repeat(50_001) { put(JSONObject().put("dedupe_key", "deleted-$it")) } })
        rejected(encoded(root))
    }
    @Test fun rejectsPendingEntriesWithoutAmountOrDedupeKey() {
        val entry = JSONObject().put("id", "a").put("receipt_id", "b").put("package_name", "test.bank")
            .put("source", "Test Bank").put("posted_at", 1000).put("notification_key", "c").put("fingerprint", "d")
            .put("dedupe_key", JSONObject.NULL).put("has_reference", 0).put("amount", JSONObject.NULL)
            .put("income", 0).put("category", JSONObject.NULL).put("state", "PENDING").put("reason", "Pending")
            .put("recovered", 0).put("reference_key", JSONObject.NULL).put("card_notice", 0).put("related_entry", JSONObject.NULL)
        rejected(encoded(payload().put("notification_inbox", JSONArray().put(entry))))
        val legacyEntry = entry.apply { put("state", "REVIEW"); remove("card_notice"); remove("related_entry") }
        val legacy = JSONObject(String(encoded(payload().put("notification_inbox", JSONArray().put(legacyEntry))), Charsets.UTF_8)).put("version", 1)
        val restored = JSONObject(WalletBackupCodec.decode(legacy.toString().toByteArray()).payload)
            .getJSONArray("notification_inbox").getJSONObject(0)
        assertEquals(0, restored.getInt("card_notice"))
        assertTrue(restored.isNull("related_entry"))
    }
}
