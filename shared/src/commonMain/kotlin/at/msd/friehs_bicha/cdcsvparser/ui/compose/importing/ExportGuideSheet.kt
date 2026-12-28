package at.msd.friehs_bicha.cdcsvparser.ui.compose.importing

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_back
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_checked
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_help_link
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_reads
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_steps
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_tips
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_unverified
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guides_title
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.AppSheet
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HintIconButton
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberFullSheet
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberLinkOpener
import at.msd.friehs_bicha.cdcsvparser.ui.display.ExportGuides
import at.msd.friehs_bicha.cdcsvparser.ui.display.ExportSource
import at.msd.friehs_bicha.cdcsvparser.ui.display.monthTitle
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pcSettings
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/**
 * The export guides as one bottom sheet: the source list, or the guide of
 * [start] when the caller already knows the source (the type picker). Back
 * from a guide returns to the list only when the sheet opened on the list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportGuideSheet(start: ExportSource? = null, onDismiss: () -> Unit) {
    var open by remember { mutableStateOf(start) }
    val scope = rememberCoroutineScope()
    val sheet = rememberFullSheet()
    AppSheet(
        onDismiss = {
            if (open != null && start == null) {
                // Back from a guide returns to the list, as its arrow does. The
                // sheet has hidden itself by now: unless shown again it stays
                // over the page, invisible, and takes the taps.
                open = null
                if (pcSettings == null) scope.launch { sheet.show() }
            } else {
                onDismiss()
            }
        },
        state = sheet,
    ) {
        Column(
            modifier = Modifier
                .pcVerticalScroll(key(open) { rememberScrollState() })
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            val source = open
            if (source == null) {
                Text(stringResource(Res.string.guides_title), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                ExportGuideList(onOpen = { open = it })
            } else {
                ExportGuide(source, onBack = if (start == null) ({ open = null }) else null)
            }
        }
    }
}

/** One row per source: its name and the file it yields. */
@Composable
fun ExportGuideList(onOpen: (ExportSource) -> Unit) {
    Column {
        ExportGuides.shown.forEach { source ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(source) }
                    .padding(vertical = 10.dp)
                    .a11yTarget(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(source.title), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(source.fileKind),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** A single guide: numbered steps, what the app reads, tips, the help link and the check date. */
@Composable
fun ExportGuide(source: ExportSource, onBack: (() -> Unit)?) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                HintIconButton(stringResource(Res.string.guide_back), onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(Res.string.guide_back),
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            Column {
                Text(stringResource(source.title), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(source.fileKind),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        GuideHeading(Res.string.guide_steps)
        stringArrayResource(source.steps).forEachIndexed { index, step ->
            Row(Modifier.padding(vertical = 3.dp)) {
                Text("${index + 1}.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(24.dp))
                Text(step, style = MaterialTheme.typography.bodyMedium)
            }
        }
        GuideHeading(Res.string.guide_reads)
        Text(stringResource(source.reads), style = MaterialTheme.typography.bodyMedium)
        GuideHeading(Res.string.guide_tips)
        Text(stringResource(source.tips), style = MaterialTheme.typography.bodyMedium)
        source.helpUrl?.let { urlRes ->
            val url = stringResource(urlRes)
            val openLink = rememberLinkOpener()
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { openLink(url) }, modifier = Modifier.a11yTarget()) {
                Text(stringResource(Res.string.guide_help_link))
            }
        }
        Spacer(Modifier.height(8.dp))
        // Unconfirmed steps say so instead of carrying a check date.
        val footer = if (source.verified) {
            val month = remember(source) {
                monthTitle(source.checked)
            }
            stringResource(Res.string.guide_checked, month)
        } else {
            stringResource(Res.string.guide_unverified)
        }
        Text(
            footer,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GuideHeading(text: StringResource) {
    Spacer(Modifier.height(16.dp))
    Text(stringResource(text), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
}
