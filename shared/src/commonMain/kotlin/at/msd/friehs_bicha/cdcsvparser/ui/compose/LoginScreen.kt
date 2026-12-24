package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.app_name
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cdcsvparser
import at.msd.friehs_bicha.cdcsvparser.shared.resources.email
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_brand
import at.msd.friehs_bicha.cdcsvparser.shared.resources.login
import at.msd.friehs_bicha.cdcsvparser.shared.resources.password
import at.msd.friehs_bicha.cdcsvparser.shared.resources.password_forgotten
import at.msd.friehs_bicha.cdcsvparser.shared.resources.signup
import at.msd.friehs_bicha.cdcsvparser.shared.resources.use_app_without_login
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * Login screen. The Firebase calls stay in the auth destination (including the "use without login" first-start side effect).
 */
@Composable
fun LoginScreen(
    onLogin: (email: String, password: String) -> Unit,
    onSkipLogin: () -> Unit,
    onSignup: () -> Unit,
    onForgotPassword: (email: String) -> Unit,
    errorMessage: String?,
    /** The sign-in is on its way. */
    busy: Boolean = false,
) {
    var email by rememberSaveable { mutableStateOf("") }
    // Not the saveable one: it would write the password into the activity's saved state.
    val password = remember { TextFieldState() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Brand glyph + wordmark (standalone vector mirror of the
        // adaptive launcher icon; Compose can't load adaptive icons).
        Image(
            painter = painterResource(Res.drawable.ic_brand),
            contentDescription = stringResource(Res.string.app_name),
            modifier = Modifier
                .padding(top = 64.dp)
                .size(96.dp),
        )
        Text(
            text = stringResource(Res.string.cdcsvparser),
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
            onKeyboardAction = { if (!busy) onLogin(email, password.text.toString()) },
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
            onClick = { onLogin(email, password.text.toString()) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(Res.string.login))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // The string carries no markup any more: the link underline is
            // text style, so every locale/theme renders the same look (the
            // night-locale divergence came from the <u> markup living in res).
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) {
                        append(stringResource(Res.string.signup))
                    }
                },
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.clickable(role = Role.Button) { onSignup() }.a11yTarget(),
            )
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) {
                        append(stringResource(Res.string.password_forgotten))
                    }
                },
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.clickable(role = Role.Button) { onForgotPassword(email) }.a11yTarget(),
            )
        }

        Spacer(Modifier.weight(1f))

        FilledTonalButton(
            onClick = onSkipLogin,
            modifier = Modifier
                .fillMaxWidth()
                .a11yTarget()
                .padding(bottom = 24.dp),
        ) {
            Text(stringResource(Res.string.use_app_without_login))
        }
    }
}
