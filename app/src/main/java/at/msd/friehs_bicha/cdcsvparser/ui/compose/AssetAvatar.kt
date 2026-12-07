package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.msd.friehs_bicha.cdcsvparser.ui.display.avatarLabel

/**
 * The leading 40 dp disc of a list row: the asset's symbol on a faint
 * disc of [tint]. Decorative - the row's merged description names the
 * asset already. The tint follows [colorKey] (the currency), so one asset
 * has one colour on every screen.
 */
@Composable
fun AssetAvatar(
    symbol: String,
    modifier: Modifier = Modifier,
    colorKey: String = symbol,
    tint: Color = assetTint(colorKey),
) {
    val label = avatarLabel(symbol)
    Box(
        modifier = modifier
            .size(40.dp)
            .background(tint.copy(alpha = 0.16f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = tint,
            fontWeight = FontWeight.Bold,
            // Three letters need the smaller size to stay inside the disc.
            fontSize = if (label.length > 2) 12.sp else 14.sp,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
    }
}

/**
 * A stable per-currency hue. Short symbols have small, close hash codes:
 * stepping by the golden angle spreads neighbours around the wheel.
 */
@Composable
fun assetTint(currency: String): Color {
    val hue = (Math.floorMod(currency.hashCode(), 997) * 137.508f) % 360f
    return Color.hsv(hue, 0.55f, if (isSystemInDarkTheme()) 0.85f else 0.55f)
}
