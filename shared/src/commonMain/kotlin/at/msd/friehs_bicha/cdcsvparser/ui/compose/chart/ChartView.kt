package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import kotlinx.datetime.LocalDate

/** What the main chart shows besides its interval, part and comparison: kept as one text, so it survives a restart. */
internal data class ChartView(
    val series: ChartSeries = ChartSeries.VALUE,
    val all: Boolean = false,
    val visible: Set<ChartSeries> = ChartSeries.entries.toSet(),
    val cumulative: Boolean = false,
    val range: ChartRange = ChartRange.ALL,
    val custom: Pair<LocalDate, LocalDate>? = null,
) {
    fun toText(): String = listOf(
        series.name, all, visible.joinToString(",") { it.name }, cumulative, range.name, custom?.first ?: "", custom?.second ?: "",
    ).joinToString(";")

    companion object {
        /** [text] as [toText] wrote it; a part this build does not know falls back to its default. */
        fun parse(text: String): ChartView {
            val f = text.split(';')
            if (f.size != 7) return ChartView()
            fun series(name: String) = ChartSeries.entries.firstOrNull { it.name == name }
            fun day(s: String) = runCatching { LocalDate.parse(s) }.getOrNull()
            val default = ChartView()
            val from = day(f[5])
            val to = day(f[6])
            return ChartView(
                series = series(f[0]) ?: default.series,
                all = f[1] == "true",
                visible = f[2].split(',').mapNotNull(::series).toSet().ifEmpty { default.visible },
                cumulative = f[3] == "true",
                range = ChartRange.entries.firstOrNull { it.name == f[4] } ?: default.range,
                custom = if (from != null && to != null && from <= to) from to to else null,
            )
        }
    }
}
