package com.example.smartpay

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.*
import com.example.smartpay.notifications.*
import com.example.smartpay.ui.SmartPayApp
import com.example.smartpay.ui.theme.SmartPayTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

/** Seven synthetic evenings. No account, phone notifications, network or shared wallet. */
class SevenDayUxTest {
    @get:Rule val ui = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val capture get() = InstrumentationRegistry.getArguments().getString("weekEvidence") == "yes"
    private val food = SpendingCategory.FOOD
    private val travel = SpendingCategory.TRANSPORT
    private val shop = SpendingCategory.SHOPPING
    private val home = SpendingCategory.HOUSING
    private val month = YearMonth.of(2026, 12)
    private val plan = mapOf(food to 800_000L, travel to 250_000L, shop to 350_000L, home to 600_000L)

    // Amounts signed from the bank's point of view. The category is an independent answer key.
    private data class Event(val amount: Long, val category: SpendingCategory? = null, val note: String = "",
                             val heading: String = "", val cash: Boolean = false)
    private val days = listOf(
        listOf(Event(-25000, food, "banh mi"), Event(-45000, food, "com trua"), Event(-55000, travel, "xang"),
            Event(-10000, travel, "Gửi xe", cash = true)),
        listOf(Event(-60000, food, "bun bo"), Event(-35000, food), Event(-35000, travel)),
        listOf(Event(-25000, food, "banh mi"), Event(-42000, food, "com trua"), Event(-220000, shop, "mua sam"),
            Event(-65000, food), Event(-15000, food, "Nước", cash = true)),
        listOf(Event(-501100), Event(500000), Event(-45000, food, "com trua"), Event(-415000, home, "tien dien"),
            Event(-24000, food)),
        listOf(Event(80000, shop, heading = "Hoàn tiền"), Event(-29000, food), Event(-46000, food, "com trua"),
            Event(-50000, travel, "xang"), Event(-15000, food, "Trà", cash = true)),
        listOf(Event(-26000, food, "banh mi"), Event(-48000, food, "com trua"), Event(-95000, food),
            Event(-87000, travel), Event(-125000, shop, "mua sam"), Event(-11000, heading = "Phí ngân hàng")),
        listOf(Event(200000), Event(-28000, food, "banh mi"), Event(-40000, food, "com trua"), Event(-78000, food),
            Event(-33000, travel, "Xe buýt", cash = true))
    )
    private val expectedExpenses = listOf(135000L, 265000L, 632000L, 1117100L, 1177100L, 1569100L, 1748100L)
    private val expectedWallet = listOf(3065000L, 2935000L, 2568000L, 2082900L, 2022900L, 1630900L, 1651900L)

