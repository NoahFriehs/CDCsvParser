package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.GoalMetric

/** The (en+de) string resource of a metric token - the display channel of the core vocabulary. */
fun goalMetricLabelRes(metric: GoalMetric): Int =
    when (metric) {
        GoalMetric.NetWorth -> R.string.goal_metric_net_worth
        GoalMetric.Assets -> R.string.goal_metric_assets
    }
