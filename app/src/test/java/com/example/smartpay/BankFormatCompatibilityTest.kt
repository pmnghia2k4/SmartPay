package com.example.smartpay

import com.example.smartpay.data.WalletBalance
import com.example.smartpay.data.WalletSnapshot
import com.example.smartpay.data.selectProvisionalTransactions
import com.example.smartpay.notifications.*
import org.junit.Assert.*
import org.junit.Test

/** Synthetic fixtures only. See docs/Thong-bao-ngan-hang.md for evidence and limits per family. */
class BankFormatCompatibilityTest {
    private val balanceLabels = listOf(
        "Số dư tài khoản hiện tại", "Số dư khả dụng sau giao dịch", "SD TK sau GD",
        "SDTK khả dụng sau GD", "Số dư TK **1234 tại ngân hàng sau giao dịch",
        "Số dư khả dụng của tài khoản thanh toán", "Available balance after transaction",
        "Số dư thẻ ghi nợ", "Số dư sau khi giao dịch"
    )

    private fun notice(text: String, title: String = "", lines: List<String> = emptyList()) =
        NotificationEnvelope("test.bank", "fixture", 500, 500, title = title, text = text, lines = lines)

    private fun checkMovement(label: String, input: NotificationEnvelope, expected: Long) {
        val entries = NotificationIntake.prepare(input, label)
        assertEquals(label, 1, entries.size)
        val actual = entries.single()
        assertEquals(label, ImportState.PENDING, actual.state)
        assertEquals(label, kotlin.math.abs(expected), actual.amount)
        assertEquals(label, expected > 0, actual.isIncome)
        assertEquals(label, actual.id, NotificationIntake.prepare(input, label, recovered = true).single().id)
    }

    @Test fun signedAmountsAndLabelledAmountsAcrossFormats() {
        val samples = listOf(
            Triple("VCB", "Số dư TK VCB xxxxx0001 +85,000 VND lúc 05-12-2026 10:15:30. Ref 123456.051226.101530.", 85000L),
            Triple("TPBank", "PS: -280.000VND | SD kha dung: 12.000.000VND | ND: taxi", -280000L),
            Triple("Techcombank", "TK: **003\nSố tiền GD: +2,345,000 VND\nSố dư: 4,100,000 VND", 2345000L),
            Triple("VPBank", "TK **004 -12 345 678 VND", -12345678L),
            Triple("MB", "TK **005|GD: +44,000VND 10/10/26 08:30|SD: 900,000VND|ND: an trua", 44000L),
            Triple("BIDV", "TK ***006\nPhát sinh Có: 720.000 VNĐ\nSố dư cuối: 9.250.000 VNĐ", 720000L),
            Triple("VietinBank", "Tài khoản ***007 vừa bị trừ 135.000đ | SD khả dụng: 410.000đ", -135000L),
            Triple("Agribank", "TK ***008 PS NO: 155,000 VND. SDTK: 650,000 VND", -155000L),
            Triple("ACB", "TK **009 được cộng 45.000 VND. Số dư sau GD: 55.000 VND", 45000L),
            Triple("Sacombank", "TK ***010 đã chuyển khoản thành công VND 60,500.00. SD cuối: VND 830,000", -60500L)
        )
        for ((bank, content, expected) in samples) checkMovement(bank, notice(content), expected)
    }

    @Test fun formattingVariantsIncludeUnicodeSpacesCurrencyBeforeAmountAndSeparateTitles() {
        listOf("1 250 000", "1\u00a0250\u00a0000", "1\u202f250\u202f000", "1 250 000,00",
            "1.250.000", "1,250,000.00").forEach { number ->
            checkMovement(number, notice("−$number VNĐ\nSD khả dụng: +9.000.000 VNĐ", "Biến động số dư"), -1250000)
            checkMovement(number, notice("PS：VND ＋$number | SD: VND 7000000"), 1250000)
        }
        checkMovement("Credit", notice("Bạn vừa nhận 39.000 đồng. Số dư hiện tại: 170.000đ"), 39000)
        checkMovement("Debit", notice("Chuyển khoản thành công 52.000 VND. Số dư còn lại 190.000 VND"), -52000)
        checkMovement("English", notice("Account **111 credited with VND 23,000. Available balance: VND 94,000"), 23000)
    }

