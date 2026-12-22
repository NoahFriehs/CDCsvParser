package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_empty_fields
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_login_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_noEmail
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_signup_email_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_signup_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_signup_pw_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_signup_pw_to_short
import at.msd.friehs_bicha.cdcsvparser.shared.resources.password_reset_email_sent
import at.msd.friehs_bicha.cdcsvparser.ui.compose.LoginScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.SignUpScreen
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Login (first start, or from settings). Sign-in, sign-up and "use without
 * login" all consume the first-start screen; [onDone] returns to Main and
 * drops the auth screens from the back stack.
 */
@Composable
fun LoginDestination(
    snackbarHostState: SnackbarHostState,
    onSignUp: () -> Unit,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }
    val emptyFields = stringResource(Res.string.error_empty_fields)
    val loginFailed = stringResource(Res.string.error_login_failed)
    val noEmail = stringResource(Res.string.error_noEmail)
    val resetSent = stringResource(Res.string.password_reset_email_sent)
    LoginScreen(
        onLogin = { typed, password ->
            // A keyboard suggestion ends the address with a space Firebase rejects.
            val email = typed.trim()
            if (email.isEmpty() || password.isEmpty()) {
                errorMessage = emptyFields
            } else {
                FirebaseAuth.getInstance().signInWithEmailAndPassword(email, password)
                    .addOnCompleteListener { task ->
                        if (task.isSuccessful) {
                            StartupPrefs.isFirstStart = false
                            onDone()
                        } else {
                            errorMessage = loginFailed
                        }
                    }
            }
        },
        onSkipLogin = {
            StartupPrefs.isFirstStart = false
            onDone()
        },
        onSignup = onSignUp,
        onForgotPassword = { typed ->
            val email = typed.trim()
            if (email.isEmpty()) {
                errorMessage = noEmail
            } else {
                FirebaseAuth.getInstance().sendPasswordResetEmail(email)
                    .addOnCompleteListener { task ->
                        val message = if (task.isSuccessful) resetSent else loginFailed
                        scope.launch { snackbarHostState.showSnackbar(message) }
                    }
            }
        },
        errorMessage = errorMessage,
        snackbarHostState = snackbarHostState,
    )
}

@Composable
fun SignUpDestination(onDone: () -> Unit) {
    val context = LocalContext.current
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }
    val emailEmpty = stringResource(Res.string.error_signup_email_empty)
    val pwEmpty = stringResource(Res.string.error_signup_pw_empty)
    val pwShort = stringResource(Res.string.error_signup_pw_to_short)
    val failed = stringResource(Res.string.error_signup_failed)
    SignUpScreen(
        onSignup = { typed, password ->
            val email = typed.trim()
            when {
                email.isEmpty() -> errorMessage = emailEmpty
                password.isEmpty() -> errorMessage = pwEmpty
                password.length < 6 -> errorMessage = pwShort
                else -> FirebaseAuth.getInstance().createUserWithEmailAndPassword(email, password)
                    .addOnCompleteListener { task ->
                        if (task.isSuccessful && FirebaseAuth.getInstance().currentUser != null) {
                            StartupPrefs.isFirstStart = false
                            onDone()
                        } else {
                            errorMessage = failed + task.exception?.message
                        }
                    }
            }
        },
        errorMessage = errorMessage,
    )
}