    private fun photo(name: String) {
        if (!capture) return
        val image = ui.onRoot().captureToImage().asAndroidBitmap()
        File(context.cacheDir, "week-$name.png").outputStream().use {
            check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun receive(db: WalletDatabase, day: LocalDate, events: List<Event>) {
        val inbox = NotificationInbox(db)
        val bank = "example.bank"
        val entries = events.filterNot { it.cash }.flatMapIndexed { index, event ->
            val time = day.atTime(7 + index * 2, 15).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val key = "FT202612${day.dayOfMonth}0$index"
            val sign = if (event.amount > 0) "+" else ""
            val memo = if (event.note.isEmpty()) "" else ". ND: ${event.note}"
            val body = "${event.heading} TK ***123 $sign${event.amount} VND. Ma GD: $key$memo"
            val alert = NotificationEnvelope(bank, key, time, time, text = body)
            val input = mutableListOf(alert)
            if (day.dayOfMonth == 11 && index == 0) {
                input += alert.copy(key = "second-receipt", postTime = time + 1000)
                input += alert.copy(key = "offer", text = "Ưu đãi hoàn tiền lên đến 500.000 VND")
                input += alert.copy(key = "failed", text = "TK ***123 -120000 VND. Giao dịch không thành công")
            }
            input.flatMap { NotificationIntake.prepare(it, "Ngân hàng A") }
        }
        val history = db.snapshot(month.toString())
        inbox.stage(entries.map { history.personalize(it) })
        inbox.processBatch(setOf(bank))
        inbox.stage(entries.reversed())
        assertEquals(0, inbox.processBatch(setOf(bank)))
        for (cash in events.filter { it.cash }) {
            val amount = if (day.dayOfMonth == 14) 150000L else -cash.amount
            val draft = TransactionDraft("cash-${day.dayOfMonth}", cash.note, amount, day, cash.category, false)
            db.saveDraft(draft)
            if (amount != -cash.amount) {
                val wrong = db.snapshot(month.toString()).transactions.single { it.title == cash.note }
                db.applyChange(TransactionChange.Edit(wrong, draft.copy(amount = -cash.amount)))
            }
        }
        if (day.dayOfMonth == 13) {
            val rows = db.snapshot(month.toString()).transactions
            db.applyChange(TransactionChange.PairTransfer(rows.single { it.amount == 501100L },
                rows.single { it.amount == 500000L }, 1100))
        }
    }

    @Test fun sevenEveningsWithFrequentAccountPayments() {
        check(context.packageName.endsWith(".qa"))
        val file = "ux-${UUID.randomUUID()}.db"
        val records = File(context.cacheDir, "week-results.csv")
        if (capture) records.writeText("day,rows,bankSaved,duplicates,reviewed,suggested,matched,clicks,expense,income,balance,shopping,unallocated,forecast,personal\n")
        fun open() = WalletDatabase(context, file)
        var db = open()
        fun current() = db.snapshot(month.toString())
        try {
            db.setBalance(current().balance, 3_200_000L, true)
            db.setBudgetPlan(month.toString(), plan)
            var wallet by mutableStateOf(current())
            var today by mutableStateOf(month.atDay(9))
            ui.setContent {
                key(today) {
                    SmartPayTheme {
                        SmartPayApp(wallet.transactions, {}, { id, category ->
                            check(db.confirmCategory(id, category))
                            wallet = current()
                        }, today = today, budgets = wallet.budgets, walletSnapshot = wallet)
                    }
                }
            }
            days.forEachIndexed { index, events ->
                val day = month.atDay(index + 10)
                ui.runOnIdle {
                    receive(db, day, events)
                    db.close()
                    db = open()
                    wallet = current()
                    today = day
                }
                val before = current()
                val rows = before.transactions.filter { it.date == day }.sortedBy { it.id }
                assertEquals("Bank and cash amounts on $day", events.map { it.amount },
                    rows.map { if (it.isIncome) it.amount else -it.amount })
                assertTrue(before.provisionalTransactions.isEmpty())
                assertEquals("Balance on $day", expectedWallet[index], before.balance.amount)
                assertEquals("Net expense on $day", expectedExpenses[index], before.transactions.expenseTotal())
                val pending = rows.zip(events).filter { it.first.requiresReview }.reversed()
                val suggested = pending.count { it.first.category in plan }
                val correct = pending.count { it.first.category != null && it.first.category == it.second.category }
                var taps = 0
                fun SemanticsNodeInteraction.tap() { performClick(); taps++ }
                ui.onNodeWithText("Kiểm tra danh mục").performScrollTo().tap()
                if (index == 1 && capture) {
                    ui.onNode(hasTestTag("transaction_list")).performScrollToNode(hasTestTag("review_transaction_${rows[1].id}"))
                    photo("same")
                }
                for ((row, expected) in pending) {
                    val tag = hasTestTag("review_transaction_${row.id}")
                    ui.onNode(hasTestTag("transaction_list")).performScrollToNode(tag)
                    fun inRow(label: String) = ui.onNode(hasText(label) and hasAnyAncestor(tag))
                    val desired = requireNotNull(expected.category)
                    if (row.category != desired) {
                        inRow(row.category?.takeIf { it in plan }?.label ?: "Chọn danh mục").performScrollTo().tap()
                        ui.onNode(hasText(desired.label) and hasAnyAncestor(isPopup())).tap()
                    }
                    inRow("Xác nhận danh mục").performScrollTo().tap()
                }
                ui.onNodeWithText("Không còn khoản cần kiểm tra trong phạm vi này.").performScrollTo().assertIsDisplayed()
                val after = current()
                val summary = summarizeMonth(after.transactions, month, plan)
                val health = NotificationInbox(db).health()
                val forecast = forecastSpending(day, after.transactions, plan)
                assertEquals(0, summary.review)
                assertEquals(expectedExpenses[index], summary.expense)
                assertEquals(before.balance.amount, after.balance.amount)
                assertEquals(if (index == 6) 200000L else 0L, summary.income)
                if (capture) records.appendText(listOf(day, summary.count, health.saved, health.duplicate, pending.size,
                    suggested, correct, taps, summary.expense, summary.income, after.balance.amount,
                    after.transactions.spentIn(shop), summary.uncategorized, forecast.projected,
                    pending.count { it.first.personalMatches > 0 }).joinToString(",") + "\n")
                if (index == 6) {
                    assertEquals(29, health.saved)
                    assertEquals(1, health.duplicate)
                    assertEquals(33, summary.count)
                    assertEquals(786000L, after.transactions.spentIn(food))
                    assertEquals(270000L, after.transactions.spentIn(travel))
                    assertEquals(415000L, after.transactions.spentIn(home))
                    ui.onNodeWithText("Xem tổng kết tháng").performScrollTo().performClick()
                    ui.onNodeWithText("Tổng kết tháng").assertIsDisplayed()
                    photo("summary")
                    ui.onNodeWithText("Quay lại").performClick()
                    ui.onNodeWithText("Ngân sách", useUnmergedTree = true).performClick()
                    photo("budget")
                    if (capture) {
                        val list = ui.onNode(hasScrollToIndexAction())
                        list.performScrollToNode(hasText("Mua sắm"))
                        ui.onNodeWithText("Còn 85.000 đ").performScrollTo()
                        photo("shopping")
                        list.performScrollToIndex(0)
                    }
                    ui.onNodeWithText("Gợi ý chi tiêu").performClick()
                    photo("forecast")
                    assertEquals(265000L, current().transactions.spentIn(shop))
                    assertEquals(12100L, summary.fees)
                    assertEquals(80000L, summary.refunds)
                    assertEquals(0L, summary.uncategorized)
                    assertEquals(after.balance.amount, current().balance.amount)
                    assertEquals(summary.expense, current().transactions.expenseTotal())
                }
            }
        } finally {
            db.close()
            context.deleteDatabase(file)
        }
    }
}