    @Test fun separateFieldsOfOneReceiptKeepTheReferenceWithoutMergingIndependentItems() {
        val lines = listOf("TK: **012", "Ngày GD: 05-12-2026", "Số tiền GD: -79 500 VND",
            "SD khả dụng: 230 000 VND", "Mã GD: AB012345")
        val input = notice("", "Biến động số dư", lines)
        checkMovement("Fields", input, -79500)
        val row = NotificationIntake.prepare(input, "Fields").single()
        assertEquals(NotificationIntake.hash("test.bank|ab012345"), row.referenceKey)
        val grouped = notice("", "Biến động số dư", listOf("PS: +50.000VND. Ref: AA000001",
            "PS: -15.000VND. Ref: AA000002", "PS: -35.000VND. Trạng thái: thất bại"))
        val result = NotificationIntake.prepare(grouped, "Batch")
        assertEquals(listOf(50000L, 15000L), result.map { it.amount })
        assertTrue(result.all { it.state == ImportState.PENDING })
        assertTrue(NotificationIntake.prepare(input.copy(lines = lines + "Trạng thái: chờ duyệt"), "Fields").isEmpty())
    }

    @Test fun aMemoInTheFirstReceiptCannotHideOtherMovementsInTheSameBatch() {
        val lines = listOf("PS: -16.000 VND. Ref: AA000001. ND: cafe",
            "PS: +26 000 VNĐ. Ref: AA000002. ND: tra lai")
        for (input in listOf(notice(lines.joinToString("\n")), notice("", lines = lines))) {
            val entries = NotificationIntake.prepare(input, "Batch")
            assertEquals(listOf(16000L, 26000L), entries.map { it.amount })
            assertEquals(listOf(false, true), entries.map { it.isIncome })
            assertTrue(entries.all { it.state == ImportState.PENDING })
        }
    }

    @Test fun dottedReferenceIsNotTruncatedOrExtendedIntoTransferMemo() {
        val first = "Số dư TK VCB xxx001 +51,000 VND lúc 10:00. Ref 123456.051226.100001.ND: abc"
        val other = first.replace("100001", "100002")
        assertEquals("123456.051226.100001", BankNotificationParser.transactionReference(first))
        val a = NotificationIntake.prepare(notice(first), "VCB").single()
        val b = NotificationIntake.prepare(notice(other), "VCB").single()
        assertNotEquals(a.dedupeKey, b.dedupeKey)
    }

    @Test fun noBalanceIncludingOverdraftBecomesAPayment() {
        for (label in listOf("SD khả dụng", "SDKD", "SD TK", "Số dư còn lại", "Số dư hiện tại", "SD KD", "Số dư mới",
            "Số dư sau giao dịch", "SD sau GD", "Số dư cuối", "Số dư TK", "Số dư khả dụng của tài khoản",
            "Available balance", "Closing balance", "Số dư Tài khoản ***012", "Số dư TK VCB xxxx0001")) {
            assertNull(label, BankNotificationParser.parse("TK **001 |$label: -4 000 000 VND"))
            assertNull(label, BankNotificationParser.parse("TK **001 ghi nợ 10 USD│$label: 4.000.000 VNĐ"))
            checkMovement(label, notice("TK **001 ghi có 120.000 VNĐ│$label: -4.000.000 VNĐ"), 120000)
        }
    }

    @Test fun maskedMovementMustNotChangeWalletEvenOnRecovery() {
        val opening = WalletBalance(0).checkpoint(2_000_000, opening = true)
        for (label in balanceLabels) {
            val body = "TK **1234 ghi nợ *** VND. $label: 1.900.000 VND. Mã GD: FT9123456"
            for (recovered in listOf(false, true)) {
                val entries = NotificationIntake.prepare(notice(body), "Test", recovered)
                val provisional = selectProvisionalTransactions(entries, emptySet(), emptySet(), emptySet())
                val wallet = WalletSnapshot(provisionalTransactions = provisional, balanceHistory = listOf(opening))
                assertEquals(body, 2_000_000L, wallet.balance.amount)
                assertTrue(body, entries.none { it.amount != null || it.state == ImportState.PENDING })
            }
            assertNull(label, BankNotificationParser.parse("TK **1234 ghi có ***. $label: VND +1,900,000"))
            assertNull(label, BankNotificationParser.parse("TK **1234 | $label: -1.900.000 VNĐ"))
        }
    }

