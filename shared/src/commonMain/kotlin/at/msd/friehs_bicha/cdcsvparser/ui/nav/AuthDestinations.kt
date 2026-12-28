package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.core.CloudAccount
import at.msd.friehs_bicha.cdcsvparser.core.cloudAccount
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_empty_fields
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_login_credentials
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_login_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_login_offline
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_login_too_many
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_noEmail
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_reset_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_signup_email_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_signup_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_signup_failed_plain
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_signup_pw_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_signup_pw_to_short
import at.msd.friehs_bicha.cdcsvparser.shared.resources.password_reset_email_sent
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.LoginScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.SignUpScreen
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * A sign-in or sign-up on its way. It belongs to its screen's entry, not to
 * the composition: a rotation keeps it, and an answer that arrives after the
 * user left the screen moves nothing.
 */
class AuthViewModel : ViewModel() {
    var pending by mutableStateOf(false); private set
    var done by mutableStateOf(false); private set
    /** The text to show; [errorDetail] fills its place, when it has one. */
    var error by mutableStateOf<StringResource?>(null); private set
    var errorDetail by mutableStateOf<String?>(null); private set

    fun fail(text: StringResource, detail: String? = null) {
        pending = false
        error = text
        errorDetail = detail
    }

    fun clearError() {
        error = null
        errorDetail = null
    }

    fun signIn(typed: String, password: String) {
        // A keyboard suggestion ends the address with a space Firebase rejects.
        val email = typed.trim()
        if (email.isEmpty() || password.isEmpty()) return fail(Res.string.error_empty_fields)
        start { account -> account.signIn(email, password) { result ->
                when (result) {
                    CloudAccount.SignIn.OK -> finish()
                    CloudAccount.SignIn.WRONG_CREDENTIALS -> fail(Res.string.error_login_credentials)
                    CloudAccount.SignIn.OFFLINE -> fail(Res.string.error_login_offline)
                    CloudAccount.SignIn.TOO_MANY_TRIES -> fail(Res.string.error_login_too_many)
                    CloudAccount.SignIn.FAILED -> fail(Res.string.error_login_failed)
                }
            } }
    }

    fun signUp(typed: String, password: String) {
        val email = typed.trim()
        when {
            email.isEmpty() -> fail(Res.string.error_signup_email_empty)
            password.isEmpty() -> fail(Res.string.error_signup_pw_empty)
            password.length < 6 -> fail(Res.string.error_signup_pw_to_short)
            else -> start { account ->
                account.signUp(email, password) { ok, reason ->
                    when {
                        ok -> finish()
                        reason.isNullOrBlank() -> fail(Res.string.error_signup_failed_plain)
                        else -> fail(Res.string.error_signup_failed, reason)
                    }
                }
            }
        }
    }

    private fun start(run: (CloudAccount) -> Unit) {
        val account = cloudAccount
        if (pending || account == null) return
        error = null
        pending = true
        run(account)
    }

    private fun finish() {
        StartupPrefs.isFirstStart = false
        pending = false
        done = true
    }
}

@Composable
private fun AuthViewModel.errorText(): String? =
    error?.let { text -> errorDetail?.let { stringResource(text, it) } ?: stringResource(text) }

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
    val scope = rememberCoroutineScope()
    val viewModel: AuthViewModel = viewModel { AuthViewModel() }
    LaunchedEffect(viewModel.done) { if (viewModel.done) onDone() }
    val resetFailed = stringResource(Res.string.error_reset_failed)
    val resetSent = stringResource(Res.string.password_reset_email_sent)
    LoginScreen(
        onLogin = viewModel::signIn,
        onSkipLogin = {
            StartupPrefs.isFirstStart = false
            onDone()
        },
        onSignup = onSignUp,
        onForgotPassword = { typed ->
            val email = typed.trim()
            if (email.isEmpty()) {
                viewModel.fail(Res.string.error_noEmail)
            } else {
                viewModel.clearError()
                cloudAccount?.sendPasswordReset(email) { ok ->
                    scope.launch { snackbarHostState.showSnackbar(if (ok) resetSent else resetFailed) }
                }
            }
        },
        errorMessage = viewModel.errorText(),
        busy = viewModel.pending,
    )
}

@Composable
fun SignUpDestination(onDone: () -> Unit) {
    val viewModel: AuthViewModel = viewModel { AuthViewModel() }
    LaunchedEffect(viewModel.done) { if (viewModel.done) onDone() }
    SignUpScreen(onSignup = viewModel::signUp, errorMessage = viewModel.errorText(), busy = viewModel.pending)
}
