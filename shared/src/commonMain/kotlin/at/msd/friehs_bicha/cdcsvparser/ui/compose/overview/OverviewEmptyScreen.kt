package at.msd.friehs_bicha.cdcsvparser.ui.compose.overview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.DeltaBasis
import at.msd.friehs_bicha.cdcsvparser.app.SummaryDelta
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_open
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guides_overview_link
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_text
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_file_open_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.load_latest_from_database
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_tracked
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.summary_delta_basis_30d
import at.msd.friehs_bicha.cdcsvparser.shared.resources.summary_delta_basis_day
import at.msd.friehs_bicha.cdcsvparser.shared.resources.summary_delta_down_a11y
import at.msd.friehs_bicha.cdcsvparser.shared.resources.summary_delta_down_abs_a11y
import at.msd.friehs_bicha.cdcsvparser.shared.resources.summary_delta_flat_a11y
import at.msd.friehs_bicha.cdcsvparser.shared.resources.summary_delta_missing_a11y
import at.msd.friehs_bicha.cdcsvparser.shared.resources.summary_delta_up_a11y
import at.msd.friehs_bicha.cdcsvparser.shared.resources.summary_delta_up_abs_a11y
import at.msd.friehs_bicha.cdcsvparser.shared.resources.summary_hint_networth
import at.msd.friehs_bicha.cdcsvparser.shared.resources.summary_prices_missing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.upload_file
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_unpriced
import at.msd.friehs_bicha.cdcsvparser.shared.resources.welcome_message
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardCorners
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HeroValueStyle
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.Motion
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.chartPlColor
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.ExportGuideSheet
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The Overview tab before any model is posted: the import-first layout
 * (upload, the newest history entry, the cloud load). The SAF flow, the
 * history dialog and the progress dialog live in the shell's import host.
 */
@Composable
fun OverviewEmptyScreen(
    /**
     * The resolved summary hero state (headline + delta chip), built by
     * the pure point-in-time builder (null = no live core state yet:
     * the card stays hidden, never a placeholder number).
     */
    summary: SummaryDelta?,
    isSignedIn: Boolean,
    /** Display name of the newest history file, or null when there is none. */
    newestHistoryFile: String?,
    onUploadClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onLoadFromDbClick: () -> Unit,
    onNetWorthClick: () -> Unit,
    /** Opens a full copy (a new phone); null = not offered. */
    onOpenCopyClick: (() -> Unit)? = null,
) {
    Scaffold { padding ->
        // Fills the screen, and scrolls where the screen is lower than its content (landscape, split screen).
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        Column(
            modifier = Modifier
                .pcVerticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
            Text(
                text = stringResource(Res.string.welcome_message),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = 32.dp),
            )

            if (summary != null) {
                Spacer(Modifier.height(16.dp))
                HeroCard(summary, onNetWorthClick)
            }

            }
            Column {
            var guidesOpen by remember { mutableStateOf(false) }
            if (guidesOpen) ExportGuideSheet(onDismiss = { guidesOpen = false })
            TextButton(
                onClick = { guidesOpen = true },
                modifier = Modifier.align(Alignment.CenterHorizontally).a11yTarget(),
            ) {
                Text(stringResource(Res.string.guides_overview_link))
            }
            Spacer(Modifier.height(8.dp))

            FilledTonalButton(
                onClick = onUploadClick,
                modifier = Modifier.fillMaxWidth().a11yTarget(),
            ) {
                Icon(
                    painter = painterResource(Res.drawable.ic_file_open_24),
                    contentDescription = null,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(20.dp),
                )
                Text(stringResource(Res.string.upload_file))
            }
            if (onOpenCopyClick != null) {
                TextButton(
                    onClick = onOpenCopyClick,
                    modifier = Modifier.align(Alignment.CenterHorizontally).a11yTarget(),
                ) { Text(stringResource(Res.string.full_copy_open)) }
            }

            AnimatedVisibility(
                visible = newestHistoryFile != null,
                enter = Motion.sectionEnter(),
                exit = Motion.sectionExit(),
            ) {
                // AnimatedVisibility lays its children out like a Box: the
                // Column keeps the caption above the button, not on it.
                Column {
                    val historyFile = newestHistoryFile.orEmpty()
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(Res.string.history_text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onHistoryClick,
                        modifier = Modifier.fillMaxWidth().a11yTarget(),
                    ) {
                        Text(historyFile)
                    }
                }
            }

            AnimatedVisibility(
                visible = isSignedIn,
                enter = Motion.sectionEnter(),
                exit = Motion.sectionExit(),
            ) {
                Column {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onLoadFromDbClick,
                        modifier = Modifier.fillMaxWidth().a11yTarget(),
                    ) {
                        Text(stringResource(Res.string.load_latest_from_database))
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            }
        }
        }
    }
}

/**
 * The net-worth hero: the ONE core-computed headline of the overview (the
 * full breakdown lives on the net-worth drill-down) + the point-in-time
 * delta chip of the tracked series. Tap = the net-worth screen.
 */
