package com.example.smartpay

import com.example.smartpay.data.SpendingCategory
import com.example.smartpay.notifications.BankNotificationParser
import org.junit.Assert.*
import org.junit.Test

class BankNotificationParserTest {
    @Test fun debitUsesChangeNotRemainingBalance() {
        val parsed = BankNotificationParser.parse("Biến động số dư\nTK **1234 GD: -65,000 VND. Số dư: 5,935,000 VND. ND: HIGHLANDS COFFEE")!!
        assertEquals(65_000, parsed.amount)
        assertFalse(parsed.isIncome)
        assertEquals(SpendingCategory.FOOD, parsed.category)
    }

    @Test fun creditSupportsVietnameseSeparatorsAndCase() {
        val parsed = BankNotificationParser.parse("TK **5678 +15.000.000 VND. SD: 20.000.000 VND")!!
        assertEquals(15_000_000, parsed.amount)
        assertTrue(parsed.isIncome)
        assertNull(parsed.category)
    }

    @Test fun handlesDotCommaCurrencyAndUnicodeMinus() {
        listOf("65,000.00 VND", "65.000,00 VND", "65000.00 VND", "65000 đ", "65000 ₫", "65000 đồng").forEach {
            assertEquals(it, 65_000L, BankNotificationParser.parse("TK 123 GD: −$it")!!.amount)
        }
    }

    @Test fun completedDebitAndCreditWithoutSigns() {
        assertFalse(BankNotificationParser.parse("TK 123 ghi nợ 500,000 VND. Số dư: 1,000,000 VND")!!.isIncome)
        assertTrue(BankNotificationParser.parse("TK 123 ghi có 500,000 VND. Số dư: 1,000,000 VND")!!.isIncome)
    }

    @Test fun rejectsBalanceOnlyIncludingNegativeBalance() {
        listOf("Số dư: 10,000,000 VND", "SD: -65,000 VND", "Số dư khả dụng: +65,000 VND", "Balance: 50,000 VND").forEach {
            assertNull(it, BankNotificationParser.parse(it))
        }
    }

    @Test fun rejectsOtpFailedPendingPromotionalAndRequestNotifications() {
        listOf("OTP 123456", "Mã xác thực 123456", "Giao dịch không thành công", "Giao dịch thất bại",
            "Giao dịch đang xử lý", "Yêu cầu thanh toán", "Ưu đãi hoàn tiền", "Khuyến mãi").forEach {
            assertNull(it, BankNotificationParser.parse("$it; TK 123 -500,000 VND"))
        }
    }

    @Test fun rejectsAmbiguousMultipleTransactions() {
        assertNull(BankNotificationParser.parse("TK123 -50,000 VND; TK123 -70,000 VND"))
    }

    @Test fun rejectsMalformedFractionalOrZeroAmounts() {
        listOf("65,01", "65.25", "6,50,000", "0", "999999999999999999999").forEach {
            assertNull(it, BankNotificationParser.parse("TK123 -$it VND"))
        }
    }

    @Test fun rejectsForeignCurrencyAndMissingDirection() {
        assertNull(BankNotificationParser.parse("TK123 -50 USD. Số dư: 10,000,000 VND"))
        assertNull(BankNotificationParser.parse("Giao dịch 50,000 VND"))
        assertNull(BankNotificationParser.parse("Nội dung bị ẩn"))
        assertNull(BankNotificationParser.parse(""))
    }

    @Test fun currencyBeforeCardDebitKeepsTheActualAmountAndSkipsTheBalance() {
        val receipt = BankNotificationParser.parse("Visa ghi nợ VND 127,500.00. Số dư: VND 900,000")!!
        assertEquals(127_500L, receipt.amount)
        assertFalse(receipt.isIncome)
        assertNull(BankNotificationParser.parse("Visa -5 USD. Số dư: VND 900,000"))
    }

    @Test fun unknownMerchantRemainsUnclassified() {
        assertNull(BankNotificationParser.parse("TK123 -100,000 VND; ND: chuyen tien")!!.category)
    }

    @Test fun grabFoodIsFoodRatherThanTransport() {
        assertEquals(SpendingCategory.FOOD, BankNotificationParser.parse("TK123 -50,000 VND. ND GRABFOOD")!!.category)
        assertEquals(SpendingCategory.TRANSPORT, BankNotificationParser.parse("TK123 -50,000 VND. ND GRAB")!!.category)
    }

    @Test fun sameReferenceDeduplicatesAcrossNotificationIdsAndRestart() {
        val parsed = BankNotificationParser.parse("TK123 -50,000 VND. Ma GD: FT123456789")!!
        assertNotNull(parsed.reference)
        assertEquals(BankNotificationParser.dedupeKey("bank", "first", 100, parsed), BankNotificationParser.dedupeKey("bank", "second", 200, parsed))
        assertNotEquals(BankNotificationParser.dedupeKey("bank", "first", 100, parsed), BankNotificationParser.dedupeKey("another.bank", "first", 100, parsed))
    }

    @Test fun repeatedEventIsStableButEqualPaymentsAtDifferentTimesAreDistinct() {
        val parsed = BankNotificationParser.parse("TK123 -50,000 VND")!!
        val first = BankNotificationParser.dedupeKey("bank", "reused-id", 100, parsed)
        assertEquals(first, BankNotificationParser.dedupeKey("bank", "reused-id", 100, parsed))
        assertNotEquals(first, BankNotificationParser.dedupeKey("bank", "reused-id", 200, parsed))
    }

    @Test fun updatedTextForSamePostedEventDoesNotDuplicate() {
        val first = BankNotificationParser.parse("TK123 -50,000 VND. SD: 500,000 VND")!!
        val updated = BankNotificationParser.parse("TK123 -50,000 VND. SD: 450,000 VND. ND GRAB")!!
        assertEquals(BankNotificationParser.dedupeKey("bank", "event", 100, first), BankNotificationParser.dedupeKey("bank", "event", 100, updated))
    }

    @Test fun arbitrarySignedAmountWithoutTransactionContextIsIgnored() {
        assertNull(BankNotificationParser.parse("Voucher -50,000 VND"))
    }

    @Test fun zeroFractionDoesNotBecomeThousands() {
        assertEquals(65L, BankNotificationParser.parse("TK123 -65,00 VND")!!.amount)
    }
}
