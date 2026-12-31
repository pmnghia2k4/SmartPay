package com.example.smartpay

import com.example.smartpay.data.*
import com.example.smartpay.notifications.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class PersonalCategoriesTest {
    private val day = LocalDate.of(2026, 12, 15)
    private val cafe = "Cà phê Ven Hồ"
    private val food = SpendingCategory.FOOD
    private val outing = requireNotNull(SpendingCategory.custom("Đi chơi"))
    private val available = SpendingCategory.entries + outing
    private fun row(id: Long, category: SpendingCategory? = outing, text: String = cafe) =
        Transaction(id, text, 45_000, day.minusDays(10 - id), category)

    @Test fun usesConfirmedCustomChoiceAndAdaptsAfterCorrectionsOrDeletion() {
        val example = row(1)
        fun prediction(history: List<Transaction>) = PersonalCategories(history).suggest("CA PHE VEN HO 123", available)
        assertEquals(PersonalMatch(outing, 1), prediction(listOf(example)))
        assertEquals(PersonalMatch(food, 1), prediction(listOf(example.copy(category = food))))
        assertNull(prediction(emptyList()))
        assertNull(PersonalCategories(listOf(example)).suggest(cafe, SpendingCategory.entries))
        assertNull(prediction(listOf(example.copy(isIncome = true), example.copy(needsReview = true),
            example.copy(source = "Bank"), row(3, null), row(4, SpendingCategory.OTHER))))
    }

    @Test fun ambiguousChoicesAbstainAndConsistentCorrectionsWin() {
        val a = row(1, food)
        val b = row(2)
        assertNull(PersonalCategories(listOf(a, b)).suggest(cafe, available))
        assertEquals(PersonalMatch(outing, 2), PersonalCategories(listOf(row(3), a, b)).suggest(cafe, available))
        assertNull(PersonalCategories(listOf(row(3, food), row(2), row(1))).suggest(cafe, available))
    }

    @Test fun nearestNeighbourVoteRequiresTwoSimilarRecords() {
        val a = row(1, outing, "Cà phê Ven Hồ sáng")
        val b = row(2, outing, "Cà phê Ven Hồ tối")
        assertNull(PersonalCategories(listOf(a)).suggest(cafe, available))
        val personal = PersonalCategories(listOf(a, b))
        assertEquals(PersonalMatch(outing, 2), personal.suggest(cafe, available))
        assertNull(personal.suggest("vé tàu", available))
        assertNull(personal.suggest("Cà phê", available))
    }

    @Test fun onlyFundedCategoriesInTheCorrectMonthCanBeSuggested() {
        val month = YearMonth.from(day)
        val millis = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val sample = NotificationIntake.prepare(NotificationEnvelope("bank", "entry", millis, millis,
            text = "TK123 -50,000 VND. ND: Ca phe Ven Ho"), "Bank").single().copy(category = food)
        val inactive = mapOf(outing to 0L, SpendingCategory.OTHER to 45_000L, food to 0L)
        val funded = inactive + (outing to 100_000L)
        assertTrue(inactive.activeBudgetCategories().isEmpty())
        assertEquals(listOf(outing), funded.activeBudgetCategories())
        fun predict(limits: Map<SpendingCategory, Long>) = WalletSnapshot(transactions = listOf(row(1)),
            budgetHistory = mapOf(month.minusMonths(1).toString() to funded, month.toString() to limits))
            .personalize(sample)
        assertNull(predict(emptyMap()).category)
        assertNull(predict(inactive).category)
        assertEquals(0, predict(inactive).personalMatches)
        assertEquals(food, predict(inactive + (food to 1L)).category)
        assertEquals(outing, predict(funded).category)
        assertNull(WalletSnapshot().personalize(sample.copy(learningKey = null)).category)
    }

    @Test fun merchantKeyDoesNotIncludeTrailingFieldsOrSharedGroupHeading() {
        val expected = PersonalCategories.keyFor(cafe)
        assertNotNull(expected)
        assertEquals(expected, BankNotificationParser.learningKey("TK -50000 VND Merchant:Ca phe Ven Ho\nSo the 1234"))
        assertEquals(expected, BankNotificationParser.learningKey("Thẻ ghi nợ tại Cà Phê Ven Hồ lúc 15:30"))
        assertNull(BankNotificationParser.learningKey("Tài khoản trừ 50000 VND tại ngân hàng SmartPay"))
        val group = NotificationEnvelope("bank", "group", 101, 101, title = "Merchant: Ca phe Ven Ho",
            lines = listOf("TK123 -50000 VND. ND: Ca phe Ven Ho", "TK123 -70000 VND"), isGroupSummary = true)
        val entries = NotificationIntake.prepare(group, "Bank")
        assertEquals(2, entries.size)
        assertEquals(expected, entries.single { it.amount == 50_000L }.learningKey)
        assertNull(entries.single { it.amount == 70_000L }.learningKey)
    }

    @Test fun bankMemoMatchesManualEntryWithoutRetainingTextOrNumbers() {
        val millis = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        fun parse(text: String) = NotificationIntake.prepare(NotificationEnvelope("bank", "notice",
            millis, millis, text = text), "Ngân hàng").single()
        val spend = parse("TK123 -50,000 VND. ND: Ca phe Ven Ho 7788; SD: 200,000 VND. Ma GD: FT777888")
        assertEquals(PersonalCategories.keyFor(cafe), spend.learningKey)
        assertTrue(requireNotNull(spend.learningKey).matches(Regex("[0-9a-f]{64}")))
        assertFalse(spend.toString().contains("Ven Ho"))
        val budgets = mapOf(YearMonth.from(day).toString() to mapOf(outing to 100_000L))
        val wallet = WalletSnapshot(transactions = listOf(row(1)), budgetHistory = budgets)
        assertEquals(outing, wallet.personalize(spend).category)
        assertEquals(1, wallet.personalize(spend).personalMatches)
        assertNull(wallet.copy(budgetHistory = emptyMap()).personalize(spend).category)
        assertNull(parse("TK123 +50,000 VND. ND: Ca phe Ven Ho").learningKey)
        assertNull(parse("Tài khoản 123 bị trừ 50,000 VND. SD: 100,000 VND").learningKey)
        assertNull(parse("TK123 -50,000 VND. ND: Chuyen khoan 12345").learningKey)
        assertNull(parse("TK123 -50,000 VND. OTP 123456").learningKey)
    }
}
