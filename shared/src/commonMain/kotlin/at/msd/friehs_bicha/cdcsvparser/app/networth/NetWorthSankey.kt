package at.msd.friehs_bicha.cdcsvparser.app.networth

/**
 * What a Sankey node stands for (the view picks its colour from it): the
 * net-worth kinds, then the money-flow kinds. TOTAL is a hub: its bands take
 * the colour of the node they lead to.
 */
enum class SankeyKind {
    CRYPTO, STOCKS, CASH, OTHER_ASSETS, TOTAL, NET, LIABILITY, SHORTFALL,
    INCOME, BACK_IN, FROM_SAVINGS, SPEND, FEES, INVEST, SAVED, OTHER,
}

/**
 * One node. Net worth: [column] 0 = holdings, 1 = asset classes, 2 = the
 * assets total (and the shortfall), 3 = net worth + liabilities. Money flow:
 * 0 = sources, 1 = the money in, 2 = where it went.
 */
data class SankeyNode(
    val id: String,
    val label: String,
    val value: Double,
    val column: Int,
    val kind: SankeyKind,
)

data class SankeyLink(val from: String, val to: String, val value: Double)

data class SankeyModel(
    val nodes: List<SankeyNode>,
    val links: List<SankeyLink>,
    /** The base of every share shown on tap: the assets total (net worth), the money in (flows). */
    val assetsTotal: Double,
)

/** The raw figures behind the Sankey, gathered off the core (labels come from the screen). */
data class SankeyInputs(
    val cryptoValues: Map<String, Double>,
    val cashEur: Double,
    val stocks: List<Pair<String, Double>>,
    val otherAssets: List<Pair<String, Double>>,
    val liabilities: List<Pair<String, Double>>,
    /** Foreign cash without a cached rate, formatted ("120.00 USD"): not drawn, named under the chart. */
    val unratedCash: List<String> = emptyList(),
)

/** A node's place on the canvas (pixels). */
data class SankeyRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** A band between two nodes: its thickness and the centre line's two ends. */
data class SankeyBand(
    val link: SankeyLink,
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
    val thickness: Float,
)

data class SankeyLayout(val rects: Map<String, SankeyRect>, val bands: List<SankeyBand>)

/**
 * The net-worth composition as a Sankey: holdings → asset class → assets →
 * net worth + one node per liability. Pure (JVM-tested); the totals are the
 * core's snapshot figures, the per-coin split only apportions the crypto
 * part of them.
 */
object NetWorthSankey {

    /** Localized node labels. */
    data class Labels(
        val crypto: String,
        val stocks: String,
        val cash: String,
        val otherAssets: String,
        val assets: String,
        val netWorth: String,
        val shortfall: String,
        /** "Other (n)" for the folded small holdings of one class. */
        val other: (Int) -> String,
    )

    /** Holdings below this share of the assets fold into one "Other" node per class. */
    const val MIN_SHARE = 0.02

