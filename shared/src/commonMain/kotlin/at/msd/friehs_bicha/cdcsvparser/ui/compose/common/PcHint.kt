package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pcSettings

/**
 * [content] with [hint] beside the mouse that rests on it; on a phone, and
 * without a hint, just the content. It gets the modifier it has to use: in a
 * PC window [modifier] belongs to the box around it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PcHint(hint: String?, modifier: Modifier = Modifier, content: @Composable (Modifier) -> Unit) {
    if (pcSettings == null) return content(modifier)
    // The tooltip hands its modifier to an inner box: a weight or an alignment would be lost there.
    Box(modifier, propagateMinConstraints = true) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
            tooltip = { if (hint != null) PlainTooltip(Modifier.widthIn(max = 400.dp)) { Text(hint) } },
            state = rememberTooltipState(),
            // Nothing to say: the box stays, so that a text which gets cut later keeps its place.
            enableUserInput = hint != null,
        ) { content(Modifier) }
    }
}

/** An icon button that says on a PC what it does ([hint] = its icon's description). */
@Composable
fun HintIconButton(
    hint: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) = PcHint(hint, modifier) { IconButton(onClick, it, enabled, interactionSource = interactionSource, content = content) }

/** A text of at most [maxLines] lines; cut, or shortened from [full], it stands whole beside the mouse. */
@Composable
internal fun CutText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    maxLines: Int = 1,
    full: String = text,
) {
    var cut by remember(text) { mutableStateOf(false) }
    PcHint(full.takeIf { cut || it != text }, modifier) {
        Text(text, it, color = color, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, onTextLayout = { l -> cut = l.hasVisualOverflow })
    }
}
