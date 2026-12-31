package com.example.smartpay

import com.example.smartpay.data.*
import com.example.smartpay.notifications.NotificationEnvelope
import com.example.smartpay.notifications.NotificationIntake
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class CustomBudgetClassifierTest {
    private fun budget(name: String) = requireNotNull(SpendingCategory.custom(name))
    private val study = budget("Học tập")
    private val health = budget("Y tế")
    private val funMoney = budget("Giải trí")
    private val own = budget("Dự án Sao Mai")
    private val categories = SpendingCategory.budgetCategories(listOf(study, health, funMoney, own))

    @Test fun purposeBeatsMerchantAndGenericWords() {
        val course = "đăng ký khóa học pha cà phê"
        assertEquals(study, ExpenseClassifier.suggest(course, budgets = categories))
        assertNull(ExpenseClassifier.suggest(course, budgets = listOf(SpendingCategory.FOOD)))
        assertEquals(SpendingCategory.SHOPPING, ExpenseClassifier.suggest("trả tiền bộ ga trải giường"))
        assertNull(ExpenseClassifier.suggest("Cám ơn nhiều nhé", budgets = categories))
        assertEquals(health, ExpenseClassifier.suggest("Khám bệnh ở bệnh viện", budgets = categories))
        assertEquals(funMoney, ExpenseClassifier.suggest("QR CGV Vincom", budgets = categories))
        assertEquals(own, ExpenseClassifier.suggest("CK du-an SAO MAI dot 2", budgets = categories))
        assertNull(ExpenseClassifier.suggest("Tiền học phí và viện phí", budgets = categories))
        assertNull(ExpenseClassifier.suggest("Trả nợ tiền học phí", budgets = categories))
        assertNull(ExpenseClassifier.suggest("Highlands", budgets = emptyList()))
    }

    @Test fun ambiguousBudgetsDoNotDefaultToTheFirstOne() {
        val accounts = listOf(budget("Học tập An"), budget("Học tập Bình"))
        assertNull(ExpenseClassifier.suggest("Nộp học phí", budgets = accounts))
        assertEquals(accounts[1], ExpenseClassifier.suggest("Hoc tap Binh thang 6", budgets = accounts))
        assertNull(ExpenseClassifier.suggest("TT hoc phi", budgets = accounts.reversed()))
    }

    @Test fun narrowBudgetsAndProductNamesDoNotSwallowUnrelatedPurposes() {
        val gym = budget("Gym")
        val coffee = budget("Cà phê")
        val allowed = categories + listOf(gym, coffee)
        fun match(s: String) = ExpenseClassifier.suggest(s, budgets = allowed)
        assertNull(match("Thuê sân tennis"))
        assertEquals(gym, match("Gói tập gym buổi tối"))
        assertEquals(coffee, match("Tiền cà phê"))
        assertEquals(study, match("Khóa học pha cà phê"))
        assertEquals(SpendingCategory.SHOPPING, match("Máy pha cà phê"))
        assertEquals(SpendingCategory.SHOPPING, match("Mua điện thoại"))
        assertEquals(SpendingCategory.FOOD, match("Chân gà nướng"))
    }

    @Test fun bankBatchUsesTheRightMonthAndKeepsAmountsAndPrivacy() {
        val date = LocalDate.of(2026, 11, 20)
        val time = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val wallet = WalletSnapshot(budgetHistory = mapOf(
            YearMonth.from(date).toString() to mapOf(study to 500_000L, health to 0L, own to 100_000L),
            YearMonth.from(date).plusMonths(1).toString() to mapOf(health to 100_000L)
        ))
        val event = NotificationEnvelope("test.bank", "entry", time, time, isGroupSummary = true, lines = listOf(
            "TK***99 -35.000 VND. ND: Học phí lớp vẽ; Ma GD: FX110001",
            "TK***99 -65.000 VND. ND: Khám bệnh; Ma GD: FX110002",
            "TK***99 -15.000 VND. ND: DU AN SAO MAI; Ma GD: FX110003",
            "TK***99 +45.000 VND. ND: Học phí lớp vẽ; Ma GD: FX110004"
        ))
        val rows = NotificationIntake.prepare(event, "Bank", budgets = wallet.categoriesAt(time)).map(wallet::personalize)
        assertEquals(listOf(study, null, own, null), rows.map { it.category })
        assertEquals(listOf(35000L, 65000L, 15000L, 45000L), rows.map { it.amount })
        assertEquals(NotificationIntake.prepare(event, "Bank").map { it.dedupeKey }, rows.map { it.dedupeKey })
        assertFalse(rows.first().toString().contains("lớp vẽ"))
    }

    @Test fun unconfirmedCategoriesAreNotExamplesEvenAfterEditingTheAmount() {
        val day = LocalDate.of(2026, 11, 20)
        val draft = TransactionDraft("manual", "Gia sư", 10000, day, study, false,
            categoryChoice = CategoryChoice.SUGGESTION)
        val row = Transaction(1, draft.title, draft.amount, day, study, needsReview = draft.requiresReview(study, null))
        val edit = draft.copy(amount = 25000, categoryChoice = CategoryChoice.RETAINED)
        assertTrue(row.requiresReview)
        assertTrue(edit.requiresReview(study, row))
        assertEquals(0, PersonalCategories(listOf(row)).exampleCount)
        val confirmed = row.copy(needsReview = edit.copy(categoryChoice = CategoryChoice.USER).requiresReview(study, row))
        assertEquals(study, PersonalCategories(listOf(confirmed)).suggest("Gia su", categories)?.category)
        assertFalse(edit.requiresReview(study, confirmed))
        assertTrue(edit.copy(title = "Khám răng").requiresReview(study, confirmed))
    }
}
