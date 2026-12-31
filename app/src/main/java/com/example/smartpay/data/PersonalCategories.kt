package com.example.smartpay.data

import com.example.smartpay.notifications.ImportEntry
import com.example.smartpay.notifications.notificationHash
import java.text.Normalizer
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

internal data class PersonalMatch(val category: SpendingCategory, val examples: Int)

/** Fit from this wallet's current confirmed rows. No shared weights or counters to unlearn. */
internal class PersonalCategories(history: List<Transaction>) {
    private class Example(val category: SpendingCategory, val words: Set<String>)
    private val exact = mutableMapOf<String, MutableList<Example>>()
    private val descriptions = mutableListOf<Example>()
    val exampleCount: Int

    init {
        var count = 0
        for (row in history.newestFirst()) {
            val category = row.category ?: continue
            if (row.type != MovementType.NORMAL || row.isIncome || row.needsReview || row.amount <= 0 || category == SpendingCategory.OTHER) continue
            val words = if (row.learningKey == null && row.source == "Nhập tay") words(row.title) else emptySet()
            val key = row.learningKey ?: key(words) ?: continue
            val sample = Example(category, words)
            val recent = exact.getOrPut(key) { mutableListOf() }
            if (recent.size >= 8) continue
            recent.add(sample)
            if (words.size >= 2) descriptions.add(sample)
            count++
        }
        exampleCount = count
    }

    fun suggest(title: String, allowed: Collection<SpendingCategory>): PersonalMatch? {
        val tokens = words(title)
        val key = key(tokens) ?: return null
        if (key in exact) return matchKey(key, allowed)
        if (tokens.size < 2) return null
        // Distance-weighted nearest neighbours over the user's own manual descriptions.
        // Require two agreeing examples for a non-exact match and never infer from one common word.
        val neighbours = descriptions.mapNotNull { sample ->
            val shared = tokens.count { it in sample.words }
            val similarity = shared.toDouble() / (tokens.size + sample.words.size - shared)
            if (shared >= 2 && similarity >= 0.6) sample.category to similarity * similarity else null
        }.sortedByDescending { it.second }.take(5)
        return vote(neighbours, allowed, minimum = 2)
    }

    fun matchKey(key: String, allowed: Collection<SpendingCategory>): PersonalMatch? {
        val matches = exact[key] ?: return null
        // In a conflict, require a strong majority that agrees with the latest confirmed choice.
        val votes = matches.mapIndexed { index, sample -> sample.category to 1.0 / (index + 1) }
        return vote(votes, allowed, minimum = 1)?.takeIf { it.category == matches.first().category }
    }

    private fun vote(rows: List<Pair<SpendingCategory, Double>>, allowed: Collection<SpendingCategory>,
        minimum: Int): PersonalMatch? {
        if (rows.size < minimum) return null
        val scores = rows.groupBy { it.first }.mapValues { (_, votes) -> votes.sumOf { it.second } }
        val winner = scores.maxBy { it.value }
        val support = rows.count { it.first == winner.key }
        if (support < minimum || winner.value < 0.70 * scores.values.sum() || winner.key !in allowed) return null
        return PersonalMatch(winner.key, support)
    }

    companion object {
        private val marks = Regex("\\p{M}+")
        private val word = Regex("[a-z0-9]+")
        private val boilerplate = Regex("""\b(?:khoan chi bo sung|chuyen ?khoan|chuyen ?tien|thanh ?toan|thanh ?cong|giao dich|noi dung|ghi no|so du)\b""")
        private val generic = setOf("gd", "vietqr", "qr", "ck", "pos", "tk", "vnd", "tien", "chi", "ma",
            "ref", "rrn", "tai", "cho", "the", "atm", "bank", "payment", "visa", "transfer")

        private fun words(text: String): Set<String> {
            val normalized = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
                .replace(marks, "").replace('đ', 'd').replace(boilerplate, " ")
            return word.findAll(normalized).map { it.value }
                .filter { it.length >= 2 && it.none(Char::isDigit) && it !in generic }.take(16).toSet()
        }

        private fun key(tokens: Set<String>): String? {
            if (tokens.isEmpty() || (tokens.size == 1 && tokens.first().length < 4)) return null
            return notificationHash("spending-v1|" + tokens.sorted().joinToString(" "))
        }
        fun keyFor(text: String) = key(words(text))
    }
}

internal fun WalletSnapshot.categoriesAt(postTime: Long): List<SpendingCategory> {
    val month = YearMonth.from(Instant.ofEpochMilli(postTime).atZone(ZoneId.systemDefault()))
    return budgetHistory[month.toString()].orEmpty().activeBudgetCategories()
}

/** Neither the built-in classifier nor a past choice can create a budget. */
internal fun WalletSnapshot.personalize(entry: ImportEntry): ImportEntry {
    if (entry.isIncome || entry.amount == null || entry.type != MovementType.NORMAL) return entry
    val allowed = categoriesAt(entry.postTime)
    val match = entry.learningKey?.takeIf { allowed.isNotEmpty() }?.let { personal.matchKey(it, allowed) }
    val category = match?.category ?: entry.category?.takeIf { it in allowed }
    return entry.copy(category = category, personalMatches = match?.examples ?: 0)
}
