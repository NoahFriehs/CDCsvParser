package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.close
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pcSettings
import org.jetbrains.compose.resources.stringResource

/** A sheet that opens at its full height at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberFullSheet(): SheetState =
    rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))

/**
 * A sheet from the bottom edge on a phone; on a PC, where that edge is far
 * from everything, a window in the middle, at most [pcWidth] wide. Without
 * [state] the sheet may open half.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppSheet(onDismiss: () -> Unit, state: SheetState? = null, pcWidth: Dp = 640.dp, content: @Composable ColumnScope.() -> Unit) {
    if (pcSettings == null) {
        if (state == null) ModalBottomSheet(onDismissRequest = onDismiss, content = content)
        else ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, content = content)
        return
    }
    val maxHeight = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height * PC_SHARE).toDp() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = pcWidth).fillMaxWidth().heightIn(max = maxHeight),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(Modifier.padding(bottom = 16.dp)) {
                HintIconButton(stringResource(Res.string.close), onClick = onDismiss, modifier = Modifier.align(Alignment.End).padding(top = 4.dp, end = 4.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(Res.string.close))
                }
                content()
            }
        }
    }
}

private const val PC_SHARE = 0.85f
