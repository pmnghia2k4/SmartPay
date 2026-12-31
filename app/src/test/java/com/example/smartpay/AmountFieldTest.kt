package com.example.smartpay

import androidx.compose.ui.text.AnnotatedString
import com.example.smartpay.ui.AmountGrouping
import com.example.smartpay.ui.amountDigits
import org.junit.Assert.*
import org.junit.Test

class AmountFieldTest {
    @Test fun groupsFromTheRightWhileTypingAndClearing() {
        val digits = "123456789012"
        val examples = listOf("", "1", "12", "123", "1,234", "12,345", "123,456", "1,234,567",
            "12,345,678", "123,456,789", "1,234,567,890", "12,345,678,901", "123,456,789,012")
        for ((length, expected) in examples.withIndex()) {
            val raw = digits.take(length)
            val transformed = AmountGrouping.filter(AnnotatedString(raw))
            assertEquals(expected, transformed.text.text)
            assertEquals(raw, amountDigits(expected))
            assertEquals(raw, amountDigits(raw))
        }
        assertEquals("0", amountDigits("0"))
        assertEquals("0001", amountDigits("0,001"))
    }

    @Test fun allCaretPositionsRoundTripAndSeparatorsAreNotEditableDigits() {
        for (length in 0..12) {
            val raw = "9".repeat(length)
            val transformed = AmountGrouping.filter(AnnotatedString(raw))
            val text = transformed.text
            val mapping = transformed.offsetMapping
            for (i in 0..length) {
                val cursor = mapping.originalToTransformed(i)
                assertTrue(cursor in 0..text.length)
                assertEquals(i, mapping.transformedToOriginal(cursor))
            }
            for (i in 0..text.length) {
                assertEquals(text.text.take(i).count { it.isDigit() }, mapping.transformedToOriginal(i))
            }
        }
    }

    @Test fun acceptsCopiedWholeDongAndRejectsMalformedOrOversizeAmounts() {
        assertEquals("1200000", amountDigits(" 1.200.000 đ "))
        assertEquals("50000", amountDigits("50,000 ₫"))
        assertEquals("999999999999", amountDigits("999,999,999,999"))
        for (invalid in listOf("1.5", "12,34", "2,000.00", "1.000,000", "1,,000", "5,000,", "0000000000000",
            "1000000000000", "1,000,000,000,000", "-2000", "abc", "đ", " ")) {
            assertNull(invalid, amountDigits(invalid))
        }
    }
}
