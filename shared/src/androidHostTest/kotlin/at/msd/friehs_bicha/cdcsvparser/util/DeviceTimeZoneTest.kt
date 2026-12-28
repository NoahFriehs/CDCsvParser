package at.msd.friehs_bicha.cdcsvparser.util

import java.time.ZoneId
import java.util.TimeZone
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toJavaLocalDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** A stored wall-clock time keeps its moment, also in the two nights the clock changes. */
class DeviceTimeZoneTest {
    private val before: TimeZone = TimeZone.getDefault()

    @After
    fun back() = TimeZone.setDefault(before)

    @Test
    fun theMomentIsTheJdksInBothNightsAndAfterATrip() {
        listOf("Europe/Vienna", "America/New_York").forEach { zone ->
            TimeZone.setDefault(TimeZone.getTimeZone(zone))
            assertEquals(zone, deviceTimeZone.id)
            // Skipped hour, repeated hour (Vienna), the same in New York, an ordinary day.
            listOf("2026-03-29T02:30", "2026-10-25T02:30", "2026-03-08T02:30", "2026-11-01T01:30", "2026-07-01T12:00").forEach {
                val at = LocalDateTime.parse(it)
                assertEquals("$zone $it", at.toJavaLocalDateTime().atZone(ZoneId.of(zone)).toInstant().toEpochMilli(), at.onThisDevice().toEpochMilliseconds())
            }
        }
    }
}
