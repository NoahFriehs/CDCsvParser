package at.msd.friehs_bicha.cdcsvparser.widget

import at.msd.friehs_bicha.cdcsvparser.app.DeltaBasis
import at.msd.friehs_bicha.cdcsvparser.app.SummaryDelta
import at.msd.friehs_bicha.cdcsvparser.ui.platform.HomeWidgets
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

/**
 * What the home-screen widget shows: the Overview hero's figures as they
 * were when the app (or the background price pass) last valued them. The
 * widget never touches the core or the network - it renders this file.
 * No Android imports on purpose (JVM-tested).
 *
 * @property headlineEur the hero headline (net worth, or the tracked
 *   figure while the sheet is empty - [isNetWorth] says which)
 * @property deltaEur the hero chip's change in EUR; null = no honest delta
 * @property deltaPercent the chip's percent; null = undefined
 * @property spark the tracked value per day, oldest first (at most 30)
 * @property writtenAtMs when the figures were valued (wall clock)
 * @property currency the display currency code at write time
 * @property perEur units of [currency] per EUR at write time
 */
@Serializable
data class WidgetSnapshot(
    val headlineEur: Double,
    val isNetWorth: Boolean,
    val deltaEur: Double? = null,
    val deltaPercent: Double? = null,
    val basis30d: Boolean = false,
    val spark: List<Double> = emptyList(),
    val writtenAtMs: Long,
    val currency: String = "EUR",
    val perEur: Double = 1.0,
) {
    /** Older than a day: the widget shows the time as a warning. */
    fun isStale(nowMs: Long): Boolean = nowMs - writtenAtMs > STALE_MS

    /** Same figures as [other], whenever each was written. */
    fun sameFigures(other: WidgetSnapshot?): Boolean =
        other != null && copy(writtenAtMs = 0L) == other.copy(writtenAtMs = 0L)

    /** The headline in the display currency, masked in privacy mode (the hero's rule). */
    fun headlineText(privacy: Boolean, locale: Locale): String =
        if (privacy) Privacy.MASK else amountText(headlineEur, locale)

    /**
     * The chip's visible text, the hero chip's form: arrow, percent,
     * amount, basis label; "– <basis>" without a delta. Privacy mode drops
     * the amount and keeps the percent (the app masks only the amount).
     */
    fun deltaText(basisLabel: String, privacy: Boolean, locale: Locale): String {
        val delta = deltaEur ?: return "– $basisLabel"
        val arrow = when {
            delta > 0.0 -> "▲"
            delta < 0.0 -> "▼"
            else -> "→"
        }
        return buildList {
            add(arrow)
            deltaPercent?.let { add(String.format(locale, "%.1f", abs(it)) + " %") }
            if (!privacy) add(amountText(abs(delta), locale))
            add(basisLabel)
        }.joinToString(" ")
    }

    private fun amountText(eur: Double, locale: Locale): String {
        var shown = eur * perEur
        if (abs(shown) < 0.005) shown = 0.0
        val df = DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(locale))
        return df.format(shown) + " " + DisplayCurrency.symbolOf(currency)
    }

    companion object {
        const val FILE_NAME = "widget.json"
        const val SPARK_DAYS = HomeWidgets.SPARK_DAYS
        const val STALE_MS = 24 * 60 * 60 * 1000L

        private val json = Json { ignoreUnknownKeys = true }

        /** The snapshot of one hero state, with the display currency and rate in force now. */
        fun of(
            summary: SummaryDelta,
            spark: List<Double>,
            nowMs: Long,
            currency: String,
            perEur: Double,
        ): WidgetSnapshot = WidgetSnapshot(
            headlineEur = summary.headlineEur,
            isNetWorth = summary.isNetWorth,
            deltaEur = summary.deltaEur,
            deltaPercent = summary.deltaPercent,
            basis30d = summary.basis == DeltaBasis.THIRTY_DAYS,
            spark = spark.takeLast(SPARK_DAYS),
            writtenAtMs = nowMs,
            currency = currency,
            perEur = perEur,
        )

        fun encode(snapshot: WidgetSnapshot): String = json.encodeToString(serializer(), snapshot)

        /** null = no or unreadable file (the widget then shows its empty state). */
        fun decode(text: String): WidgetSnapshot? =
            runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
                ?.takeIf { it.headlineEur.isFinite() && it.perEur > 0.0 }
    }
}
