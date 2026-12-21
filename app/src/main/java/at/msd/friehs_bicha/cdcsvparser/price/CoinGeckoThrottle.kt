package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import kotlin.concurrent.Volatile

/**
 * CoinGecko rate-limit state.
 *
 * Cooldowns are fast-fail gates, never sleeps: callers (often the
 * cpp-core thread) must not be pinned waiting out a rate limit, and a
 * throttled egress IP must not keep retrying 429s in the background
 * after the user has left the screen. The app's existing
 * "no internet -> probe every 5 s" recovery loop re-checks and the
 * next probe after the cooldown runs is a no-network fast-fail until
 * the cooldown is actually over.
 */
internal class CoinGeckoThrottle {
    /** Spacing for the key-free CoinGecko tier (~1 request/s). */
    private val spacer = CallSpacer(700L)

    @Volatile
    private var cooldownUntilMs = 0L

    @Volatile
    private var consecutive429 = 0

    @Volatile
    private var blackoutUntilMs = 0L

    fun space() = spacer.space()

    /**
     * Returns the remaining CoinGecko wait time in ms if any call must skip
     * the network right now (cooldown or blackout), else 0.
     */
    fun skipMs(): Long {
        val now = System.currentTimeMillis()
        val until = maxOf(cooldownUntilMs, blackoutUntilMs)
        return (until - now).coerceAtLeast(0)
    }

    /**
     * Escalating cooldown for CoinGecko rate limits: 45 s per consecutive 429,
     * capped at 5 min. Reset on the first 2xx response.
     */
    fun note429() {
        consecutive429++
        val cooldownMs = minOf(45_000L * consecutive429, 300_000L)
        cooldownUntilMs = System.currentTimeMillis() + cooldownMs
        if (consecutive429 >= BLACKOUT_AFTER_429S) {
            blackoutUntilMs = System.currentTimeMillis() + BLACKOUT_MS
            FileLog.w(
                TAG,
                "Rate limited (consecutive #$consecutive429); backing off for ${BLACKOUT_MS / 60_000} min instead of retrying."
            )
        } else {
            FileLog.w(TAG, "Rate limited (consecutive #$consecutive429); cooling down ${cooldownMs / 1000} s.")
        }
    }

    fun noteSuccess() {
        if (consecutive429 > 0) FileLog.d(TAG, "CoinGecko recovered after $consecutive429 rate limit(s).")
        if (blackoutUntilMs != 0L) FileLog.d(TAG, "CoinGecko blackout ended early.")
        consecutive429 = 0
        blackoutUntilMs = 0L
    }

    private companion object {
        const val TAG = "CoinGecko"

        /** After this many consecutive 429s, stop touching CoinGecko at all... */
        const val BLACKOUT_AFTER_429S = 3

        /** ...for this long (mirrors the tester's "too many rate limits" abort). */
        const val BLACKOUT_MS = 10L * 60_000
    }
}
