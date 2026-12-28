package at.msd.friehs_bicha.cdcsvparser.app

/**
 * The core's look-through (`coreQuery("LOOKTHROUGH;<dimension>;<FC lines>")`)
 * parsed thin, and the manual fund split (sheet kind FS) the editor writes.
 * Pure (JVM-tested); the aggregation is the core's.
 */
object LookThroughLines {

    enum class Dimension { REGION, COUNTRY, SECTOR, HOLDING }

    /** Where a security's split came from. */
    enum class Source { MANUAL, FETCHED, NONE, DIRECT }

    data class Slice(val key: String, val eur: Double, val percent: Double)

    data class Position(val isin: String, val eur: Double, val source: Source)

    /**
     * [scaled] = isin -> its published weights' sum (percent) when the core
     * scaled them down to 100; [unpriced] = held currencies without a price,
     * in no slice and not in [totalEur].
     */
    data class Data(
        val slices: List<Slice>,
        val positions: List<Position>,
        val totalEur: Double,
        val scaled: Map<String, Double> = emptyMap(),
        val unpriced: List<String> = emptyList(),
    )

    /** The dimensions a manual split may set (holdings come only from the issuer). */
    val SPLIT_DIMENSIONS = listOf(Dimension.COUNTRY, Dimension.REGION, Dimension.SECTOR)

    /** The core's region keys, in display order. */
    /** The core's key for what a split leaves open. */
    private const val OTHER = "OTHER"

    /** The GICS sectors, as the fund providers' lists name them. */
    private val SECTORS = listOf(
        "Communication Services", "Consumer Discretionary", "Consumer Staples", "Energy", "Financials", "Health Care",
        "Industrials", "Information Technology", "Materials", "Real Estate", "Utilities", OTHER,
    )

    val REGIONS = listOf("NORTH_AMERICA", "EUROPE", "JAPAN", "ASIA_PACIFIC", "LATIN_AMERICA", "MIDDLE_EAST_AFRICA")

    fun parse(lines: List<String>): Data {
        val slices = mutableListOf<Slice>()
        val positions = mutableListOf<Position>()
        var total = 0.0
        val scaled = LinkedHashMap<String, Double>()
        val unpriced = mutableListOf<String>()
        for (line in lines) {
            val f = line.split(';')
            when (f[0]) {
                "LT" -> if (f.size == 4) {
                    slices += Slice(f[1], f[2].toDoubleOrNull() ?: continue, f[3].toDoubleOrNull() ?: continue)
                }
                "LF" -> if (f.size == 4) {
                    val source = Source.entries.firstOrNull { it.name == f[3] } ?: continue
                    positions += Position(f[1], f[2].toDoubleOrNull() ?: continue, source)
                }
                "LS" -> if (f.size == 3) scaled[f[1]] = f[2].toDoubleOrNull() ?: continue
                "LU" -> if (f.size == 2 && f[1].isNotEmpty()) unpriced += f[1]
                "LTOT" -> total = f.getOrNull(1)?.toDoubleOrNull() ?: total
            }
        }
        return Data(slices, positions.sortedByDescending { it.eur }, total, scaled, unpriced)
    }

    /** The sheet id of [isin]'s split in [dimension] (one per pair). */
    fun splitId(isin: String, dimension: Dimension): String = "$isin-${dimension.name}"

    fun splitLine(isin: String, dimension: Dimension, weights: List<Pair<String, Double>>): String =
        "FS;${splitId(isin, dimension)};$isin;${dimension.name};" +
            weights.joinToString("|") { (k, v) -> k + "=" + LiabilityLine.formatDecimal(v) }

    /** The manual splits on the sheet: (isin, dimension) -> weights in input order. */
    fun splits(lines: List<String>): Map<Pair<String, Dimension>, List<Pair<String, Double>>> =
        lines.mapNotNull { line ->
            val f = line.split(';')
            if (f.size != 5 || f[0] != "FS") return@mapNotNull null
            val dim = Dimension.entries.firstOrNull { it.name == f[3] } ?: return@mapNotNull null
            val weights = f[4].split('|').mapNotNull { pair ->
                val eq = pair.indexOf('=')
                if (eq <= 0) null else pair.substring(eq + 1).toDoubleOrNull()?.let { pair.substring(0, eq) to it }
            }
            (f[2] to dim) to weights
        }.toMap()

    /**
     * The editor's text ("US 60, DE 40" or "US=60; DE=40") as weights; null
     * = unreadable, a key twice, a share <= 0 or a sum above 100. Country
     * keys are upper-cased (ISO codes); region names map to the core's keys,
     * also the ones the app shows ([regionNames]: name -> key); a sector is
     * written like the fetched ones, or it would be a slice of its own.
     */
    fun parseSplit(text: String, dimension: Dimension, regionNames: Map<String, String> = emptyMap()): List<Pair<String, Double>>? {
        // A comma followed by a digit is a decimal comma ("65,5"), not a separator.
        val parts = text.split(Regex(",(?!\\d)|;|\n")).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        val out = LinkedHashMap<String, Double>()
        for (part in parts) {
            val m = Regex("""^(.+?)\s*[=:\s]\s*(\d+(?:[.,]\d+)?)\s*%?$""").find(part) ?: return null
            val value = m.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return null
            if (!(value > 0.0)) return null
            val raw = m.groupValues[1].trim().replace('|', '/').replace('=', '-')
            val key = when (dimension) {
                Dimension.COUNTRY -> raw.uppercase().takeIf { it.length == 2 && it.all(Char::isLetter) } ?: return null
                Dimension.REGION -> regionNames.entries.firstOrNull { it.key.equals(raw, ignoreCase = true) }?.value
                    ?: raw.uppercase().replace(' ', '_').takeIf { it in REGIONS || it == OTHER } ?: return null
                Dimension.SECTOR -> SECTORS.firstOrNull { it.equals(raw, ignoreCase = true) } ?: raw
                else -> raw
            }
            if (out.keys.any { it.equals(key, ignoreCase = true) }) return null
            out[key] = value
        }
        if (out.values.sum() > 100.0 + 1e-6) return null
        return out.toList()
    }

    /** What the split editor stores: every dimension with a text, or the first one it cannot read ([invalid]). */
    class SplitsToSave(val splits: List<Pair<Dimension, List<Pair<String, Double>>>>, val invalid: Dimension? = null)

    /** [typed] = the texts the user changed, [shown] = the dimension in view with its [text]; [stored] = the ones with a split already. */
    fun splitsToSave(
        typed: Map<Dimension, String>,
        shown: Dimension,
        text: String,
        stored: Set<Dimension>,
        regionNames: Map<String, String>,
    ): SplitsToSave {
        val texts = typed.filter { (dim, t) -> t.isNotBlank() || dim in stored } + (shown to text)
        val splits = texts.map { (dim, t) -> dim to (parseSplit(t, dim, regionNames) ?: return SplitsToSave(emptyList(), dim)) }
        return SplitsToSave(splits)
    }

    /** The editor's text of existing weights. */
    fun splitText(weights: List<Pair<String, Double>>): String =
        weights.joinToString(", ") { (k, v) -> "$k " + LiabilityLine.formatDecimal(v) }
}
