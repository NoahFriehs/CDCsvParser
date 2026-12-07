package at.msd.friehs_bicha.cdcsvparser.app

import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

/**
 * The core's wall-clock form `YYYY-MM-DDTHH:MM:SS`. STRICT + uuuu: the core
 * rejects 2026-02-30T..., so the app's parse must too (SMART would clamp it).
 */
internal val CORE_WALL_CLOCK: DateTimeFormatter =
    DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss").withResolverStyle(ResolverStyle.STRICT)
