package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ParentDataModifierNode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pcSettings

/** From this width on cards stand beside each other. */
private val TWO_FROM = 900.dp
private val THREE_FROM = 1500.dp

/** How many columns of cards [width] holds. */
internal fun cardColumnCount(width: Dp): Int = when {
    width >= THREE_FROM -> 3
    width >= TWO_FROM -> 2
    else -> 1
}

/**
 * The cards of a page [spacing] apart ([between] columns): one below the other on a phone; in a
 * wide PC window the ones marked [pageCard] that follow each other fill
 * columns. Everything else (titles, switches, notes) keeps the full width, and so
 * does a card that stands alone.
 */
@Composable
internal fun CardColumns(modifier: Modifier = Modifier, spacing: Dp = 12.dp, between: Dp = spacing, content: @Composable () -> Unit) {
    if (pcSettings == null) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing)) { content() }
        return
    }
    val runs = remember { HashMap<Int, IntArray>() }
    Layout(content, modifier) { measurables, constraints ->
        val width = constraints.maxWidth
        val gap = spacing.roundToPx()
        val side = between.roundToPx()
        val columns = cardColumnCount(width.toDp())
        val placed = ArrayList<Triple<Placeable, Int, Int>>(measurables.size)
        var y = 0
        fun below(height: Int) = if (y > 0 && height > 0) y + gap else y
        var i = 0
        while (i < measurables.size) {
            var end = i
            while (end < measurables.size && measurables[end].parentData === PageCard) end++
            val count = minOf(columns, end - i)
            if (count <= 1) {
                val item = measurables[i++].measure(Constraints(maxWidth = width))
                val top = below(item.height)
                placed += Triple(item, 0, top)
                y = top + item.height
                continue
            }
            val cardWidth = (width - side * (count - 1)) / count
            val cards = (i until end).map { measurables[it].measure(Constraints(minWidth = cardWidth, maxWidth = cardWidth)) }
            val heights = cards.map { it.height }
            val at = keptColumns(runs[i], heights, count, gap).also { runs[i] = it }
            val top = if (y > 0) y + gap else 0
            val bottoms = IntArray(count) { top }
            cards.forEachIndexed { n, card ->
                val c = at[n]
                placed += Triple(card, c * (cardWidth + side), bottoms[c])
                if (card.height > 0) bottoms[c] += card.height + gap
            }
            y = maxOf(y, bottoms.max() - gap)
            i = end
        }
        layout(width, y.coerceAtLeast(constraints.minHeight)) { placed.forEach { (item, x, top) -> item.place(x, top) } }
    }
}

/** Tells [content] whether it stands in a PC window wide enough for cards beside each other. */
@Composable
internal fun WideOrNot(content: @Composable (wide: Boolean) -> Unit) {
    if (pcSettings == null) content(false) else BoxWithConstraints { content(cardColumnCount(maxWidth) > 1) }
}

/** Each card's column: always the one that ends first, so the first cards stay at the top. */
internal fun cardColumnsOf(heights: List<Int>, columns: Int, gap: Int): IntArray {
    val bottoms = IntArray(columns)
    return IntArray(heights.size) { i ->
        val c = bottoms.indices.minBy { bottoms[it] }
        bottoms[c] += heights[i] + if (heights[i] > 0) gap else 0
        c
    }
}

/**
 * The columns the cards had ([before]) as long as they still do: a card that a
 * click opens must not send the others across the page. Only another set of
 * cards, another width or a page a third longer than needed sorts them anew.
 */
internal fun keptColumns(before: IntArray?, heights: List<Int>, columns: Int, gap: Int): IntArray {
    val best = cardColumnsOf(heights, columns, gap)
    if (before == null || before.size != heights.size || (before.maxOrNull() ?: 0) != columns - 1) return best
    fun length(at: IntArray) = IntArray(columns).also { sums -> heights.forEachIndexed { i, h -> sums[at[i]] += h + gap } }.max()
    return if (length(before) * 3 > length(best) * 4) best else before
}

private object PageCard

/** Marks a direct child of [CardColumns] as a card that may stand beside others. */
internal fun Modifier.pageCard(): Modifier = this then PageCardElement

private data object PageCardElement : ModifierNodeElement<PageCardNode>() {
    override fun create() = PageCardNode()
    override fun update(node: PageCardNode) = Unit
}

private class PageCardNode : Modifier.Node(), ParentDataModifierNode {
    override fun Density.modifyParentData(parentData: Any?): Any = PageCard
}
