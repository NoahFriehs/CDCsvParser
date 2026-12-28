package at.msd.friehs_bicha.cdcsvparser.ui.compose.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.about_build
import at.msd.friehs_bicha.cdcsvparser.shared.resources.about_contact
import at.msd.friehs_bicha.cdcsvparser.shared.resources.about_developer
import at.msd.friehs_bicha.cdcsvparser.shared.resources.about_former_contributors
import at.msd.friehs_bicha.cdcsvparser.shared.resources.about_support
import at.msd.friehs_bicha.cdcsvparser.shared.resources.btc_adress
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cdcsvparser_gmail
import at.msd.friehs_bicha.cdcsvparser.shared.resources.developer_github
import at.msd.friehs_bicha.cdcsvparser.shared.resources.developer_name
import at.msd.friehs_bicha.cdcsvparser.shared.resources.eth_adress
import at.msd.friehs_bicha.cdcsvparser.shared.resources.former_contributor_names
import at.msd.friehs_bicha.cdcsvparser.shared.resources.hope_useful_string
import at.msd.friehs_bicha.cdcsvparser.shared.resources.problem_contact_string
import at.msd.friehs_bicha.cdcsvparser.shared.resources.support_string
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberLinkOpener
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.platform.buildName
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/**
 * About screen (Compose): the developer, the former contributors, the
 * donation addresses and the contact mail. The mail row opens the email
 * chooser (destination side); the GitHub row opens the browser.
 */
@Composable
fun AboutScreen(onMailClick: () -> Unit) {
    val openLink = rememberLinkOpener()
    val githubUrl = stringResource(Res.string.developer_github)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .pcVerticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (buildName.isNotEmpty()) {
            SectionHeader(stringResource(Res.string.about_build))
            SelectionContainer { Paragraph(shownBuildName(buildName)) }
            Spacer(Modifier.height(16.dp))
        }
        SectionHeader(stringResource(Res.string.about_developer))
        Paragraph(stringResource(Res.string.developer_name))
        Link(
            text = githubUrl,
            onClick = { openLink(githubUrl) },
        )

        Spacer(Modifier.height(16.dp))
        SectionHeader(stringResource(Res.string.about_former_contributors))
        Paragraph(stringResource(Res.string.former_contributor_names))

        Spacer(Modifier.height(16.dp))
        SectionHeader(stringResource(Res.string.about_support))
        Paragraph(stringResource(Res.string.support_string))
        // Selectable: the addresses are meant to be copied into a wallet.
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Address(stringResource(Res.string.btc_adress))
                Address(stringResource(Res.string.eth_adress))
            }
        }

        Spacer(Modifier.height(16.dp))
        SectionHeader(stringResource(Res.string.about_contact))
        Paragraph(stringResource(Res.string.hope_useful_string))
        Paragraph(stringResource(Res.string.problem_contact_string))
        Link(
            text = stringResource(Res.string.cdcsvparser_gmail),
            onClick = onMailClick,
        )
    }
}

/** "019dd1ac 2026-12-28" with its day as the user writes one; anything else as it is. */
internal fun shownBuildName(name: String): String {
    val day = runCatching { LocalDate.parse(name.substringAfterLast(' ')) }.getOrNull() ?: return name
    return "${name.substringBeforeLast(' ')} (${DateFormats.day(day)})"
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun Paragraph(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun Address(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        fontFamily = FontFamily.Monospace,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Link(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .clickable(role = Role.Button, onClick = onClick)
            .a11yTarget(),
        color = MaterialTheme.colorScheme.primary,
        textDecoration = TextDecoration.Underline,
    )
}
