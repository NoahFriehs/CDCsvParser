package at.msd.friehs_bicha.cdcsvparser.widget

import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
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
import androidx.core.graphics.createBitmap
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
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
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_tracked
import at.msd.friehs_bicha.cdcsvparser.shared.resources.summary_delta_basis_30d
import at.msd.friehs_bicha.cdcsvparser.ui.activity.StartingActivity
import at.msd.friehs_bicha.cdcsvparser.ui.compose.DarkColors
import at.msd.friehs_bicha.cdcsvparser.ui.compose.LightColors
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.util.blockingText
import java.text.DateFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The home-screen net-worth widget: the Overview hero's headline and
 * delta chip, plus a 30-day sparkline when it is tall enough. Renders
 * [WidgetStore]'s snapshot only - no core, no network. Tap opens the app
 * on the Overview.
 */
class NetWorthWidget : GlanceAppWidget() {

    // Exact: the sparkline bitmap is drawn at the widget's real size.
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val first = load(context)
        provideContent {
            // A live session only recomposes on update: reload on every store change.
            val version by WidgetStore.version.collectAsState()
            // The version rides along: equal figures must still redraw (language, time, "old" mark).
            var shown by remember { mutableStateOf(version to first) }
            LaunchedEffect(version) { shown = version to load(context) }
            GlanceTheme(colors = WidgetColors) {
                val (drawn, data) = shown
                key(drawn) { WidgetContent(data.first, data.second) }
            }
        }
    }

    /** The snapshot and the privacy setting, read off the main thread. */
    private suspend fun load(context: Context): Pair<WidgetSnapshot?, Boolean> = withContext(Dispatchers.IO) {
        WidgetStore.read(context) to UiPrefs.privacyMode
    }

    companion object {
        /** From this width on, a one-row widget also shows the time. */
        internal val WIDE_DP = 180.dp
        private val WidgetColors = ColorProviders(light = LightColors, dark = DarkColors)
    }
}

class NetWorthWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NetWorthWidget()
}

private val Positive = ColorProvider(day = Color(0xFF1B7F3B), night = Color(0xFF7DD48A))
private val Negative = ColorProvider(day = Color(0xFFBA1A1A), night = Color(0xFFF2B8B5))

@Composable
private fun WidgetContent(snapshot: WidgetSnapshot?, privacy: Boolean) {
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
                text = context.getString(if (LocalData.keeps) R.string.widget_empty else R.string.widget_no_data_kept),
                style = TextStyle(color = onCard, fontSize = 13.sp),
            )
            return@Column
        }
        val locale = context.resources.configuration.locales[0]
        val tall = size.height >= 90.dp
        if (tall) {
            Text(
                text = if (snapshot.isNetWorth) context.getString(R.string.networth_title) else blockingText(Res.string.networth_row_tracked),
                style = TextStyle(color = onCard, fontSize = 12.sp),
                maxLines = 1,
            )
        }
        Text(
            text = snapshot.headlineText(privacy, locale),
            style = TextStyle(
                color = if (snapshot.headlineEur < 0 && !privacy) GlanceTheme.colors.error else onCard,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        val basisLabel = if (snapshot.basis30d) {
            blockingText(Res.string.summary_delta_basis_30d)
        } else {
            context.getString(R.string.summary_delta_basis_day)
        }
        val delta = snapshot.deltaEur
        Text(
            text = snapshot.deltaText(basisLabel, privacy, locale),
            style = TextStyle(
                color = when {
                    delta == null || delta == 0.0 -> onCard
                    delta > 0.0 -> Positive
                    else -> Negative
                },
                fontSize = 12.sp,
            ),
            maxLines = 1,
        )
        // The text above and the time row take about TEXT_DP; the line gets the rest.
        val sparkHeight = size.height - TEXT_DP
        if (tall && snapshot.spark.size >= 2 && sparkHeight >= 20.dp) {
            Spacer(GlanceModifier.height(4.dp))
            Image(
                provider = ImageProvider(sparkBitmap(context, snapshot.spark, size.width.value - 24f, sparkHeight.value)),
                contentDescription = null,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                contentScale = ContentScale.FillBounds,
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            )
            Spacer(GlanceModifier.height(4.dp))
        }
        if (tall || size.width >= NetWorthWidget.WIDE_DP) {
            val now = System.currentTimeMillis()
            val time = DateUtils.formatSameDayTime(snapshot.writtenAtMs, now, DateFormat.SHORT, DateFormat.SHORT)
            Text(
                text = context.getString(R.string.widget_updated, time),
                style = TextStyle(
                    color = if (snapshot.isStale(now)) GlanceTheme.colors.error else onCard,
                    fontSize = 11.sp,
                ),
                maxLines = 1,
            )
        }
    }
}

private val TEXT_DP = 94.dp

/** The line as a white bitmap, tinted by the caller; sized in dp at the device density. */
private fun sparkBitmap(context: Context, values: List<Double>, widthDp: Float, heightDp: Float): Bitmap {
    val density = context.resources.displayMetrics.density
    val w = (widthDp * density).toInt().coerceIn(2, 1200)
    val h = (heightDp * density).toInt().coerceIn(2, 400)
    val bitmap = createBitmap(w, h)
    val stroke = 2f * density
    val pts = Sparkline.points(values, w.toFloat(), h.toFloat(), stroke)
    val path = Path()
    for (i in pts.indices step 2) {
        if (i == 0) path.moveTo(pts[i], pts[i + 1]) else path.lineTo(pts[i], pts[i + 1])
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = android.graphics.Color.WHITE
    }
    Canvas(bitmap).drawPath(path, paint)
    return bitmap
}
