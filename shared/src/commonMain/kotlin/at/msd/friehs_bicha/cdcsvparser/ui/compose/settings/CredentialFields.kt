package at.msd.friehs_bicha.cdcsvparser.ui.compose.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.app_name
import at.msd.friehs_bicha.cdcsvparser.shared.resources.email
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_brand
import at.msd.friehs_bicha.cdcsvparser.shared.resources.password
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The head of the sign-in and sign-up screens: the brand glyph over [title]. */
@Composable
internal fun BrandHeading(title: String, topPadding: Dp) {
    // A standalone vector mirror of the launcher icon: Compose can't load adaptive icons.
    Image(
        painter = painterResource(Res.drawable.ic_brand),
        contentDescription = stringResource(Res.string.app_name),
        modifier = Modifier
            .padding(top = topPadding)
            .size(96.dp),
    )
    // Explicit colour role: no Scaffold/Surface here.
    Text(
        text = title,
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/** The e-mail and password fields with the last attempt's [errorMessage]; [onDone] = the keyboard's done key. */
@Composable
internal fun CredentialFields(
    email: String,
    onEmailChange: (String) -> Unit,
    password: TextFieldState,
    onDone: () -> Unit,
    errorMessage: String?,
) {
    TextField(
        value = email,
        onValueChange = onEmailChange,
        label = { Text(stringResource(Res.string.email)) },
        singleLine = true,
        // Named as an address: its keyboard, no capital or suggestion, and the password manager finds it.
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(12.dp))
    SecureTextField(
        state = password,
        label = { Text(stringResource(Res.string.password)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        onKeyboardAction = { onDone() },
        modifier = Modifier.fillMaxWidth(),
    )
    if (errorMessage != null) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = errorMessage,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}
