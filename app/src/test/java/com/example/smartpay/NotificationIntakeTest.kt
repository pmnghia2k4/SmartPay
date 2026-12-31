package com.example.smartpay

import com.example.smartpay.data.ImportSettings
import com.example.smartpay.notifications.*
import org.junit.Assert.*
import org.junit.Test

class NotificationIntakeTest {
    @Test fun hashesRemainCompatibleWithExistingSha256Keys() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", NotificationIntake.hash("abc"))
    }
    private fun envelope(body: String = "", lines: List<String> = emptyList(), summary: Boolean = false) =
        NotificationEnvelope("bank", "key", 200, 200, text = body, lines = lines, isGroupSummary = summary)

    @Test fun groupedLinesPreserveEveryIdentifiableTransaction() {
        val entries = NotificationIntake.prepare(envelope(lines = listOf(
            "TK123 -50,000 VND. Ma GD: FT111111", "TK123 +70,000 VND. Ma GD: FT222222"), summary = true), "Bank")
        assertEquals(listOf(50_000L, 70_000L), entries.map { it.amount })
        assertTrue(entries.all { it.state == ImportState.PENDING })
        assertNotEquals(entries[0].dedupeKey, entries[1].dedupeKey)
    }

    @Test fun multilineBigTextIsNotDiscarded() {
        val input = envelope().copy(bigText = "TK123 -50,000 VND. Ma GD: FT111111\nTK123 -50,000 VND. Ma GD: FT222222")
        assertEquals(2, NotificationIntake.prepare(input, "Bank").count { it.state == ImportState.PENDING })
    }

    @Test fun titleRepeatingAmountDoesNotCauseFalseAmbiguity() {
        val entry = NotificationIntake.prepare(envelope("TK123 -50,000 VND").copy(title = "TK123 -50,000 VND"), "Bank").single()
        assertEquals(ImportState.PENDING, entry.state)
        assertEquals(50_000L, entry.amount)
    }

    @Test fun singleCardDetailsRetainTheAmountFromTheCollapsedReceipt() {
        val single = envelope("TK123 -45.500 VND").copy(title = "Visa", bigText = "Thanh toán bằng thẻ. RRN: 123456789012")
        val receipt = NotificationIntake.prepare(single, "Bank").single()
        assertEquals(45_500L, receipt.amount)
        assertTrue(receipt.cardNotice)
        assertTrue(receipt.hasReference)
        assertEquals(NotificationIntake.hash("bank|123456789012"), receipt.referenceKey)
        assertTrue(NotificationIntake.prepare(single.copy(bigText = "Giao dịch thất bại"), "Bank").isEmpty())
    }

    @Test fun groupWithoutReferenceIsReviewableInsteadOfSilentlyDroppedOrDoubleCounted() {
        val entries = NotificationIntake.prepare(envelope(lines = listOf("TK123 -50,000 VND", "TK123 -70,000 VND"), summary = true), "Bank")
        assertEquals(2, entries.size)
        assertTrue(entries.all { it.state == ImportState.REVIEW })
    }

    @Test fun activeRescanKeepsSameIdentityAndMarksRecovery() {
        val input = envelope("TK123 -50,000 VND. Ma GD: FT111111")
        val live = NotificationIntake.prepare(input, "Bank").single()
        val recovery = NotificationIntake.prepare(input, "Bank", recovered = true).single()
        assertEquals(live.id, recovery.id)
        assertTrue(recovery.recovered)
    }

    @Test fun bankReusingNotificationIdForNewPaymentProducesAnotherReceipt() {
        val input = envelope("TK123 -50,000 VND")
        val first = NotificationIntake.prepare(input, "Bank").single()
        val second = NotificationIntake.prepare(input.copy(postTime = 300), "Bank").single()
        assertNotEquals(first.id, second.id)
        assertNotEquals(first.receiptId, second.receiptId)
    }

    @Test fun unknownAmountsWithoutReferencesAreSkippedOnIntakeAndRecovery() {
        for (body in listOf("", "Nội dung đã bị ẩn", "TK123 -25 USD", "Số dư: 1.000.000 VND")) {
            for (recovered in listOf(false, true)) {
                assertTrue(body, NotificationIntake.prepare(envelope(body), "Bank", recovered).isEmpty())
            }
        }
        val mixed = envelope(lines = listOf("Nội dung đã bị ẩn", "TK123 -20.000 VND"), summary = true)
        assertEquals(20_000L, NotificationIntake.prepare(mixed, "Bank").single().amount)
    }

    @Test fun otpInTitleIsExcludedAndNeverFingerprinted() {
        val first = NotificationIntake.prepare(envelope("TK123 -50,000 VND. 123456").copy(title = "OTP"), "Bank").single()
        val changedOtp = NotificationIntake.prepare(envelope("TK123 -50,000 VND. 654321").copy(title = "OTP"), "Bank").single()
        assertEquals(ImportState.IGNORED, first.state)
        assertNull(first.amount)
        assertEquals(first.fingerprint, changedOtp.fingerprint)
    }

    @Test fun rejectedPartsDoNotHideValidSiblingTransactions() {
        val entries = NotificationIntake.prepare(envelope(lines = listOf("OTP 123456", "TK123 -50,000 VND. Ma GD: FT111111")), "Bank")
        assertEquals(listOf(ImportState.IGNORED, ImportState.PENDING), entries.map { it.state })
    }

    @Test fun activationGateExcludesOldUnselectedOrDisabledSourcesDuringRecovery() {
        val settings = ImportSettings(true, setOf("bank", "new.bank"), 100, sourceStartedAt = mapOf("new.bank" to 180))
        assertFalse(settings.accepts("bank", 99))
        assertTrue(settings.accepts("bank", 100))
        assertFalse(settings.accepts("new.bank", 179))
        assertTrue(settings.accepts("new.bank", 180))
        assertFalse(settings.accepts("unknown", 500))
        assertFalse(settings.copy(enabled = false).accepts("bank", 500))
    }

    @Test fun offersAndUnrelatedBankNewsNeverEnterTheInboxEvenOnRecovery() {
        val inputs = listOf(
            envelope("TK123 +200.000 VND").copy(title = "QUÀ TẶNG cho khách hàng"),
            envelope("Kích hoạt thẻ để nhận ngay +500.000 VND vào tài khoản"),
            envelope("Mời bạn trải nghiệm dịch vụ mới"),
            envelope("Khám phá bộ sưu tập mùa hè"), envelope("Tài khoản của bạn vừa đăng nhập trên thiết bị mới"),
            envelope("TK123 +500000 VND. Ma GD: FT123456").copy(isPromotion = true))
        inputs.forEach { input ->
            assertTrue(NotificationIntake.prepare(input, "Bank").isEmpty())
            assertTrue(NotificationIntake.prepare(input, "Bank", recovered = true).isEmpty())
        }
    }

    @Test fun adverseStatusInAnyRepresentationOverridesAValidLookingAmount() {
        val amount = "TK123 -90.000 VND. Ma GD: FT123456"
        for (status in listOf("Giao dịch không thành công", "GD thất bại", "Giao dich bi tu choi",
            "Thanh toán đã hủy", "Số dư không đủ", "Chờ xác nhận", "Transaction declined",
            "Transaction not completed", "Insufficient funds", "Trạng thái: Lỗi")) {
            val inputs = listOf(envelope(amount).copy(title = status),
                envelope(amount).copy(additionalHeaders = listOf(status)),
                envelope(status).copy(bigText = amount), envelope(amount).copy(bigText = "$amount\n$status"),
                envelope(status, lines = listOf(amount)))
            inputs.forEach { assertTrue(status, NotificationIntake.prepare(it, "Bank").isEmpty()) }
        }
        assertTrue(NotificationIntake.prepare(envelope(lines = listOf(amount, "Trạng thái: Thất bại")), "Bank").isEmpty())
        assertTrue(NotificationIntake.prepare(envelope("Giao dịch không thực hiện được",
            lines = listOf(amount, "Mã GD: FT123456")), "Bank").isEmpty())
        assertTrue(NotificationIntake.prepare(envelope("$amount. ND: Thanh toán không thành công"), "Bank").isEmpty())
    }

    @Test fun mixedGroupsKeepOnlyTheIndependentPostedMovement() {
        val parts = listOf("Tặng ngay +500.000 VND vào tài khoản", "TK456 -90.000 VND. Trạng thái: Đã hủy",
            "TK123 ghi có 75.000 VND. Ma GD: FT765432")
        for (notice in listOf(envelope(body = parts[1], lines = parts, summary = true),
            envelope(body = "Giao dịch không thành công", lines = listOf(parts.last(), "Giao dịch không thành công"), summary = true),
            envelope().copy(bigText = parts.joinToString("\n"), isGroupSummary = true),
            envelope().copy(bigText = parts.joinToString("\n")))) {
            val entry = NotificationIntake.prepare(notice, "Bank").single()
            assertEquals(ImportState.PENDING, entry.state)
            assertTrue(entry.isIncome)
            assertEquals(75_000L, entry.amount)
        }
    }

    @Test fun aRealCreditOrDebitCanMentionMarketingWordsInTheTransferMemo() {
        val entry = NotificationIntake.prepare(envelope("TK123 ghi có 25.000 VND. ND: hoàn tiền ưu đãi thẻ"), "Bank").single()
        assertTrue(entry.isIncome)
        assertEquals(25_000L, entry.amount)
        val purchase = "TK123 -120.000 VND. ND: mua voucher"
        assertEquals(120_000L, NotificationIntake.prepare(envelope(purchase), "Bank").single().amount)
        assertTrue(NotificationIntake.prepare(envelope("$purchase; Trạng thái: từ chối"), "Bank").isEmpty())
        assertTrue(NotificationIntake.prepare(envelope("$purchase. Giao dịch thất bại"), "Bank").isEmpty())
    }

    @Test fun aMultilineReceiptKeepsItsOwnAmountAndReferenceNextToBalance() {
        val receipt = "TK123 -90.000 VND\nSố dư tài khoản: 2.000.000 VND\nMã GD: FT123456"
        val entry = NotificationIntake.prepare(envelope(receipt), "Bank").single()
        assertEquals(ImportState.PENDING, entry.state)
        assertEquals(90_000L, entry.amount)
        assertTrue(entry.hasReference)
        assertTrue(NotificationIntake.prepare(envelope("TK123 -25 USD"), "Bank").isEmpty())
    }

    @Test fun onlyDedicatedMarketingChannelsAreRejectedByName() {
        for (id in listOf("promotion", "PUSH_MARKETING", "ưu_đãi", "promoChannel")) {
            assertTrue(id, BankNotificationParser.isPromotionalChannel(id))
        }
        for (id in listOf("", "default", "bank_transactions", "transactions_and_promotions")) {
            assertFalse(id, BankNotificationParser.isPromotionalChannel(id))
        }
    }

    @Test fun aPromoFooterDoesNotHideAReferencedReceiptOrItsFailureStatus() {
        val receipt = "TK123 ghi có 40.000 VND. Mã GD: FT123456"
        val offer = "Khám phá ưu đãi mới của ngân hàng"
        val input = envelope(receipt).copy(bigText = "$receipt\n$offer")
        assertEquals(40_000L, NotificationIntake.prepare(input, "Bank").single().amount)
        assertTrue(NotificationIntake.prepare(input.copy(bigText = "$receipt\nGiao dịch bị từ chối\n$offer"), "Bank").isEmpty())
        assertTrue(NotificationIntake.prepare(input.copy(title = "Khuyến mại"), "Bank").isEmpty())
    }
}
