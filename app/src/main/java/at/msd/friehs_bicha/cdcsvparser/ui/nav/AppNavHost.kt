package at.msd.friehs_bicha.cdcsvparser.ui.nav

import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.ui.compose.Motion

/**
 * The single-activity shell: one top bar (title, up, the settings action on
 * Main and Parse only), one snackbar host, the import progress dialog and
 * the NavHost of every destination.
 *
 * [showLoginFirst] = the very first start on this device (the sign-in screen
 * opens over Main); [openParse] = the fast-start launch, consumed once by the
 * activity before it gets here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavHost(showLoginFirst: Boolean, openParse: Boolean) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    var progressVisible by rememberSaveable { mutableStateOf(false) }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val canGoUp = navController.previousBackStackEntry != null && backStackEntry != null
    val showSettingsAction = destination?.hasRoute<MainRoute>() == true || destination?.hasRoute<ParseRoute>() == true

    LaunchedEffect(Unit) {
        if (showLoginFirst) navController.navigate(LoginRoute)
        if (openParse) navController.navigate(ParseRoute())
    }

    // Motion: fade each destination in, direction-neutral (the text-based
    // UiAutomator tests never observe a moving frame); none when the user
    // disabled animations.
    val context = LocalContext.current
    val reduceMotion = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) <= 0f
    }
    val enter: EnterTransition = if (reduceMotion) EnterTransition.None else
        fadeIn(tween(Motion.DESTINATION_FADE_MS, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)))

    fun backToMain() {
        navController.popBackStack(MainRoute, inclusive = false)
    }

    Scaffold(
        // The activity root already pads for the system bars.
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0),
                title = { Text(stringResource(R.string.cdcsvparser)) },
                navigationIcon = {
                    if (canGoUp) {
                        IconButton(onClick = { navController.navigateUp() }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(androidx.appcompat.R.string.abc_action_bar_up_description),
                            )
                        }
                    }
                },
                actions = {
                    if (showSettingsAction) {
                        IconButton(onClick = { navController.navigate(SettingsRoute) }) {
                            Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
                        }
                    }
                },
            )
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = MainRoute,
            modifier = Modifier.padding(padding),
            enterTransition = { enter },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { enter },
            popExitTransition = { ExitTransition.None },
        ) {
            composable<MainRoute> {
                MainDestination(
                    snackbarHostState = snackbarHostState,
                    showProgress = { progressVisible = it },
                    onParse = { dedup -> navController.navigate(ParseRoute(dedupNote = dedup)) },
                    onNetWorth = { navController.navigate(NetWorthRoute) },
                )
            }
            composable<ParseRoute> {
                ParseDestination(
                    snackbarHostState = snackbarHostState,
                    onBack = { navController.popBackStack() },
                    onWalletView = { navController.navigate(WalletViewRoute) },
                    onAllTransactions = { navController.navigate(TransactionsRoute) },
                )
            }
            composable<TransactionsRoute> {
                TransactionsDestination(onTransactionClick = { navController.navigate(TransactionDetailRoute(it)) })
            }
            composable<TransactionDetailRoute> { entry ->
                val route = entry.toRoute<TransactionDetailRoute>()
                TransactionDetailDestination(route.transactionId, onGone = { navController.popBackStack() })
            }
            composable<WalletViewRoute> {
                WalletViewDestination(onWalletClick = { navController.navigate(AssetsFilterRoute(it)) })
            }
            composable<AssetsFilterRoute> { entry ->
                val route = entry.toRoute<AssetsFilterRoute>()
                AssetsFilterDestination(route.walletId, onTransactionClick = { navController.navigate(TransactionDetailRoute(it)) })
            }
            composable<NetWorthRoute> {
                NetWorthDestination(
                    onTrackedAssetsClick = { navController.navigate(WalletViewRoute) },
                    onSettingsClick = { navController.navigate(SettingsRoute) },
                )
            }
            composable<SettingsRoute> {
                SettingsDestination(
                    snackbarHostState = snackbarHostState,
                    onAbout = { navController.navigate(AboutRoute) },
                    onLogin = { navController.navigate(LoginRoute) },
                    onSignedOut = ::backToMain,
                )
            }
            composable<AboutRoute> { AboutDestination() }
            composable<LoginRoute> {
                LoginDestination(
                    snackbarHostState = snackbarHostState,
                    onSignUp = { navController.navigate(SignUpRoute) },
                    onDone = ::backToMain,
                )
            }
            composable<SignUpRoute> { SignUpDestination(onDone = ::backToMain) }
        }
    }

    if (progressVisible) ProgressDialog()
}

/** The blocking "Please wait" dialog while the file picker / import dispatch runs. */
@Composable
private fun ProgressDialog() {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
    ) {
        Surface(shape = androidx.compose.material3.MaterialTheme.shapes.medium) {
            Row(
                modifier = Modifier.padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator()
                Text(stringResource(R.string.please_wait))
            }
        }
    }
}
