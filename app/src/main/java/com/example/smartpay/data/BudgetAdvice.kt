package com.example.smartpay.data

import java.time.LocalDate

internal const val MAX_BUDGET_VND = 999_999_999_999L
internal val CategorySummary.remaining get() = limit - spent

data class BudgetTransfer(val date: LocalDate, val from: CategorySummary, val to: CategorySummary,
    val dailyGoal: Long, val amount: Long)

internal class BudgetAdvice(val today: LocalDate, val summary: MonthSummary) {
    val days = today.lengthOfMonth() - today.dayOfMonth + 1
    val categories = summary.categories.filter { it.limit > 0 }
        .sortedByDescending { it.spent.toDouble() / it.limit }
    val remaining = summary.budgetRemaining
    val dailyTotal = daily(remaining)
    val priority = categories.firstOrNull { budgetStatus(it.spent, it.limit) != BudgetStatus.NORMAL }
    val canRedistribute = dailyTotal > 0 && categories.size > 1 &&
        categories.any { budgetStatus(it.spent, it.limit) == BudgetStatus.NORMAL }

    fun daily(amount: Long) = amount.coerceAtLeast(0) / days

    fun dailyFor(row: CategorySummary) = daily(minOf(row.remaining, remaining))

    // Round only the editable starting suggestion. Preserve the exact allowance and user-entered goal.
    fun initialGoal(row: CategorySummary): Long {
        val planned = minOf(dailyTotal, maxOf(1L, row.limit / today.lengthOfMonth(), dailyFor(row)))
        val step = if (planned >= 20000L) 5000L else 1000L
        val simple = planned / step * step
        return if (simple > dailyFor(row)) simple else planned
    }

    fun suggestedDonor(target: CategorySummary, goal: Long): CategorySummary? {
        val needed = additionalLimit(target, goal)
        if (needed <= 0) return null
        val choices = donorsFor(target.category).filter { it.category != SpendingCategory.HOUSING }
        return choices.firstOrNull { minOf(it.limit, it.remaining) >= needed }
            ?: choices.maxByOrNull { minOf(it.limit, it.remaining) }
    }

    fun additionalLimit(target: CategorySummary, goal: Long): Long {
        if (goal !in 1..MAX_BUDGET_VND || remaining <= 0) return 0
        // First cover any overspend, then fund the days remaining within the overall allowance.
        return minOf(minOf(goal * days, remaining) - target.remaining, MAX_BUDGET_VND - target.limit).coerceAtLeast(0)
    }

    fun donorsFor(target: SpendingCategory) = categories.filter {
        it.category != target && budgetStatus(it.spent, it.limit) == BudgetStatus.NORMAL
    }.sortedWith(compareByDescending<CategorySummary> { it.category == SpendingCategory.SHOPPING }
        .thenByDescending { it.remaining })

    fun proposal(target: SpendingCategory, source: SpendingCategory?, goal: Long): BudgetTransfer? {
        val to = categories.find { it.category == target } ?: return null
        val from = donorsFor(target).find { it.category == source } ?: return null
        val amount = minOf(additionalLimit(to, goal), from.remaining, from.limit)
        return if (amount > 0) BudgetTransfer(today, from, to, goal, amount) else null
    }
}

internal class StaleBudgetAdvice : IllegalStateException()
