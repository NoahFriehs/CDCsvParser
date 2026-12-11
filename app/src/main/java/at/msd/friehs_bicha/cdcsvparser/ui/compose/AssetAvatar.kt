package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.msd.friehs_bicha.cdcsvparser.price.AssetLogos
import at.msd.friehs_bicha.cdcsvparser.ui.display.avatarLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The leading 40 dp disc of a list row: the coin's cached logo, else the
 * asset's symbol on a faint disc of [tint]. Decorative - the row's merged
 * description names the asset already. The tint and the logo follow
 * [colorKey] (the currency), so one asset looks the same on every screen.
 */
@Composable
fun AssetAvatar(
    symbol: String,
    modifier: Modifier = Modifier,
    colorKey: String = symbol,
    tint: Color = assetTint(colorKey),
) {
    val context = LocalContext.current
    val logosVersion by AssetLogos.version.collectAsState()
    val logo by produceState<ImageBitmap?>(null, colorKey, logosVersion) {
        value = withContext(Dispatchers.IO) { AssetLogos.cached(context.applicationContext, colorKey) }
    }
    logo?.let {
        Image(
            bitmap = it,
            contentDescription = null,
            modifier = modifier.size(40.dp).clip(CircleShape),
        )
        return
    }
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
    // Light: value 0.40 keeps the bold label >= 4.5:1 on its 16 % disc over
    // the list surface for every hue (0.55 fell to ~3:1).
    return Color.hsv(hue, 0.55f, if (isSystemInDarkTheme()) 0.85f else 0.40f)
}
