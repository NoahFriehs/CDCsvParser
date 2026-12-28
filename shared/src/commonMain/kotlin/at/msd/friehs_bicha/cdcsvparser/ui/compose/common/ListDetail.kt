package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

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
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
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

/** A row whose detail stands beside the list; by depot one position has a row in each ([depot]). */
internal data class OpenRow(val id: Int, val depot: String = "")

/** null = nothing stands beside the list. */
internal val LocalOpenRow = compositionLocalOf<OpenRow?> { null }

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
    /** The row [open] belongs to now: the detail can move on to another one by itself. */
    rowOf: (K) -> OpenRow,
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
        val picked by rememberUpdatedState(open)
        // A preview has no page to keep them.
        val models = if (LocalViewModelStoreOwner.current == null) remember { PaneModels() } else viewModel { PaneModels() }
        // Kept here too: this page is measured narrow while it leaves, and the detail is gone before its place was saved.
        val saved = rememberSaveableStateHolder()
        DisposableEffect(open) {
            models.keepOnly(open)
            // Another entry, not the page's end: that one saves what the holder has.
            onDispose { if (open != null && picked != open) saved.removeState(open.toString()) }
        }
        val page = LocalLifecycleOwner.current
        // Only while this page is on show: under a page that opens over it, it is measured once more with that one's width.
        LaunchedEffect(beside, page) {
            page.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { if (!beside) picked?.let(hand) }
        }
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
                            saved.SaveableStateProvider(open.toString()) {
                                CompositionLocalProvider(LocalViewModelStoreOwner provides remember { models.of(open) }) { detail(open) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The view models of what stands beside the list, apart from the list's own of
 * the same kinds. They live with the page, not with what is drawn: Back from a
 * transaction finds the rows, and with them the place scrolled to.
 */
private class PaneModels : ViewModel() {
    private val owners = HashMap<Any, PaneOwner>()

    fun of(entry: Any): ViewModelStoreOwner = owners.getOrPut(entry) { PaneOwner() }

    /** Lets go of every entry but [open]. */
    fun keepOnly(open: Any?) {
        (owners.keys - setOfNotNull(open)).forEach { owners.remove(it)?.viewModelStore?.clear() }
    }

    override fun onCleared() = keepOnly(null)
}

private class PaneOwner : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

/** Marks the row whose detail stands beside the list, for a screen reader too. [depot] = the one this row is in; null = any. */
@Composable
internal fun Modifier.openRow(id: Int, depot: String? = null): Modifier {
    val open = LocalOpenRow.current
    return if (open?.id == id && (depot == null || open.depot == depot)) background(openRowColor(MaterialTheme.colorScheme)).semantics { selected = true } else this
}

/** Paler than the container: a gain's green has to stay readable on it. */
internal fun openRowColor(scheme: ColorScheme): Color = scheme.secondaryContainer.copy(alpha = 0.5f).compositeOver(scheme.surface)
