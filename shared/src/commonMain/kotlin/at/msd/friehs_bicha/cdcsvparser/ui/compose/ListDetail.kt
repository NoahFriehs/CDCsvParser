package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.close
import at.msd.friehs_bicha.cdcsvparser.shared.resources.pc_pick_entry
import org.jetbrains.compose.resources.stringResource

/** From this width on what a list opens stands beside it. */
private val BESIDE_FROM = 1000.dp

/** The list takes two fifths, but no more than its rows can use. */
internal fun listWidth(window: Dp): Dp = (window * 0.4f).coerceIn(440.dp, 640.dp)

/** What a list alone takes: over a whole window its amounts stand far from their names. */
private val ALONE_MAX = 840.dp

/** The id of the row whose detail stands beside the list; null = none. */
internal val LocalOpenRow = compositionLocalOf<Int?> { null }

/**
 * A [list] and, in a wide window (PC, tablet), the [detail] of its [open] entry beside
 * it. The list is told whether a click opens beside it or a page of its own.
 * A window that gets too narrow hands the open entry to [onNarrow], which
 * shows it as that page.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun <K : Any> ListDetail(
    open: K?,
    /** The row [open] belongs to. */
    rowOf: (K) -> Int,
    onNarrow: (K) -> Unit,
    onClose: () -> Unit,
    title: String?,
    list: @Composable (beside: Boolean) -> Unit,
    detail: @Composable (K) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val window = maxWidth
        val beside = window >= BESIDE_FROM
        val hand by rememberUpdatedState(onNarrow)
        LaunchedEffect(beside) { if (!beside && open != null) hand(open) }
        // Back closes what stands beside the list before it leaves the page.
        BackHandler(beside && open != null) { onClose() }
        // The list at the same place at every width: it keeps where it was scrolled to.
        Row(Modifier.fillMaxSize()) {
            Box(if (beside) Modifier.width(listWidth(window)) else Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                CompositionLocalProvider(LocalOpenRow provides open?.takeIf { beside }?.let(rowOf)) {
                    Box(Modifier.widthIn(max = ALONE_MAX)) { list(beside) }
                }
            }
            if (beside) {
                VerticalDivider()
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    if (open == null) {
                        Text(
                            stringResource(Res.string.pc_pick_entry),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        )
                    } else {
                        Column(Modifier.widthIn(max = ALONE_MAX)) {
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(title.orEmpty(), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                                HintIconButton(stringResource(Res.string.close), onClick = onClose) {
                                    Icon(Icons.Filled.Close, contentDescription = stringResource(Res.string.close))
                                }
                            }
                            key(open) { OwnViewModels { detail(open) } }
                        }
                    }
                }
            }
        }
    }
}

/** The view models of [content] live as long as it is shown: the list beside it uses some of the same kinds. */
@Composable
private fun OwnViewModels(content: @Composable () -> Unit) {
    val owner = remember { PaneOwner() }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
}

private class PaneOwner : ViewModelStoreOwner, RememberObserver {
    override val viewModelStore = ViewModelStore()
    override fun onRemembered() = Unit
    override fun onForgotten() = viewModelStore.clear()
    override fun onAbandoned() = viewModelStore.clear()
}

/** Marks the row whose detail stands beside the list. */
@Composable
internal fun Modifier.openRow(id: Int): Modifier =
    if (LocalOpenRow.current == id) background(MaterialTheme.colorScheme.secondaryContainer) else this