    @Test fun extendedBalanceLabelsDoNotHideReadablePayments() {
        for (label in balanceLabels) {
            checkMovement(label, notice("TK **1234 ghi nợ 100.000 VND. $label: 1.900.000 VND"), -100_000)
            checkMovement(label, notice("TK **1234 ghi có VND 100,000\n$label: VND +2,100,000"), 100_000)
        }
        checkMovement("balance first", notice("SD TK sau GD: 1.900.000 VND | TK **1234 ghi nợ 100.000 VND"), -100_000)
        checkMovement("heading", notice("Biến động số dư: -100.000 VND. SD TK sau GD: 1.900.000 VND"), -100_000)
        checkMovement("labelled field", notice("Biến động số dư | Số tiền GD: +100.000 VND"), 100_000)
        checkMovement("debit card", notice("Thẻ ghi nợ VISA -100.000 VND. Số dư thẻ ghi nợ: 1.900.000 VND"), -100_000)
    }

    @Test fun balanceDoesNotInheritDebitFromTitleOrNeighbouringFields() {
        val balance = "Số dư tài khoản hiện tại: 1.900.000 VND"
        val title = "TK **1234 ghi nợ *** VND"
        for (input in listOf(notice(balance, title), notice("", title, listOf(balance, "Mã GD: FT9123456")),
            notice("").copy(bigText = "$title\n$balance"))) {
            assertTrue(input.toString(), NotificationIntake.prepare(input, "Test").none { it.amount != null })
        }
    }

    @Test fun maskedReceiptInBatchDoesNotHideOrInflateOtherTransactions() {
        val input = notice("", lines = listOf(
            "TK **1234 ghi nợ *** VND. Số dư tài khoản hiện tại: 1.900.000 VND. Mã GD: FT900001",
            "TK **1234 ghi có 20.000 VND. SD TK sau GD: 1.920.000 VND. Mã GD: FT900002",
            "TK **1234 ghi nợ 50.000 VND. Số dư khả dụng sau giao dịch: 1.870.000 VND. Mã GD: FT900003"
        )).copy(isGroupSummary = true)
        val entries = NotificationIntake.prepare(input, "Test")
        val totals = selectProvisionalTransactions(entries, emptySet(), emptySet(), emptySet())
        assertEquals(2, entries.count { it.state == ImportState.PENDING })
        assertEquals(-30_000L, WalletSnapshot(provisionalTransactions = totals).balance.amount)
    }

    @Test fun neverGuessFromAmbiguousPendingOrNonTransactionContent() {
        for (body in listOf("PS: +12 34 000 VND", "PS: +1,250.000 VND", "PS: +12.50 VND",
            "TK **002 PS: +0 VND", "PS: +20 USD. SD khả dụng: 2.500.000 VNĐ",
            "Số dư TK VCB xxxx0001: +50,000 lúc 12:00. Ref: 123456.010203.010203",
            "TK **003 thanh toán thành công 25 USD. Phí: 1.250 VND", "TK **001 ND: +500.000 VND",
            "TK **001 Nội dung GD: +15.000 VNĐ", "Ghi Có: -21 000 VND", "PS Nợ: +32 000 VND",
            "TK **004. PS: +90 000 VND đang chờ phê duyệt", "GD: +80 000 VND không thành công",
            "TK **005 được tặng 50.000 đồng", "Tặng ngay +80.000 VND vào tài khoản",
            "Thông báo ưu đãi: PS: +120 000 VNĐ", "Bạn có thay đổi số dư tài khoản",
            "OTP: 000000. GD: -150 000 VND", "PS: +50 000 VND | PS: -10 000 VND")) {
            assertNull(body, BankNotificationParser.parse(body))
            assertFalse(body, NotificationIntake.prepare(notice(body), "Test").any { it.amount != null })
        }
    }
}
