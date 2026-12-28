package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pcSettings
import kotlin.math.roundToInt

/**
 * [content] whose value stands beside the mouse: [textAt] names what lies at
 * a point of it (null = nothing there), [line] marks the point's column. A
 * phone has no mouse and gets [content] alone. Clicks pass through.
 */
@Composable
internal fun PcHover(textAt: (Offset, IntSize) -> String?, line: Boolean = false, content: @Composable () -> Unit) {
    if (pcSettings == null) return content()
    val at = remember { mutableStateOf<Offset?>(null) }
    Box(
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    at.value = event.changes.first().position.takeIf { event.type != PointerEventType.Exit }
                }
            }
        },
    ) {
        content()
        HoverText(at, textAt, line)
    }
}

/** Apart from the content: only this follows every move of the mouse. */
@Composable
private fun BoxScope.HoverText(at: State<Offset?>, textAt: (Offset, IntSize) -> String?, line: Boolean) {
    val find by rememberUpdatedState(textAt)
    val size = remember { mutableStateOf(IntSize.Zero) }
    val text = at.value?.let { find(it, size.value) }
    val lineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    Box(
        Modifier.matchParentSize().clearAndSetSemantics {}.drawBehind {
            val x = at.value?.x ?: return@drawBehind
            if (line && text != null) drawLine(lineColor, Offset(x, 0f), Offset(x, this.size.height), 1.dp.toPx())
        }.layout { measurable, constraints ->
            size.value = IntSize(constraints.maxWidth, constraints.maxHeight)
            val placeable = measurable.measure(Constraints(maxWidth = constraints.maxWidth))
            layout(constraints.maxWidth, constraints.maxHeight) {
                at.value?.let { placeable.place(tipPlace(it, IntSize(placeable.width, placeable.height), constraints.maxWidth, 12.dp.roundToPx())) }
            }
        },
    ) {
        if (text != null) {
            Surface(color = MaterialTheme.colorScheme.inverseSurface, shape = MaterialTheme.shapes.extraSmall) {
                Text(text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Right above the mouse, left of it where the right side ends, below it at the top edge: never under the pointer. */
internal fun tipPlace(mouse: Offset, tip: IntSize, width: Int, gap: Int): IntOffset {
    val right = mouse.x.roundToInt() + gap
    val x = if (right + tip.width <= width) right else mouse.x.roundToInt() - gap - tip.width
    val above = mouse.y.roundToInt() - gap - tip.height
    return IntOffset(x.coerceAtLeast(0), if (above >= 0) above else mouse.y.roundToInt() + gap)
}
