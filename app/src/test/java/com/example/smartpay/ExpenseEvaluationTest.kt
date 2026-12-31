package com.example.smartpay

import com.example.smartpay.data.ExpenseClassifier
import com.example.smartpay.data.SpendingCategory
import com.example.smartpay.notifications.BankNotificationParser
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest

class ExpenseEvaluationTest {
    private fun resource(path: String) =
        requireNotNull(javaClass.getResourceAsStream(path)) { path }.use { it.readBytes() }

    private fun sha256(data: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    @Test fun evaluateHeldOutDescriptions() {
        val fixture = resource("/smartpay/expense-evaluation.json")
        val custom = resource("/smartpay/custom-budget-evaluation.json")
        val summary = JSONObject().put("datasetSha256", sha256(fixture))
            .put("customSha256", sha256(custom))
            .put("modelSha256", sha256(resource("/smartpay/expense-model.json")))
            .put("results", evaluate(fixture, false))
            .put("customResults", evaluate(custom, true))
        // Gradle retains stdout in the test XML. The report generator reads these actual Kotlin predictions.
        println("SMARTPAY_EVALUATION=" + summary)
    }

    private fun evaluate(fixture: ByteArray, custom: Boolean): JSONArray {
        val groups = JSONObject(fixture.toString(Charsets.UTF_8))
        val labels = if (custom) groups.keys().asSequence().sorted().toList()
            else listOf("FOOD", "TRANSPORT", "SHOPPING", "HOUSING", "UNKNOWN")
        assertEquals(labels.toSet(), groups.keys().asSequence().toSet())
        val budgets = if (custom) SpendingCategory.budgetCategories(
            labels.filterNot { it == "UNKNOWN" }.map { requireNotNull(SpendingCategory.custom(it)) }
        ) else null
        fun labelOf(category: SpendingCategory?) =
            (if (custom) category?.label else category?.name) ?: "UNKNOWN"
        val results = JSONArray()
        for (label in labels) {
            val descriptions = groups.getJSONArray(label)
            require(descriptions.length() > 0)
            for (index in 0 until descriptions.length()) {
                val description = descriptions.getString(index)
                val keyword = labelOf(ExpenseClassifier.suggest(description, useModel = false, budgets = budgets))
                val hybrid = labelOf(ExpenseClassifier.suggest(description, budgets = budgets))
                // Same label, with realistic bank fields. This is a stress test, not extra independent data.
                val notice = "TK **8812 -58.000 VND. ND: VIETQR CK $description 231125; " +
                    "Ma GD: FT87652431; SD: 745.000 VND"
                val bank = labelOf(BankNotificationParser.parse(notice, budgets = budgets)?.category)
                results.put(JSONObject().put("description", description).put("expected", label)
                    .put("keyword", keyword).put("hybrid", hybrid).put("bank", bank))
            }
        }
        return results
    }
}
