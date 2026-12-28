package at.msd.friehs_bicha.cdcsvparser.ui.compose.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.email
import at.msd.friehs_bicha.cdcsvparser.shared.resources.password
import at.msd.friehs_bicha.cdcsvparser.shared.resources.signup
import at.msd.friehs_bicha.cdcsvparser.shared.resources.signup_heading
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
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
            .pcVerticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BrandHeading(stringResource(Res.string.signup_heading), topPadding = 48.dp)
        Spacer(Modifier.height(32.dp))
        CredentialFields(
            email = email,
            onEmailChange = { email = it },
            password = password,
            onDone = { if (!busy) onSignup(email, password.text.toString()) },
            errorMessage = errorMessage,
        )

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
