package at.msd.friehs_bicha.cdcsvparser.ui.display

import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A month as a stand-alone title ("December 2026" / "Dezember 2026"). */
fun monthTitle(month: YearMonth, locale: Locale = Locale.getDefault()): String =
    month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
