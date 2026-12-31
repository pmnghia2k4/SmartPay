package com.example.smartpay.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/** The editable value is always a whole VND amount with no separators. */
@Composable
internal fun AmountField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input -> amountDigits(input)?.let(onValueChange) },
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        isError = isError,
        supportingText = supportingText?.let { message -> { Text(message) } },
        visualTransformation = AmountGrouping,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth()
    )
}

// Accept pasted thousands groups from this field or the Vietnamese totals in the app.
// Reject malformed groups and decimals instead of silently changing their value.
private val groupedAmount = Regex("""[0-9]{1,3}([.,])[0-9]{3}(?:\1[0-9]{3}){0,2}""")

internal fun amountDigits(input: String): String? {
    if (input.isEmpty()) return ""
    val value = input.trim().removeSuffix("đ").removeSuffix("₫").trimEnd()
    if (value.length in 1..12 && value.all { it in '0'..'9' }) return value
    if (!groupedAmount.matches(value)) return null
    return value.filter { it in '0'..'9' }
}

internal object AmountGrouping : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (text.length <= 3) return TransformedText(text, OffsetMapping.Identity)
        val positions = IntArray(text.length + 1)
        val grouped = buildString {
            text.forEachIndexed { index, digit ->
                if (index > 0 && (text.length - index) % 3 == 0) append(',')
                append(digit)
                positions[index + 1] = length
            }
        }
        return TransformedText(AnnotatedString(grouped), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = positions[offset]

            // Touching either side of a comma places the caret between the same two digits.
            override fun transformedToOriginal(offset: Int): Int {
                var digits = 0
                for (index in 0 until offset) if (grouped[index] != ',') digits++
                return digits
            }
        })
    }
}
