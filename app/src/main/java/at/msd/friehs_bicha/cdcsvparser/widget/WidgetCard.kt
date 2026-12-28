package at.msd.friehs_bicha.cdcsvparser.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.material3.ColorProviders
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import at.msd.friehs_bicha.cdcsvparser.ui.activity.StartingActivity
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.DarkColors
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.LightColors

/** The app's scheme for the home-screen widgets. */
internal val WidgetColors = ColorProviders(light = LightColors, dark = DarkColors)

/** A gain and a loss on the widget's card. */
internal val WidgetPositive = ColorProvider(day = Color(0xFF1B7F3B), night = Color(0xFF7DD48A))
internal val WidgetNegative = ColorProvider(day = Color(0xFFBA1A1A), night = Color(0xFFF2B8B5))

/** The card every widget draws on; a tap opens the app. */
@Composable
internal fun WidgetCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.primaryContainer)
            .cornerRadius(16.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clickable(actionStartActivity<StartingActivity>()),
        content = content,
    )
}

/** What a widget without a snapshot says. */
@Composable
internal fun WidgetNote(text: String) {
    Text(text = text, style = TextStyle(color = GlanceTheme.colors.onPrimaryContainer, fontSize = 13.sp))
}
