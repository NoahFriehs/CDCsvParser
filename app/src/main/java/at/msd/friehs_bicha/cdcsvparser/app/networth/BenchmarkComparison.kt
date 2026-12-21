package at.msd.friehs_bicha.cdcsvparser.app.networth

import kotlinx.datetime.LocalDate

/**
 * The returns block's benchmark comparison: [benchmark] = the same money's
 * TWR / IRR in the benchmark (the core's public-market equivalent).
 * [from] = null when it covers the whole returns window; otherwise the
 * benchmark's first close came later and both sides cover only the shared
 * window from that day - [you] then holds the portfolio's own metrics over
 * it (the full-window ones above would not compare like with like).
 */
data class BenchmarkComparison(
    val benchmark: ReturnsMetrics,
    val from: LocalDate? = null,
    val you: ReturnsMetrics? = null,
) {
    companion object {
        /**
         * The comparison for [lines] (the returns series with the benchmark
         * column) whose full-window metrics are [full]. [metrics] runs the
         * core metric on a series (null = the core is busy).
         */
        suspend fun of(
            lines: List<String>,
            full: ReturnsMetrics,
            metrics: suspend (List<String>) -> List<String>?,
        ): BenchmarkComparison? {
            full.benchmark?.let { return BenchmarkComparison(it) }
            // The core compares only from a first day with a close (it never
            // back-fills one): start both sides at the benchmark's first close.
            val start = lines.indexOfFirst { benchmarkClose(it) != null }
            if (start < 0 || lines.size - start < 2) return null
            val shared = lines.subList(start, lines.size)
            val metric = metrics(shared)?.let { ReturnsMetrics.fromLines(it) } ?: return null
            val benchmark = metric.benchmark ?: return null
            val from = LocalDate.parse(shared.first().split(';')[1])
            return BenchmarkComparison(benchmark, from, metric.copy(benchmark = null))
        }

        /** The `R;<day>;<V>;<CF>;<B>` line's close; null for "-" or no column. */
        private fun benchmarkClose(line: String): Double? =
            line.split(';').getOrNull(4)?.toDoubleOrNull()?.takeIf { it > 0.0 }
    }
}
