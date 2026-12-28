package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.filter_manual
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_bank
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_bitpanda
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_blockpit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_card
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_cdc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_exchange
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_flatex
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_kraken
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_mapped
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_other
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_trade_republic
import at.msd.friehs_bicha.cdcsvparser.shared.resources.type_other
import org.jetbrains.compose.resources.StringResource

/**
 * Where a row came from, read off its hash prefix (the core tags every
 * non-exchange source); card rows are their own source. CDC and BlockPit
 * exports carry no tag, so they share [EXCHANGE]. [OTHER] = a core source
 * tag this app does not know: shown as such, never folded into another.
 */
enum class RowSource { CDC, BLOCKPIT, EXCHANGE, CARD, BANK, KRAKEN, BITPANDA, TRADE_REPUBLIC, FLATEX, MAPPED, MANUAL, OTHER }

/** The core's source tags (`RowSource.h`, `RowSourceTag`); a test keeps the two in step. */
internal val SOURCE_TAGS: Map<String, RowSource> = mapOf(
    "cdc" to RowSource.CDC,
    "blockpit" to RowSource.BLOCKPIT,
    "kraken" to RowSource.KRAKEN,
    "bitpanda" to RowSource.BITPANDA,
    "card" to RowSource.CARD,
    "curve" to RowSource.CARD,
    "tr" to RowSource.TRADE_REPUBLIC,
    "flatex" to RowSource.FLATEX,
    "mapped" to RowSource.MAPPED,
    "manual" to RowSource.MANUAL,
    "bank" to RowSource.BANK,
)

/**
 * A row's source: the core's tag ([source], set by its parser) when there is
 * one, else the hash prefix; a card row is a card row either way, except a
 * bank account's row (it rides the card ledger).
 */
fun rowSourceOf(hash: String?, isCard: Boolean, source: String = ""): RowSource = when {
    source == "bank" -> RowSource.BANK
    isCard -> RowSource.CARD
    source.isNotEmpty() -> SOURCE_TAGS[source] ?: RowSource.OTHER
    hash == null -> RowSource.EXCHANGE
    hash.startsWith("manual:") -> RowSource.MANUAL
    hash.startsWith("mp:") || hash.startsWith("mpd:") -> RowSource.MAPPED
    hash.startsWith("trs:") || hash.startsWith("trc:") -> RowSource.TRADE_REPUBLIC
    hash.startsWith("krl:") -> RowSource.KRAKEN
    hash.startsWith("bpa:") -> RowSource.BITPANDA
    hash.startsWith("flx:") -> RowSource.FLATEX
    else -> RowSource.EXCHANGE
}

/** The depot key of a row the core names no place for (a card or bank row, an older cloud copy): its source. */
fun depotKeyOf(source: RowSource): String =
    SOURCE_TAGS.entries.firstOrNull { it.value == source }?.key ?: source.name.lowercase()

/** The source a depot key stands for ("kraken", "exchange"); null = the key is the place's own name. */
fun sourceOfDepot(key: String): RowSource? =
    SOURCE_TAGS[key.substringBefore(':')] ?: RowSource.entries.firstOrNull { it.name.lowercase() == key }

internal val RowSource.labelRes: StringResource
    get() = when (this) {
        RowSource.CDC -> Res.string.source_cdc
        RowSource.BLOCKPIT -> Res.string.source_blockpit
        RowSource.EXCHANGE -> Res.string.source_exchange
        RowSource.CARD -> Res.string.source_card
        RowSource.BANK -> Res.string.source_bank
        RowSource.KRAKEN -> Res.string.source_kraken
        RowSource.BITPANDA -> Res.string.source_bitpanda
        RowSource.TRADE_REPUBLIC -> Res.string.source_trade_republic
        RowSource.FLATEX -> Res.string.source_flatex
        RowSource.MAPPED -> Res.string.source_mapped
        RowSource.MANUAL -> Res.string.filter_manual
        RowSource.OTHER -> Res.string.source_other
    }

/** The label of a core source tag ("tr", "mapped:<profile>", ...) read through [text]; else the text itself. */
internal inline fun sourceText(tag: String, text: (StringResource) -> String): String {
    val source = sourceOfDepot(tag) ?: return tag
    if (source == RowSource.MAPPED && tag.contains(':')) return tag.substringAfter(':')
    return text(source.labelRes)
}

/** The kind key of a row without a known kind (the "Other" entry of the type sheet). */
val OTHER_KIND: StringResource get() = Res.string.type_other

/** The row's key in the type sheet: its kind label, else [OTHER_KIND]. */
val TransactionRow.kindKey: StringResource get() = kindLabel ?: OTHER_KIND

/**
 * The Activity filter: each set is "any of" (empty = no restriction), the
 * sets and the [range] combine with "and"; [manualOnly] is the Manual chip. Pure: the view
 * model applies it, the sheets list the [options] the rows offer.
 */
data class ActivityFilter(
    val query: String = "",
    val assets: Set<String> = emptySet(),
    val kinds: Set<StringResource> = emptySet(),
    val depots: Set<String> = emptySet(),
    val manualOnly: Boolean = false,
    /** null = all days. */
    val range: ActivityRange? = null,
    val order: ActivityOrder = ActivityOrder.NEWEST,
) {
    fun matches(row: TransactionRow): Boolean {
        val q = query.trim().lowercase()
        return (q.isEmpty() || row.description.lowercase().contains(q) || row.currency.lowercase().contains(q) ||
            row.swappedFrom.lowercase().contains(q) || row.bought.lowercase().contains(q)) &&
            (assets.isEmpty() || row.currency in assets || row.swappedFrom in assets || row.bought in assets) &&
            (kinds.isEmpty() || row.kindKey in kinds) &&
            (depots.isEmpty() || row.depot in depots) &&
            (!manualOnly || row.source == RowSource.MANUAL) &&
            (range == null || row.day in range)
    }

    /** Any chip active (the search field aside). */
    val active: Boolean get() = assets.isNotEmpty() || kinds.isNotEmpty() || depots.isNotEmpty() || manualOnly || range != null

    /**
     * This filter without the values [options] no longer offer: a chip whose
     * last row was deleted would otherwise keep the list empty with no chip
     * left to clear it.
     */
    fun within(options: Options): ActivityFilter = copy(
        assets = assets.filterTo(LinkedHashSet()) { it in options.assets },
        kinds = kinds.filterTo(LinkedHashSet()) { it in options.kinds },
        depots = depots.filterTo(LinkedHashSet()) { it in options.depots },
        manualOnly = manualOnly && options.hasManual,
    )

    /** What the sheets offer: only values that occur in [rows], in first-seen order. */
    data class Options(val assets: List<String>, val kinds: List<StringResource>, val depots: List<String>, val hasManual: Boolean)

    companion object {
        fun options(rows: List<TransactionRow>): Options = Options(
            assets = rows.flatMap { listOf(it.currency, it.bought) }.filter { it.isNotEmpty() }.distinct(),
            kinds = rows.map { it.kindKey }.distinct().sortedBy { if (it == OTHER_KIND) 1 else 0 },
            // The places with the most rows first.
            depots = rows.groupingBy { it.depot }.eachCount().entries.sortedByDescending { it.value }.map { it.key },
            hasManual = rows.any { it.source == RowSource.MANUAL },
        )
    }
}