    /**
     * @param trackedAssetsEur the core's tracked assets (crypto + the securities held as wallets + the EUR cash)
     * @param cashEur the cash on the exchange and at the bank (part of [trackedAssetsEur]; negative = overdrawn)
     * @param cryptoValues per-coin EUR values, only their proportions count
     * @param stocks (label, EUR value) per security wallet - part of [trackedAssetsEur]
     * @param otherAssets (label, EUR value) per declared non-financial asset
     * @param liabilities (label, current EUR balance) per loan
     * @return null when there is nothing to draw
     */
    fun build(
        trackedAssetsEur: Double,
        cashEur: Double,
        cryptoValues: Map<String, Double>,
        stocks: List<Pair<String, Double>>,
        otherAssets: List<Pair<String, Double>>,
        liabilities: List<Pair<String, Double>>,
        labels: Labels,
    ): SankeyModel? {
        val cash = cashEur.coerceAtLeast(0.0)
        val stockList = positive(stocks)
        val stocksTotal = stockList.sumOf { it.second }
        val coinSum = cryptoValues.values.filter { it > 0.0 }.sum()
        // Crypto is what the core's total holds beyond the cash and the
        // securities. Without any coin it is zero: a cent of difference
        // between the core's and the cache's security prices must not
        // become a crypto node.
        val cryptoTotal = if (coinSum > 0.0) (trackedAssetsEur - cashEur - stocksTotal).coerceAtLeast(0.0) else 0.0
        val coins = if (coinSum > 0.0) {
            cryptoValues.filterValues { it > 0.0 }.map { (sym, v) -> sym to v / coinSum * cryptoTotal }
        } else {
            emptyList()
        }
        data class Group(val kind: SankeyKind, val label: String, val holdings: List<Pair<String, Double>>, val total: Double)
        val groups = listOf(
            Group(SankeyKind.CRYPTO, labels.crypto, coins, cryptoTotal),
            Group(SankeyKind.STOCKS, labels.stocks, stockList, stocksTotal),
            Group(SankeyKind.CASH, labels.cash, emptyList(), cash),
            Group(SankeyKind.OTHER_ASSETS, labels.otherAssets, positive(otherAssets), positive(otherAssets).sumOf { it.second }),
        ).filter { it.total > 0.0 }
        val assetsTotal = groups.sumOf { it.total }
        // An overdrawn account is inside the core's total, with its sign: a debt, not less of a coin.
        val loans = positive(liabilities) + positive(listOf(labels.cash to -cashEur))
        val loanTotal = loans.sumOf { it.second }
        if (assetsTotal <= 0.0 && loanTotal <= 0.0) return null

        val nodes = mutableListOf<SankeyNode>()
        val links = mutableListOf<SankeyLink>()
        for (g in groups) {
            val classId = "class:${g.kind}"
            nodes += SankeyNode(classId, g.label, g.total, 1, g.kind)
            val (big, small) = g.holdings.partition { it.second >= assetsTotal * MIN_SHARE }
            val shown = if (small.size >= 2) {
                big.sortedByDescending { it.second } + (labels.other(small.size) to small.sumOf { it.second })
            } else {
                (big + small).sortedByDescending { it.second }
            }
            shown.forEachIndexed { i, (label, value) ->
                val id = "holding:${g.kind}:$i"
                nodes += SankeyNode(id, label, value, 0, g.kind)
                links += SankeyLink(id, classId, value)
            }
        }
        val totalId = "total"
        if (assetsTotal > 0.0) {
            nodes += SankeyNode(totalId, labels.assets, assetsTotal, 2, SankeyKind.TOTAL)
            for (g in groups) links += SankeyLink("class:${g.kind}", totalId, g.total)
        }
        val net = assetsTotal - loanTotal
        val shortfall = (-net).coerceAtLeast(0.0)
        if (shortfall > 0.0) nodes += SankeyNode("shortfall", labels.shortfall, shortfall, 2, SankeyKind.SHORTFALL)
        if (net > 0.0) {
            nodes += SankeyNode("net", labels.netWorth, net, 3, SankeyKind.NET)
            links += SankeyLink(totalId, "net", net)
        }
        loans.forEachIndexed { i, (label, balance) ->
            val id = "loan:$i"
            nodes += SankeyNode(id, label, balance, 3, SankeyKind.LIABILITY)
            // Each loan is covered by the assets first, the shortfall fills the rest.
            val covered = if (loanTotal > 0.0) balance * (assetsTotal.coerceAtMost(loanTotal) / loanTotal) else 0.0
            if (covered > 0.0) links += SankeyLink(totalId, id, covered)
            if (balance - covered > 0.0) links += SankeyLink("shortfall", id, balance - covered)
        }
        return SankeyModel(nodes, links, assetsTotal)
    }

    private fun positive(entries: List<Pair<String, Double>>) = entries.filter { it.second > 0.0 }

