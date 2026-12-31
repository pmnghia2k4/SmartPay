package com.example.smartpay

import com.example.smartpay.data.ExpenseClassifier
import com.example.smartpay.data.SuggestionBasis
import com.example.smartpay.data.SpendingCategory
import com.example.smartpay.notifications.BankNotificationParser
import com.example.smartpay.notifications.ImportState
import com.example.smartpay.notifications.NotificationEnvelope
import com.example.smartpay.notifications.NotificationIntake
import org.junit.Assert.*
import org.junit.Test

class ExpenseClassifierTest {
    @Test fun reasonsFollowTheDecisionAndKeepOriginalVietnamese() {
        val coffee = requireNotNull(ExpenseClassifier.explain("Mua cà phê sáng"))
        assertEquals(SuggestionBasis.KEYWORD, coffee.basis)
        assertEquals("cà phê", coffee.evidence)
        val product = requireNotNull(ExpenseClassifier.explain("Mua máy pha cà phê"))
        assertEquals(SpendingCategory.SHOPPING, product.category)
        assertEquals("máy pha cà phê", product.evidence)
        val learned = requireNotNull(ExpenseClassifier.explain("BÚN RIÊU CUA 815372"))
        assertEquals(SuggestionBasis.MODEL, learned.basis)
        assertEquals(SpendingCategory.FOOD, learned.category)
        assertTrue(learned.evidence in listOf("BÚN", "RIÊU", "CUA"))
        val health = requireNotNull(SpendingCategory.custom("Y tế"))
        assertEquals(SuggestionBasis.BUDGET_NAME,
            ExpenseClassifier.explain("Chi y tế", budgets = listOf(health))?.basis)
        assertEquals(SuggestionBasis.PURPOSE,
            ExpenseClassifier.explain("Phí khám bệnh", budgets = listOf(health))?.basis)
        assertNull(ExpenseClassifier.explain("Phí khám bệnh", budgets = emptyList()))
        assertNull(ExpenseClassifier.explain("ShopeeFood và GrabBike"))
    }

    @Test fun distinguishesServicesThatShareABrandAndSimilarVietnamesePhrases() {
        val examples = mapOf(
            "GRAB*FOOD VN" to SpendingCategory.FOOD,
            "GrabBike_1023" to SpendingCategory.TRANSPORT,
            "GRAB-MART" to SpendingCategory.SHOPPING,
            "Shopee Food - order 334" to SpendingCategory.FOOD,
            "Shopee - đơn 8823" to SpendingCategory.SHOPPING,
            "Tiền nhà hàng" to SpendingCategory.FOOD,
            "Tiền nhà tháng 8" to SpendingCategory.HOUSING,
            "Mua máy pha cà phê mini" to SpendingCategory.SHOPPING,
            "Tiền điện sinh hoạt" to SpendingCategory.HOUSING,
            "Tiền nước ép cam" to SpendingCategory.FOOD,
            "Tiền nước hoa" to SpendingCategory.SHOPPING
        )
        examples.forEach { (text, category) -> assertEquals(text, category, ExpenseClassifier.suggest(text)) }
    }

    @Test fun handlesPaymentNoiseInTheModelWithoutMerchantRules() {
        val cases = mapOf(
            "vietqr CK BUN_RIEU_CUA 376" to SpendingCategory.FOOD,
            "NAPAS QR - phi giu xe may" to SpendingCategory.TRANSPORT,
            "POS*ao thun the thao 2026" to SpendingCategory.SHOPPING,
            "TT cuoc internet cap quang" to SpendingCategory.HOUSING
        )
        for ((text, expected) in cases) {
            assertNull(text, ExpenseClassifier.suggest(text, useModel = false))
            assertEquals(text, expected, ExpenseClassifier.suggest(text))
            val notice = "TK 123 -50.000 VND. ND: $text; Ma GD: FT901280; SD: 360.000 VND"
            assertEquals(text, expected, BankNotificationParser.parse(notice)?.category)
        }
    }

    @Test fun rejectsUnsupportedPaymentsAndConflictingMerchants() {
        listOf(
            "Nạp tiền điện thoại", "Tiền điện thoại tháng 6", "Mua thẻ điện thoại",
            "Nạp ví Shopee Pay", "Bảo hiểm xe máy", "Nhà thuốc", "Trả nợ tiền nhà",
            "Grab Express", "GrabBike và ShopeeFood", "VIETQR CK FT981230",
            "TK 6688 POS VND 200000", "Phí thường niên thẻ Shopee",
            "Grab Pay", "ShopeePay", "Mua", "CK mua đồ", "VIETQR nhà", "TT nước"
        ).forEach { assertNull(it, ExpenseClassifier.suggest(it)) }
    }

