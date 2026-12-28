package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.entry_delete
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pcSettings
import org.jetbrains.compose.resources.stringResource

/*
 * What a mouse needs and a finger does not: a bar to drag, a bin to click, the
 * right button. On a phone (no [pcSettings]) none of it exists.
 */

/** A scroll bar's thumb: where it starts and how long it is, and how far the content goes per dragged pixel. */
internal class Thumb(val top: Float, val length: Float, val contentPerPixel: Float) {
    companion object {
        /** [viewport] of a [content] scrolled by [scrolled]; null = all of it is in view. */
        fun of(viewport: Float, content: Float, scrolled: Float, minLength: Float): Thumb? {
            val range = content - viewport
            if (viewport <= 0f || range < 1f) return null
            val length = (viewport * viewport / content).coerceIn(minLength.coerceAtMost(viewport), viewport)
            val way = viewport - length
            if (way <= 0f) return null
            return Thumb(way * (scrolled / range).coerceIn(0f, 1f), length, range / way)
        }
    }
}

/** [verticalScroll], on a PC with a bar at the right edge. */
fun Modifier.pcVerticalScroll(state: ScrollState): Modifier = scrollBar(state) { height, min ->
    Thumb.of(height, height + state.maxValue, state.value.toFloat(), min)
}.verticalScroll(state)

/** The same bar for a list; rows not seen yet count with the average height of the ones in view. */
fun Modifier.pcScrollBar(state: LazyListState): Modifier = scrollBar(state) { height, min ->
    val info = state.layoutInfo
    val seen = info.visibleItemsInfo
    if (seen.isEmpty()) return@scrollBar null
    val average = seen.sumOf { it.size }.toFloat() / seen.size
    Thumb.of(height, average * info.totalItemsCount, average * state.firstVisibleItemIndex + state.firstVisibleItemScrollOffset, min)
}

private fun Modifier.scrollBar(state: ScrollableState, thumb: (height: Float, minLength: Float) -> Thumb?): Modifier {
    if (pcSettings == null) return this
    return drawWithContent {
        drawContent()
        val bar = thumb(size.height, MIN_THUMB.toPx()) ?: return@drawWithContent
        val width = BAR.toPx()
        drawRoundRect(BAR_COLOR, Offset(size.width - width - 2.dp.toPx(), bar.top), Size(width, bar.length), CornerRadius(width / 2))
    }.pointerInput(state) {
        awaitEachGesture {
            // Before the content: a row under the bar must not take the click.
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.position.x < size.width - GRIP.toPx()) return@awaitEachGesture
            val bar = thumb(size.height.toFloat(), MIN_THUMB.toPx()) ?: return@awaitEachGesture
            down.consume()
            // Beside the thumb: it jumps there first.
            if (down.position.y !in bar.top..bar.top + bar.length) {
                state.dispatchRawDelta((down.position.y - bar.top - bar.length / 2) * bar.contentPerPixel)
            }
            drag(down.id) { change ->
                state.dispatchRawDelta(change.positionChange().y * bar.contentPerPixel)
                change.consume()
            }
        }
    }
}

private val BAR = 6.dp
private val GRIP = 12.dp
private val MIN_THUMB = 32.dp

/** Seen on the light and the dark surface alike. */
private val BAR_COLOR = Color.Gray.copy(alpha = 0.55f)

/** The right mouse button does what a long press does on a phone. */
fun Modifier.pcRightClick(onClick: () -> Unit): Modifier = if (pcSettings == null) this else pointerInput(onClick) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type != PointerEventType.Press || !event.buttons.isSecondaryPressed) continue
            event.changes.forEach { it.consume() }
            onClick()
        }
    }
}

/** On a PC a bin beside [content] while the mouse is over the row: nobody swipes with a mouse. */
@Composable
internal fun PcDeleteOnHover(enabled: Boolean = true, onDelete: () -> Unit, content: @Composable () -> Unit) {
    if (pcSettings == null) return content()
    val row = remember { MutableInteractionSource() }
    val bin = remember { MutableInteractionSource() }
    val hovered by row.collectIsHoveredAsState()
    val focused by bin.collectIsFocusedAsState()
    // Opaque: the swipe's red delete background lies behind the row.
    Row(Modifier.background(MaterialTheme.colorScheme.surface).hoverable(row), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { content() }
        // Its place is always taken: the text must not jump under the mouse.
        HintIconButton(stringResource(Res.string.entry_delete), onClick = onDelete, enabled = enabled, modifier = Modifier.alpha(if (enabled && (hovered || focused)) 1f else 0f), interactionSource = bin) {
            Icon(Icons.Filled.Delete, contentDescription = stringResource(Res.string.entry_delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