    /**
     * Places the nodes in [columns] columns of [width] × [height] px: every
     * column shares one value→px scale (so a band is as thick at both ends
     * and the bands fill the node they lead into), nodes stack top-down with
     * [gap] px between them. Column 0 starts at the top of the node it flows
     * into, [holdingGap] px apart, or below the parts of the node before it:
     * the gaps make it taller than what it flows into, never thinner.
     */
    fun layout(
        model: SankeyModel,
        width: Float,
        height: Float,
        nodeWidth: Float,
        gap: Float,
        holdingGap: Float = 2f,
        columns: Int = 4,
    ): SankeyLayout {
        val byColumn = model.nodes.groupBy { it.column }
        val holdingLinks = model.links.filter { link -> model.nodes.first { it.id == link.from }.column == 0 }
        val scale = ((1 until columns).mapNotNull { col ->
            val nodes = byColumn[col].orEmpty()
            scaleFor(nodes.sumOf { it.value }, height - gap * (nodes.size - 1))
        } + holdingScales(byColumn[1].orEmpty(), holdingLinks, height, gap, holdingGap))
            .minOrNull() ?: return SankeyLayout(emptyMap(), emptyList())
        val step = (width - nodeWidth) / (columns - 1)
        val rects = LinkedHashMap<String, SankeyRect>()
        for (col in 1 until columns) {
            var y = 0f
            for (n in byColumn[col].orEmpty()) {
                val h = (n.value * scale).toFloat()
                rects[n.id] = SankeyRect(col * step, y, col * step + nodeWidth, y + h)
                y += h + gap
            }
        }
        var nextY = 0f
        for (link in holdingLinks) {
            val y = maxOf(nextY, rects[link.to]?.top ?: continue)
            val h = (link.value * scale).toFloat()
            rects[link.from] = SankeyRect(0f, y, nodeWidth, y + h)
            nextY = y + h + holdingGap
        }
        val outOffset = HashMap<String, Float>()
        val inOffset = HashMap<String, Float>()
        val bands = model.links.mapNotNull { link ->
            val a = rects[link.from] ?: return@mapNotNull null
            val b = rects[link.to] ?: return@mapNotNull null
            val t = (link.value * scale).toFloat()
            val y0 = a.top + (outOffset[link.from] ?: 0f) + t / 2f
            val y1 = b.top + (inOffset[link.to] ?: 0f) + t / 2f
            outOffset[link.from] = (outOffset[link.from] ?: 0f) + t
            inOffset[link.to] = (inOffset[link.to] ?: 0f) + t
            SankeyBand(link, a.right, y0, b.left, y1, t)
        }
        return SankeyLayout(rects, bands)
    }

    /** The scale at which [sum] fills [room] px; null = nothing to place. */
    private fun scaleFor(sum: Double, room: Float): Float? = if (sum <= 0.0) null else (room.coerceAtLeast(1f) / sum).toFloat()

    /**
     * The scales at which column 0 ends inside [height]. Its lowest part ends
     * where a run of touching parts does, and such a run starts at the top of
     * one of [targets]: one scale per possible start.
     */
    private fun holdingScales(targets: List<SankeyNode>, links: List<SankeyLink>, height: Float, gap: Float, holdingGap: Float): List<Float> =
        targets.indices.mapNotNull { i ->
            val above = targets.take(i)
            val run = links.filter { link -> above.none { it.id == link.to } }
            if (run.isEmpty()) null
            else scaleFor(above.sumOf { it.value } + run.sumOf { it.value }, height - gap * i - holdingGap * (run.size - 1))
        }

    /**
     * The band under a tap, if any. The bands are cubic curves with both
     * control points at the horizontal middle, so x runs linearly with the
     * curve parameter and y follows the smoothstep between the two ends.
     */
    fun bandAt(bands: List<SankeyBand>, x: Float, y: Float): SankeyBand? = bands.firstOrNull { b ->
        if (x < b.x0 || x > b.x1 || b.x1 <= b.x0) return@firstOrNull false
        val t = (x - b.x0) / (b.x1 - b.x0)
        val cy = b.y0 + (b.y1 - b.y0) * (3 * t * t - 2 * t * t * t)
        kotlin.math.abs(y - cy) <= maxOf(b.thickness / 2f, 6f)
    }
}
