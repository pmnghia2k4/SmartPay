package com.example.smartpay.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale
import kotlin.math.exp
import kotlin.math.sqrt

internal enum class SuggestionBasis { HISTORY, BUDGET_NAME, PURPOSE, KEYWORD, MODEL }

internal data class ExpenseSuggestion(
    val category: SpendingCategory,
    val basis: SuggestionBasis,
    val examples: Int = 0,
    val evidence: String? = null
)

/** Runs the TF-IDF and logistic regression exported by ml/train_expense_model.py. */
internal object ExpenseClassifier {
    private val marks = Regex("\\p{M}+")
    private val separators = Regex("[^a-z0-9]+")
    private val tokens = Regex("[a-z0-9]+")
    private fun phrases(vararg alternatives: String) =
        Regex(alternatives.joinToString("|", prefix = """\b(?:""", postfix = """)\b"""))

    // Check the purpose before individual words such as "điện" in "tiền điện thoại".
    private val outOfScope = phrases(
        "nap (?:tien )?vi|(?:grab|shopee) ?pay|tien dien tu",
        "grab ?express|tra no|tra gop|hoan tien|rut tien|chuyen noi bo|tiet kiem",
        "bao hiem|tra lai tien|tra tien vay|tra tien muon|hoan tra|da nhan du",
        "phi (?:chuyen khoan|thuong nien|duy tri|ngan hang)"
    )
    private val courtesy = phrases("cam on|thanks?|thank you|hen gap lai|da nhan|gui lai|chao ban")
    private val purchase = phrases("may (?:pha|xay) (?:ca ?phe|coffee|cafe)", "chan ga goi|ga (?:trai )?giuong|vo goi|ga boc dem",
        "may (?:lam banh|ep nuoc)|noi (?:com|lau) dien|(?:mua|op lung|sac) dien thoai")
    private val knownPatterns = listOf(
        phrases(
            "highlands(?: ?coffee)?|starbucks|thecoffeehouse|coffee|cafe|ca ?phe|nha hang|quan an",
            "(?:grab|shopee|be) ?food|kfc|lotteria|jollibee|phuc ?long|mixue|gong ?cha|pizza hut",
            "nuoc (?:ep|ngot|uong|mia|chanh|khoang|loc)"
        ) to SpendingCategory.FOOD,
        phrases(
            """grab(?! (?:food|mart)\b)|grab(?:bike|car)|be ?(?:ride|bike|car)|xanh ?sm""",
            "taxi|do xang|petrolimex|pv ?oil|vetc|epass|vexere|vietjet|vietnam airlines"
        ) to SpendingCategory.TRANSPORT,
        phrases(
            """shopee(?! food\b)|lazada|tiki|tiktok ?shop|grab ?mart|sieu thi|nuoc hoa""",
            "(?:win|vin|family|lotte) ?mart|co ?op ?mart|bach ?hoa ?xanh|circle ?k|gs25|aeon",
            "fahasa|dien ?may ?xanh|the ?gioi ?di ?dong|fpt ?shop"
        ) to SpendingCategory.SHOPPING,
        phrases(
            "phi (?:quan l[yi]|dich vu|bao tri|van hanh) (?:can ho|chung cu|toa nha)",
            """tien nha(?! (?:hang|sach)\b)|thue nha|tien dien(?! may\b)""",
            """tien nuoc(?! (?:hoa|ep|ngot|uong|mia|chanh|khoang|loc)\b)""",
            "evn(?: ?(?:hanoi|hcmc?|npc|spc|cpc))?|sawaco|viwaco|hawacom"
        ) to SpendingCategory.HOUSING
    )
    private val model by lazy {
        ExpenseClassifier::class.java.getResourceAsStream("/smartpay/expense-model.json")?.bufferedReader()?.use {
            Model(JSONObject(it.readText()))
        }
    }

