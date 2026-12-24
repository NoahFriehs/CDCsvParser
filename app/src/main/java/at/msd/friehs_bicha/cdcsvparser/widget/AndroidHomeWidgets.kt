package at.msd.friehs_bicha.cdcsvparser.widget

import android.content.Context
import at.msd.friehs_bicha.cdcsvparser.app.SummaryDelta
import at.msd.friehs_bicha.cdcsvparser.ui.platform.HomeWidgets

/** [HomeWidgets] = the net-worth and the month widget. */
class AndroidHomeWidgets(private val context: Context) : HomeWidgets {
    override fun heroChanged(summary: SummaryDelta, spark: List<Double>) =
        WidgetStore.writeFromHero(context, summary, spark)

    override fun monthChanged() = MonthWidgetStore.refreshSoon(context)

    override fun modelEmptied() {
        WidgetStore.resetSoon(context)
        MonthWidgetStore.resetSoon(context)
    }

    override suspend fun redraw() {
        WidgetStore.redraw(context)
        MonthWidgetStore.redraw(context)
    }
}
