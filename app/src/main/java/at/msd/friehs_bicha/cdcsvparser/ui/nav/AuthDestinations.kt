package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.ui.compose.LoginScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.SignUpScreen
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch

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
    val emptyFields = stringResource(R.string.error_empty_fields)
    val loginFailed = stringResource(R.string.error_login_failed)
    val noEmail = stringResource(R.string.error_noEmail)
    val resetSent = stringResource(R.string.password_reset_email_sent)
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
                            PreferenceHelper.setIsFirstStart(context, false)
                            onDone()
                        } else {
                            errorMessage = loginFailed
                        }
                    }
            }
        },
        onSkipLogin = {
            PreferenceHelper.setIsFirstStart(context, false)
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
    val emailEmpty = stringResource(R.string.error_signup_email_empty)
    val pwEmpty = stringResource(R.string.error_signup_pw_empty)
    val pwShort = stringResource(R.string.error_signup_pw_to_short)
    val failed = stringResource(R.string.error_signup_failed)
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
                            PreferenceHelper.setIsFirstStart(context, false)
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
