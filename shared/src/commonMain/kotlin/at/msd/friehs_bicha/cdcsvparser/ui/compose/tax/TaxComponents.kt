package at.msd.friehs_bicha.cdcsvparser.ui.compose.tax

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_neu_first
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_neu_first_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_show_more
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardCorners
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pageCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rowValue
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.sectionCardColors
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TaxCard(title: String, content: @Composable () -> Unit) {
    Card(shape = CardCorners, colors = sectionCardColors(), modifier = Modifier.pageCard().fillMaxWidth()) {
        // The rows carry the touch-target height themselves: no extra gap.
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
            content()
        }
    }
}

/**
 * A figure; [onClick] (its rows in Activity) adds a chevron and makes the
 * row tappable. Every row has the touch-target height, tappable or not,
 * so a card keeps one rhythm.
 */
@Composable
internal fun TaxRow(
    label: String,
    value: String,
    warn: Boolean = false,
    muted: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .a11yTarget(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                warn -> MaterialTheme.colorScheme.error
                muted -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.rowValue(),
        )
        if (onClick != null) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun TaxNote(text: String, onClick: (() -> Unit)? = null) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (onClick != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick).a11yTarget() else Modifier,
    )
}

// Always EUR: the figures are for an Austrian return, not the display currency.
internal fun eur(v: Double): String = StringHelper.formatAmountToString(v, 2, "EUR", false)

// A year with missing prices: the estimate is only approximate.
internal fun estimate(v: Double, missing: Int?): String = if (missing != null) "~" + eur(v) else eur(v)

/** The year's choice to sell Neu lots before Alt ones (default: oldest first). */
@Composable
internal fun NeuFirstChoice(on: Boolean, onChange: (Boolean) -> Unit) {
    Card(shape = CardCorners, colors = sectionCardColors(), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            TaxSwitch(stringResource(Res.string.tax_neu_first), on, onChange)
            TaxNote(stringResource(Res.string.tax_neu_first_hint))
        }
    }
}

/** An option that changes the tax result: the whole row toggles it, a screen reader names it. */
@Composable
internal fun TaxSwitch(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .a11yTarget(),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked = on, onCheckedChange = null)
    }
}

/** [items] in steps of [LIST_STEP]: a year can hold hundreds of sales, and the screen's column composes all it is given. */
@Composable
internal fun <T> Stepped(items: List<T>, key: Any?, row: @Composable (T) -> Unit) {
    var shown by rememberSaveable(key) { mutableIntStateOf(LIST_STEP) }
    items.take(shown).forEach { row(it) }
    val more = items.size - shown
    if (more > 0) {
        TaxNote(pluralStringResource(Res.plurals.tax_show_more, more, more), onClick = { shown += LIST_STEP })
    }
}

private const val LIST_STEP = 50
