package at.msd.friehs_bicha.cdcsvparser.core

/**
 * The two unpriced chart series of the C++ core, posted next to the card
 * map on every C++-path post. Single source of truth for the parse-screen
 * chart panel: a recreated screen refills its panel from the replayed
 * post, exactly like the cards.
 *
 * @property daily  daily accounting series: "series;YYYY-MM-DD;value"
 *                  lines (series = spent|value|pl|bonus), oldest first;
 *                  value/pl/bonus are EUR at the CURRENT prices and the
 *                  last point of each equals the matching card total.
 * @property wallet per-wallet series (historical chart pricing):
 *                  "CURRENCY;YYYY-MM-DD;runningBalance;runningBonus" token
 *                  lines, unpriced - the chart code values each point at
 *                  the prices valid at its time.
 */
data class ChartSeries(
    val daily: List<String>,
    val wallet: List<String>,
    /** The core's zero-cost coin movements (`TransferCost` prices them). */
    val uncosted: List<String> = emptyList(),
    /**
     * The net-worth line's core inputs, on the same post so they can never
     * lag the model: the bank accounts' end-of-day balances (`BD;…`) and
     * the net-worth snapshot lines (`NW`, `GP`, `SV`).
     */
    val netWorth: Pair<List<String>, List<String>> = emptyList<String>() to emptyList(),
    /** The card + bank spending per day ("DAY;YYYY-MM-DD;eur"); empty without a card or bank account. */
    val spending: List<String> = emptyList(),
)
