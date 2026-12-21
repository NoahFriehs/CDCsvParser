package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.MonthStyle
import java.time.YearMonth

/** A month as a stand-alone title ("December 2026" / "Dezember 2026"). */
fun monthTitle(month: YearMonth, localeTag: String? = null): String =
    Fmt.yearMonth(kotlinx.datetime.YearMonth(month.year, month.monthValue), MonthStyle.STANDALONE, localeTag)
