package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.app.GoalMetric
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goal_metric_assets
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goal_metric_net_worth
import org.jetbrains.compose.resources.StringResource

/** The (en+de) string resource of a metric token - the display channel of the core vocabulary. */
fun goalMetricLabelRes(metric: GoalMetric): StringResource =
    when (metric) {
        GoalMetric.NetWorth -> Res.string.goal_metric_net_worth
        GoalMetric.Assets -> Res.string.goal_metric_assets
    }
