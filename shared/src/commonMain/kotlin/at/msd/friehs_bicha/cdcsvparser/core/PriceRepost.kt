package at.msd.friehs_bicha.cdcsvparser.core

/**
 * When a screen resume should re-run the core price pass (re-price the
 * core + re-post every surface). Pure (JVM testable).
 *
 * Two independent reasons: the cache went past its TTL (fetch fresh
 * values), or the cache already holds newer values than the last post
 * was priced with — the background worker refreshes the cache without
 * a post, and the figures the core pins (net worth, the Main headline,
 * goal progress) only move on a post.
 */
internal object PriceRepost {

    fun shouldRepost(
        cacheEmpty: Boolean,
        hasFreshPrices: Boolean,
        cacheGeneration: Long,
        postedGeneration: Long,
    ): Boolean {
        // Nothing parsed in this process yet: no core state to re-price.
        if (cacheEmpty) return false
        if (!hasFreshPrices) return true
        return cacheGeneration != postedGeneration
    }
}