    internal fun normalize(description: String): String =
        Normalizer.normalize(description.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(marks, "").replace('đ', 'd').replace(separators, " ").trim()

    fun suggest(description: String, useModel: Boolean = true,
        budgets: Collection<SpendingCategory>? = null): SpendingCategory? =
        explain(description, useModel, budgets)?.category

    fun explain(description: String, useModel: Boolean = true,
        budgets: Collection<SpendingCategory>? = null): ExpenseSuggestion? {
        if (budgets != null && budgets.isEmpty()) return null
        val normalized = normalize(description)
        if (normalized.isEmpty() || outOfScope.containsMatchIn(normalized)) return null
        val choices = budgets?.let(::BudgetChoices)
        val purposes = BudgetIntent.entries.filter { it.matches(normalized) }
        // Veterinary services are for pets even when the merchant says "phòng khám thú y".
        val intents = if (BudgetIntent.PET in purposes) purposes - BudgetIntent.HEALTH else purposes
        if (intents.size > 1) return null
        val intent = intents.singleOrNull()
        val context = normalized.replace(purchase, " ")
        val named = choices?.namedIn(context, intent).orEmpty()
        if (named.isNotEmpty()) return named.singleOrNull()?.let {
            ExpenseSuggestion(it, SuggestionBasis.BUDGET_NAME)
        }
        if (intent != null) return choices?.resolve(intent, normalized)?.let {
            ExpenseSuggestion(it, SuggestionBasis.PURPOSE)
        }

        // Classify the purchase itself rather than a product name inside it.
        var keyword = if (context != normalized) SpendingCategory.SHOPPING else null
        var evidence = purchase.find(normalized)?.value
        for ((pattern, category) in knownPatterns) {
            val hit = pattern.find(context) ?: continue
            if (evidence == null) evidence = hit.value
            // Two unrelated merchants in one description need a human decision.
            if (keyword != null && keyword != category) return null
            keyword = category
        }
        if (keyword != null) return keyword.takeIf { budgets == null || it in budgets }?.let {
            ExpenseSuggestion(it, SuggestionBasis.KEYWORD, evidence = originalPhrase(description, evidence))
        }
        if (!useModel || courtesy.containsMatchIn(normalized)) return null
        val prediction = model?.predict(normalized) ?: return null
        val learnedIntent = BudgetIntent.entries.find { it.name == prediction.label }
        val category = if (learnedIntent != null) choices?.resolve(learnedIntent, normalized)
        else SpendingCategory.entries.firstOrNull {
            it.name == prediction.label && it != SpendingCategory.OTHER && (budgets == null || it in budgets)
        }
        return category?.let { ExpenseSuggestion(it, SuggestionBasis.MODEL,
            evidence = originalPhrase(description, prediction.word)) }
    }

    // Explanations use only the current text. They never enter the database or the training set.
    private val wordParts = Regex("""[\p{L}\p{M}\p{N}]+""")
    private fun originalPhrase(description: String, phrase: String?): String? {
        if (phrase == null) return null
        val words = wordParts.findAll(description).map { it.value }.toList()
        val size = phrase.count { it == ' ' } + 1
        return words.windowed(size).firstOrNull { normalize(it.joinToString(" ")) == phrase }
            ?.joinToString(" ")
    }

    private data class Prediction(val label: String, val word: String?)

    private class Model(json: JSONObject) {
        private val classes = json.getJSONArray("classes").strings()
        private val stopWords = json.getJSONArray("stopWords").strings().toSet()
        private val weakWords = json.getJSONArray("weakWords").strings().toSet()
        private val vocabulary = json.getJSONArray("grams").strings().withIndex().associate { it.value to it.index }
        private val idf = json.getJSONArray("idf").doubles()
        private val weights = json.getJSONArray("weights").let { rows ->
            Array(rows.length()) { rows.getJSONArray(it).doubles() }
        }
        private val bias = json.getJSONArray("bias").doubles()
        private val minFeatures = json.getInt("minFeatures")
        private val minCoverage = json.getDouble("minCoverage")
        private val minConfidence = json.getDouble("minConfidence")

        fun predict(text: String): Prediction? {
            val counts = mutableMapOf<Int, Int>()
            val words = mutableMapOf<Int, String>()
            var total = 0
            var matched = 0
            var hasEvidence = false
            fun add(feature: String) {
                total++
                val index = vocabulary[feature] ?: return
                if (feature.startsWith('@') && feature.substring(1) !in weakWords) {
                    hasEvidence = true
                    words[index] = feature.substring(1)
                }
                counts[index] = counts.getOrDefault(index, 0) + 1
                matched++
            }
            var previous: String? = null
            for (match in tokens.findAll(text)) {
                val token = match.value
                if (token.length < 2 || token.any(Char::isDigit) || token in stopWords) continue
                add("@$token")
                previous?.let { add(it + "_" + token) }
                previous = token
                val padded = " $token "
                for (size in 3..5) {
                    for (start in 0..padded.length - size) {
                        add(padded.substring(start, start + size))
                    }
                }
            }
            // Unseen descriptions can share a few accidental fragments with a known merchant.
            if (!hasEvidence || counts.size < minFeatures || matched < total * minCoverage) return null
            val tfidf = counts.mapValues { (index, count) -> count * idf[index] }
            val norm = sqrt(tfidf.values.sumOf { it * it })
            val scores = DoubleArray(classes.size) { label ->
                bias[label] + tfidf.entries.sumOf { (i, value) -> weights[label][i] * value } / norm
            }
            val best = scores.indices.maxBy { scores[it] }
            val confidence = 1.0 / scores.sumOf { exp(it - scores[best]) }
            if (classes[best] == "UNKNOWN" || confidence < minConfidence) return null
            // Whole words only. Select a positive term in the logit difference vs. the runner-up.
            val runner = scores.indices.filter { it != best }.maxBy { scores[it] }
            fun contribution(i: Int) = (weights[best][i] - weights[runner][i]) * tfidf.getValue(i)
            val key = words.keys.maxByOrNull { contribution(it) }?.takeIf { contribution(it) > 0 }
            return Prediction(classes[best], key?.let { words[it] })
        }
    }

    private fun JSONArray.strings() = List(length()) { getString(it) }
    private fun JSONArray.doubles() = DoubleArray(length()) { getDouble(it) }
}