    @Test fun bankSenderAndBalanceDoNotHideThePurposeOrCreateASuggestion() {
        val prefix = "TK ***271 -45.000 VND. ND: Nguyen Van A chuyen tien "
        val suffix = "; SD: 250.000 VND; Ma GD: FT987123"
        val lunch = requireNotNull(BankNotificationParser.parse(prefix + "an trua" + suffix))
        val generic = requireNotNull(BankNotificationParser.parse(prefix + "cho ban" + suffix))
        assertEquals(SpendingCategory.FOOD, lunch.category)
        assertNull(generic.category)
        assertEquals(lunch.copy(category = null), generic)
    }

    @Test fun modelClassifiesVietnameseDescriptionsOutsideTheMerchantRules() {
        val expected = mapOf(
            "BÚN BÒ buổi trưa" to SpendingCategory.FOOD,
            "tra sua dao" to SpendingCategory.FOOD,
            "vé xe buýt nội thành" to SpendingCategory.TRANSPORT,
            "GUI XE" to SpendingCategory.TRANSPORT,
            "mua áo khoác mới" to SpendingCategory.SHOPPING,
            "giày thể thao nam" to SpendingCategory.SHOPPING,
            "cước wifi gia đình" to SpendingCategory.HOUSING,
            "phí quản lý căn hộ" to SpendingCategory.HOUSING
        )
        expected.forEach { (text, category) -> assertEquals(text, category, ExpenseClassifier.suggest(text)) }
    }

    @Test fun vagueAndOutOfScopeExpensesRemainUnclassified() {
        listOf("", "CK QR 882745", "chuyển tiền nội bộ", "Nguyễn Văn An", "phí khám bệnh", "XYZQWZ").forEach {
            assertNull(it, ExpenseClassifier.suggest(it))
        }
    }

    @Test fun eachBankItemGetsItsOwnCategoryWithoutChangingIdentityOrAmount() {
        val envelope = NotificationEnvelope("bank", "id", 1000, 1000, isGroupSummary = true, lines = listOf(
            "TK123 -50.000 VND. ND: BÚN BÒ buổi trưa; Mã GD: AB778800",
            "TK123 -12.000 VND. ND: Vé xe buýt nội thành; Mã GD: AB778801",
            "TK123 +80.000 VND. ND: mua áo khoác; Mã GD: AB778802"
        ))
        val entries = NotificationIntake.prepare(envelope, "Test")
        assertEquals(listOf(50_000L, 12_000L, 80_000L), entries.map { it.amount })
        assertEquals(listOf(SpendingCategory.FOOD, SpendingCategory.TRANSPORT, null), entries.map { it.category })
        assertTrue(entries.all { it.state == ImportState.PENDING })
        val replay = NotificationIntake.prepare(envelope, "Test", recovered = true)
        assertEquals(entries.map { it.dedupeKey }, replay.map { it.dedupeKey })
    }

    @Test fun referencesAndRejectedNotificationsDoNotSuggestExpenses() {
        val generic = "TK123 -25.000 VND. ND: chuyển khoản; Ref: cafe-123456"
        assertNull(BankNotificationParser.parse(generic)!!.category)
        listOf("Ưu đãi", "Giao dịch thất bại", "OTP 223311").forEach {
            assertNull(BankNotificationParser.parse("$it TK123 -25.000 VND. ND: bún bò"))
        }
    }

    @Test fun merchantInTitleOnlyAppliesToAnIndividualReceipt() {
        val receipt = NotificationEnvelope("bank", "id", 1000, 1000, title = "Trà sữa đào",
            text = "TK123 -55.000 VND. Ma GD: AB778800")
        assertEquals(SpendingCategory.FOOD, NotificationIntake.prepare(receipt, "Test").single().category)
        val batch = receipt.copy(isGroupSummary = true, lines = listOf(receipt.text,
            "TK123 -12.000 VND. Ma GD: AB778801"))
        assertTrue(NotificationIntake.prepare(batch, "Test").all { it.category == null })
    }
}
