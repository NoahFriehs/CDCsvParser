package at.msd.friehs_bicha.cdcsvparser.widget

import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import android.content.Context
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.ui.activity.StartingActivity
import at.msd.friehs_bicha.cdcsvparser.ui.compose.DarkColors
import at.msd.friehs_bicha.cdcsvparser.ui.compose.LightColors
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.util.blockingText
import java.text.DateFormat
import java.time.ZoneId
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The home-screen "this month" widget: the month's spending, the budgets'
 * bar and the tightest budgets, the saving so far. Renders
 * [MonthWidgetStore]'s snapshot only - no core, no network. Tap opens the app.
 */
class MonthWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val first = load(context)
        provideContent {
            // A live session only recomposes on update: reload on every store change.
            val version by MonthWidgetStore.version.collectAsState()
            // The version rides along: equal figures must still redraw (language, time, "old" mark).
            var shown by remember { mutableStateOf(version to first) }
            LaunchedEffect(version) { shown = version to load(context) }
            GlanceTheme(colors = WidgetColors) {
                val (drawn, data) = shown
                key(drawn) { MonthContent(data.first, data.second) }
            }
        }
    }

    /** The snapshot and the privacy setting, read off the main thread. */
    private suspend fun load(context: Context): Pair<MonthSnapshot?, Boolean> = withContext(Dispatchers.IO) {
        MonthWidgetStore.read(context) to UiPrefs.privacyMode
    }

    private companion object {
        val WidgetColors = ColorProviders(light = LightColors, dark = DarkColors)
    }
}

class MonthWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonthWidget()
}

private val Positive = ColorProvider(day = Color(0xFF1B7F3B), night = Color(0xFF7DD48A))
private val Negative = ColorProvider(day = Color(0xFFBA1A1A), night = Color(0xFFF2B8B5))

@Composable
private fun MonthContent(snapshot: MonthSnapshot?, privacy: Boolean) {
    val context = LocalContext.current
    val size = LocalSize.current
    val onCard = GlanceTheme.colors.onPrimaryContainer
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.primaryContainer)
            .cornerRadius(16.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clickable(actionStartActivity<StartingActivity>()),
    ) {
        if (snapshot == null) {
            Text(
                text = context.getString(if (LocalData.keeps) R.string.month_widget_empty else R.string.widget_no_data_kept),
                style = TextStyle(color = onCard, fontSize = 13.sp),
            )
            return@Column
        }
        val locale = context.resources.configuration.locales[0]
        val now = System.currentTimeMillis()
        val stale = snapshot.isStale(now, ZoneId.systemDefault())
        val time = DateUtils.formatSameDayTime(snapshot.writtenAtMs, now, DateFormat.SHORT, DateFormat.SHORT)
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Text(
                text = context.getString(R.string.month_widget_title),
                style = TextStyle(color = onCard, fontSize = 12.sp),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
            Text(
                text = time.toString(),
                style = TextStyle(color = if (stale) GlanceTheme.colors.error else onCard, fontSize = 11.sp),
                maxLines = 1,
            )
        }
        Text(
            text = context.getString(R.string.month_widget_spent, snapshot.amountText(snapshot.spentEur, privacy, locale)),
            style = TextStyle(color = onCard, fontSize = 18.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        val share = snapshot.budgetShare
        if (share != null && size.height >= 90.dp) {
            Spacer(GlanceModifier.height(4.dp))
            LinearProgressIndicator(
                progress = share.coerceIn(0.0, 1.0).toFloat(),
                color = if (share >= 1.0) GlanceTheme.colors.error else GlanceTheme.colors.primary,
                backgroundColor = GlanceTheme.colors.surfaceVariant,
                modifier = GlanceModifier.fillMaxWidth(),
            )
            Text(
                text = context.getString(
                    R.string.month_widget_budgets,
                    snapshot.amountText(snapshot.budgetSpentEur, privacy, locale),
                    snapshot.amountText(snapshot.budgetLimitEur ?: 0.0, privacy, locale),
                    (share * 100).toInt(),
                ),
                style = TextStyle(color = onCard, fontSize = 11.sp),
                maxLines = 1,
            )
        }
        // Each further line needs about 16 dp: the tight budgets only on a tall widget.
        val tightRows = ((size.height.value - 120f) / 16f).toInt().coerceIn(0, snapshot.tight.size)
        snapshot.tight.take(tightRows).forEach { t ->
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                Text(
                    text = blockingText(categoryLabelRes(t.category)),
                    style = TextStyle(color = onCard, fontSize = 12.sp),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
                Text(
                    text = context.getString(
                        if (t.leftEur < 0) R.string.month_widget_over else R.string.month_widget_left,
                        snapshot.amountText(abs(t.leftEur), privacy, locale),
                    ),
                    style = TextStyle(color = if (t.leftEur < 0) Negative else onCard, fontSize = 12.sp),
                    maxLines = 1,
                )
            }
        }
        val saved = snapshot.savedEur
        if (saved != null && size.height >= 110.dp) {
            Text(
                text = context.getString(R.string.month_widget_saved, snapshot.amountText(saved, privacy, locale)),
                style = TextStyle(color = if (privacy) onCard else if (saved < 0) Negative else Positive, fontSize = 12.sp),
                maxLines = 1,
            )
        }
    }
}
