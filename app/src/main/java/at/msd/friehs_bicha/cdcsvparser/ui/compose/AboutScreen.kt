package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R

/**
 * About screen (Compose): the developer, the former contributors, the
 * donation addresses and the contact mail. The mail row opens the email
 * chooser (destination side); the GitHub row opens the browser.
 */
@Composable
fun AboutScreen(onMailClick: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val githubUrl = stringResource(R.string.developer_github)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionHeader(stringResource(R.string.about_developer))
        Paragraph(stringResource(R.string.developer_name))
        Link(
            text = githubUrl,
            onClickLabel = "github",
            onClick = { uriHandler.openUri(githubUrl) },
        )

        Spacer(Modifier.height(16.dp))
        SectionHeader(stringResource(R.string.about_former_contributors))
        Paragraph(stringResource(R.string.former_contributor_names))

        Spacer(Modifier.height(16.dp))
        SectionHeader(stringResource(R.string.about_support))
        Paragraph(stringResource(R.string.support_string))
        // Selectable: the addresses are meant to be copied into a wallet.
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Address(stringResource(R.string.btc_adress))
                Address(stringResource(R.string.eth_adress))
            }
        }

        Spacer(Modifier.height(16.dp))
        SectionHeader(stringResource(R.string.about_contact))
        Paragraph(stringResource(R.string.hope_useful_string))
        Paragraph(stringResource(R.string.problem_contact_string))
        Link(
            text = stringResource(R.string.cdcsvparser_gmail),
            onClickLabel = "mail",
            onClick = onMailClick,
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    // Explicit scheme roles: this screen has no Scaffold/Surface, and M3's
    // MaterialTheme does NOT provide LocalContentColor, so bare Text
    // defaults to the platform black (unreadable in dark mode).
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
private fun Link(text: String, onClickLabel: String, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .clickable(onClickLabel = onClickLabel, onClick = onClick)
            .a11yTarget(),
        color = MaterialTheme.colorScheme.primary,
        textDecoration = TextDecoration.Underline,
    )
}
