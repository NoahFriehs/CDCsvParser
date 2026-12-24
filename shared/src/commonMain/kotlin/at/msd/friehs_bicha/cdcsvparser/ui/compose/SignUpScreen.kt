package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.app_name
import at.msd.friehs_bicha.cdcsvparser.shared.resources.email
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_brand
import at.msd.friehs_bicha.cdcsvparser.shared.resources.password
import at.msd.friehs_bicha.cdcsvparser.shared.resources.signup
import at.msd.friehs_bicha.cdcsvparser.shared.resources.signup_heading
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * Sign-up screen. The Firebase create-user call stays in the auth destination
 * (`AuthDestinations.kt`).
 */
@Composable
fun SignUpScreen(
    onSignup: (email: String, password: String) -> Unit,
    errorMessage: String?,
    busy: Boolean = false,
) {
    var email by rememberSaveable { mutableStateOf("") }
    // Not the saveable one: it would write the password into the activity's saved state.
    val password = remember { TextFieldState() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The login screen's brand glyph, with the screen's purpose as the
        // heading (explicit colour role: no Scaffold/Surface here).
        Image(
            painter = painterResource(Res.drawable.ic_brand),
            contentDescription = stringResource(Res.string.app_name),
            modifier = Modifier
                .padding(top = 48.dp)
                .size(96.dp),
        )
        Text(
            text = stringResource(Res.string.signup_heading),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(32.dp))
        TextField(
            value = email,
            onValueChange = { email = it },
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
            onKeyboardAction = { if (!busy) onSignup(email, password.text.toString()) },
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

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { onSignup(email, password.text.toString()) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().a11yTarget(),
        ) {
            Text(stringResource(Res.string.signup))
        }
    }
}
