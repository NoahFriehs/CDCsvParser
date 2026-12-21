package at.msd.friehs_bicha.cdcsvparser.app

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format.DateTimeFormat
import kotlinx.datetime.format.char

/**
 * The core's wall-clock form `YYYY-MM-DDTHH:MM:SS`. Parsing rejects a day
 * the month lacks (2026-02-30T...), as the core does.
 */
internal val CORE_WALL_CLOCK: DateTimeFormat<LocalDateTime> = LocalDateTime.Format {
    date(LocalDate.Formats.ISO)
    char('T')
    hour(); char(':'); minute(); char(':'); second()
}

/** `YYYY-MM-DD HH:MM`, locale-free: a strict parse, like [CORE_WALL_CLOCK]. */
internal val DAY_MINUTE: DateTimeFormat<LocalDateTime> = LocalDateTime.Format {
    date(LocalDate.Formats.ISO)
    char(' ')
    hour(); char(':'); minute()
}

/** `YYYY-MM-DD HH:MM:SS`, locale-free. */
internal val DAY_SECOND: DateTimeFormat<LocalDateTime> = LocalDateTime.Format {
    date(LocalDate.Formats.ISO)
    char(' ')
    hour(); char(':'); minute(); char(':'); second()
}
