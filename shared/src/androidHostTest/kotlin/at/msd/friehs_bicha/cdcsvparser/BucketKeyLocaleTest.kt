package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.TimeFrame
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.bucketKey
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.bucketStartDate
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlinx.datetime.LocalDate

/**
 * Chart bucket keys are parsed back ([bucketStartDate]) and matched against
 * ISO-built keys: they stay in ASCII digits under a native-digit locale.
 */
class BucketKeyLocaleTest {
    private val savedLocale = Locale.getDefault()
    private val day = LocalDate(2024, 3, 14)

    @After
    fun tearDown() = Locale.setDefault(savedLocale)

    @Test
    fun bucketKeysUseAsciiDigits() {
        Locale.setDefault(Locale.forLanguageTag("ar-EG"))
        assertEquals("2024-W11", bucketKey(day, TimeFrame.WEEK))
        assertEquals("2024-03", bucketKey(day, TimeFrame.MONTH))
        assertEquals("2024-Q1", bucketKey(day, TimeFrame.QUARTER))
        assertEquals("2024", bucketKey(day, TimeFrame.YEAR))
        for (frame in listOf(TimeFrame.WEEK, TimeFrame.MONTH, TimeFrame.QUARTER, TimeFrame.YEAR)) {
            val start = bucketStartDate(bucketKey(day, frame), frame)
            assertEquals(frame.name, bucketKey(day, frame), start?.let { bucketKey(it, frame) })
        }
    }
}
