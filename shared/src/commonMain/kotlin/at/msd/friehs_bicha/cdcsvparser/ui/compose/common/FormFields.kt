package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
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

/** A typed decimal ([TypedNumber]: "0,5" = "0.5", German "1.500" = 1500). null = no number. */
internal fun decimalOf(text: String): Double? = TypedNumber.parse(text)
