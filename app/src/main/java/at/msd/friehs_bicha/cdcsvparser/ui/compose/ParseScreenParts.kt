package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.core.OfflinePriceNote
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.offline_cached_prices_hours
import at.msd.friehs_bicha.cdcsvparser.shared.resources.offline_cached_prices_minutes
import at.msd.friehs_bicha.cdcsvparser.shared.resources.offline_static_baseline_prices
import at.msd.friehs_bicha.cdcsvparser.shared.resources.priceAttribution
import org.jetbrains.compose.resources.stringResource

/** Compose Color -> ARGB int for the legacy (non-Compose) chart API. */
internal fun toArgbInt(c: Color): Int {
    fun channel(v: Float) = (v * 255f + 0.5f).toInt() and 0xFF
    return (-1 shl 24) or
        (channel(c.red) shl 16) or
        (channel(c.green) shl 8) or
        channel(c.blue)
}

/**
 * Builds the API-attribution text from the string resource, turning every
 * `<a href=...>` link into a real Compose URL annotation. The string shape
 * is under our control (values/strings.xml).
 */
@Composable
internal fun attributionAnnotatedString(): AnnotatedString {
    val raw = stringResource(Res.string.priceAttribution)
    val matches = Regex("<a href=\"([^\"]+)\">([^<]*)</a>").findAll(raw).toList()
    if (matches.isEmpty()) return AnnotatedString(raw)
    return buildAnnotatedString {
        var pos = 0
        for (m in matches) {
            append(raw.substring(pos, m.range.first))
            withLink(LinkAnnotation.Url(m.groupValues[1])) { append(m.groupValues[2]) }
            pos = m.range.last + 1
        }
        append(raw.substring(pos))
    }
}

/**
 * The offline valuation note (two stages): last cached prices with the age
 * of the oldest entry, and/or the static baseline table.
 */
@Composable
fun OfflinePriceNoteText(note: OfflinePriceNote, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        note.oldestAgeMinutes?.let { minutes ->
            // The note names the era of the cached data: hours once the
            // oldest entry is at least an hour old, minutes below that.
            Text(
                text = stringResource(
                    if (minutes >= 60) Res.string.offline_cached_prices_hours
                    else Res.string.offline_cached_prices_minutes,
                    if (minutes >= 60) minutes / 60 else minutes,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (note.usesStaticBaseline) {
            if (note.oldestAgeMinutes != null) Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(Res.string.offline_static_baseline_prices),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
