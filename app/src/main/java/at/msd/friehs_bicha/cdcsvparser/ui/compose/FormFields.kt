package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType

/** A full-width dialog text field; [numeric] opens the decimal keyboard. */
@Composable
internal fun LabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    numeric: Boolean = false,
    singleLine: Boolean = true,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text),
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * A typed decimal: the decimal keyboard of a German locale writes a comma,
 * so "0,5" and "0.5" are the same number. null = no number.
 */
internal fun decimalOf(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()
