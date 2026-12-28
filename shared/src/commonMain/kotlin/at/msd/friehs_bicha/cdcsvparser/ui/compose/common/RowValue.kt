package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints

/** The most of a row its value takes; the label keeps the rest. */
private const val VALUE_SHARE = 0.6f

/**
 * For the value beside a `weight(1f)` label: a row measures its unweighted
 * children first, so a long value (a sentence, a large font) would take the
 * whole width and leave the label none. Capped, it wraps instead.
 */
internal fun Modifier.rowValue(): Modifier = layout { measurable, constraints ->
    val max = if (constraints.hasBoundedWidth) (constraints.maxWidth * VALUE_SHARE).toInt() else Constraints.Infinity
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = max))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}