@Composable
fun HeroCard(
    summary: SummaryDelta,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Positions the amount leaves out for want of a price; null = no price is known yet at all. */
    unpriced: Int? = 0,
) {
    val headline = summary.headlineEur
    Card(
        modifier = modifier,
        shape = CardCorners,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            // The empty sheet cannot claim a net worth: the
            // headline degrades to the tracked figure and the
            // hint row offers the sheet's entry point.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(
                        if (summary.isNetWorth) {
                            Res.string.networth_title
                        } else {
                            Res.string.networth_row_tracked
                        },
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                // The card opens the net-worth breakdown: say so.
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.height(8.dp))
            // The hero number: the emphasized (hero) type layer.
            Text(
                text = StringHelper.formatAmountToString(headline),
                style = HeroValueStyle,
                // No percent sits next to the hero, so a tinted mask would leak the sign.
                color = if (headline < 0 && !Privacy.hidden) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                },
            )
            if (unpriced != 0) {
                Text(
                    text = if (unpriced == null) stringResource(Res.string.summary_prices_missing)
                    else pluralStringResource(Res.plurals.wallets_unpriced, unpriced, unpriced),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.height(8.dp))
            DeltaChip(summary)
            if (!summary.isNetWorth) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(Res.string.summary_hint_networth),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

/**
 * The summary delta chip: the tracked series' point-in-time change vs
 * the active basis, as a small tonal surface. Static on purpose (no
 * spring of its own - it inherits the theme's motion gate by living in
 * the themed surface). The VISIBLE text is minimal; the full value is
 * announced via the content description (the non-graphical data path:
 * the delta is announced, not painted). A missing previous point
 * renders "-" - never a fabricated 0.0 %.
 */
@Composable
private fun DeltaChip(summary: SummaryDelta) {
    val up = (summary.deltaEur ?: 0.0) > 0.0
    val down = (summary.deltaEur ?: 0.0) < 0.0
    val hasDelta = summary.deltaEur != null
    val basisLabel = stringResource(
        if (summary.basis == DeltaBasis.THIRTY_DAYS) {
            Res.string.summary_delta_basis_30d
        } else {
            Res.string.summary_delta_basis_day
        },
    )
    // The direction is carried by the arrow + the tint: the amount stays
    // a magnitude (no sign doubling), the percent an absolute value.
    val deltaEur = summary.deltaEur ?: 0.0
    val amountText = StringHelper.formatAmountToString(kotlin.math.abs(deltaEur))
    // Locale captured once per composition (a per-app locale switch
    // recreates the activity, so the captured value stays truthful).
    val localeTag = remember { Fmt.languageTag() }
    // Absolute percent (the arrow + the tint carry the direction - no
    // sign doubling in the visible chip or the announced sentence).
    val pctText = summary.deltaPercent?.let {
        Fmt.fixed(kotlin.math.abs(it), 1, localeTag)
    }

    // The announced sentence carries the whole value incl. the active
    // basis (the visible chip is a glance, the description is the data).
    val a11y = when {
        !hasDelta -> stringResource(Res.string.summary_delta_missing_a11y, basisLabel)
        up && pctText != null ->
            stringResource(Res.string.summary_delta_up_a11y, pctText, amountText, basisLabel)

        up -> stringResource(Res.string.summary_delta_up_abs_a11y, amountText, basisLabel)
        down && pctText != null ->
            stringResource(Res.string.summary_delta_down_a11y, pctText, amountText, basisLabel)

        down -> stringResource(Res.string.summary_delta_down_abs_a11y, amountText, basisLabel)
        else -> stringResource(Res.string.summary_delta_flat_a11y, amountText, basisLabel)
    }
    val arrow = when {
        !hasDelta -> "\u2013" // –
        up -> "\u25B2" // ▲
        down -> "\u25BC" // ▼
        else -> "\u2192" // →
    }
    // Missing state: only the dash + the basis (en-dash + the basis label).
    val visible = if (!hasDelta) {
        listOf("\u2013", basisLabel).joinToString(" ")
    } else {
        buildList {
            add(arrow)
            add(listOfNotNull(pctText?.let { "$it %" }, amountText).joinToString(" · "))
            add(basisLabel)
        }.joinToString(" ")
    }

    // A flat exactly-zero change is neutral (the error tint would read
    // as a loss).
    val neutral = !hasDelta || summary.deltaEur == 0.0
    val container = when {
        neutral -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        up -> chartPlColor().copy(alpha = 0.15f)
        else -> MaterialTheme.colorScheme.error.copy(alpha = 0.15f)
    }
    // Light theme: the chart green / error red on their own 15 % tint over the
    // hero's container stay under 4.5:1 at this text size - darker inks of
    // the same hues; the dark theme's pastels already pass.
    val dark = isSystemInDarkTheme()
    val content = when {
        neutral -> MaterialTheme.colorScheme.onSurfaceVariant
        up -> if (dark) chartPlColor() else Color(0xFF166534)
        else -> if (dark) MaterialTheme.colorScheme.error else Color(0xFF93000A)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
    ) {
        Text(
            text = visible,
            style = MaterialTheme.typography.labelMedium,
            color = content,
            modifier = Modifier
                .background(container, RoundedCornerShape(999.dp))
                .semantics { contentDescription = a11y }
                .padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
}
