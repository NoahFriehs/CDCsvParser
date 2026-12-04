package at.msd.friehs_bicha.cdcsvparser.ui.compose

import android.view.View
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.util.Privacy

/**
 * Call first in an AndroidView chart's update block: the read subscribes the
 * block to privacy mode, and a toggle redraws the labels (the value
 * formatters read the flag at draw time).
 */
internal fun View.followPrivacy() {
    val masked = Privacy.hidden
    if (getTag(R.id.chart_privacy) != masked) {
        setTag(R.id.chart_privacy, masked)
        invalidate()
    }
}
