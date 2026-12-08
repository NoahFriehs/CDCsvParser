package at.msd.friehs_bicha.cdcsvparser.ui.compose

import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.DeltaBasis
import at.msd.friehs_bicha.cdcsvparser.app.SummaryDelta
import at.msd.friehs_bicha.cdcsvparser.ui.display.ExportSource
import com.android.tools.screenshot.PreviewTest

/** Every screenshot in both themes, at the local AVD's phone width. */
@Preview(name = "light", widthDp = 411, showBackground = true)
@Preview(name = "dark", widthDp = 411, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
annotation class LightDark

@Composable
private fun Themed(content: @Composable () -> Unit) {
    CdcsvTheme {
        Surface(color = MaterialTheme.colorScheme.background) { content() }
    }
}

@PreviewTest
@LightDark
@Composable
fun LoginScreenPreview() = Themed {
    LoginScreen(
        onLogin = { _, _ -> },
        onSkipLogin = {},
        onSignup = {},
        onForgotPassword = {},
        errorMessage = null,
        snackbarHostState = remember { SnackbarHostState() },
    )
}

@PreviewTest
@LightDark
@Composable
fun SignUpScreenErrorPreview() = Themed {
    SignUpScreen(onSignup = { _, _ -> }, errorMessage = stringResource(R.string.error_signup_pw_to_short))
}

@PreviewTest
@LightDark
@Composable
fun MoreScreenPreview() = Themed {
    MoreScreen(
        isSignedIn = false,
        onHistoryClick = {},
        onLoadFromDbClick = {},
        onAlertsClick = {},
        onManualClick = {},
        onSpendingClick = {},
        onWrapUpClick = {},
        onTaxClick = {},
        onSettingsClick = {},
        onAboutClick = {},
    )
}

@PreviewTest
@LightDark
@Composable
fun HeroCardGainPreview() = Themed {
    HeroCard(
        summary = SummaryDelta(
            headlineEur = 12345.67,
            isNetWorth = true,
            deltaEur = 210.5,
            deltaPercent = 1.73,
            basis = DeltaBasis.DAY,
        ),
        onClick = {},
    )
}

@PreviewTest
@LightDark
@Composable
fun HeroCardLossWithoutComparisonPreview() = Themed {
    HeroCard(
        summary = SummaryDelta(
            headlineEur = -865.95,
            isNetWorth = false,
            deltaEur = null,
            deltaPercent = null,
            basis = DeltaBasis.DAY,
        ),
        onClick = {},
    )
}

@PreviewTest
@LightDark
@Composable
fun MetricCardPreview() = Themed {
    MetricCard(
        iconRes = R.drawable.ic_savings_24,
        tint = MaterialTheme.colorScheme.primary,
        label = stringResource(R.string.money_spent_label),
        value = "1.234,56 €",
        subline = "+ 120 € cash",
    )
}

@PreviewTest
@LightDark
@Composable
fun AboutScreenPreview() = Themed {
    AboutScreen(onMailClick = {})
}

@PreviewTest
@LightDark
@Composable
fun ExportGuideListPreview() = Themed {
    ExportGuideList(onOpen = {})
}

@PreviewTest
@LightDark
@Composable
fun ExportGuidePreview() = Themed {
    ExportGuide(ExportSource.TrCsv, onBack = {})
}

@PreviewTest
@LightDark
@Composable
fun E1kvSectionPreview() = Themed {
    E1kvSection(
        year = 2025,
        data = at.msd.friehs_bicha.cdcsvparser.app.E1kvLines.parse(
            listOf(
                "KZ;2025;994;28.60;SSELL:2025",
                "KZ;2025;898;12.50;DIV:2025",
                "KZ;2025;861;2.00;INT:2025",
                "KN;2025;FOREIGN_WHT;-",
            ),
        )[2025],
        foreignTaxEur = null,
        onOpen = { _, _ -> null },
        onEditForeignTax = {},
        onExportPdf = {},
        onExportCsv = {},
        onCopied = {},
    )
}
