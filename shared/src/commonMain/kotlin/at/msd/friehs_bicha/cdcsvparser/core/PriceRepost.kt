package at.msd.friehs_bicha.cdcsvparser.core

/**
 * When a screen resume should re-run the core price pass (re-price the
 * core + re-post every surface). Pure (JVM testable).
 *
 * Independent reasons: the stock quotes or rates moved since the last
 * post (they have no TTL here, their store keeps it), the cache went past its TTL (fetch fresh
 * values), or the cache already holds newer values than the last post
 * was priced with — the background worker refreshes the cache without
 * a post, and the figures the core pins (net worth, the Main headline,
 * goal progress) only move on a post.
 */
internal object PriceRepost {

    fun shouldRepost(
        coreLive: Boolean,
        hasFreshPrices: Boolean,
        cacheGeneration: Long,
        postedGeneration: Long,
        quotesGeneration: Long = 0L,
        postedQuotesGeneration: Long = 0L,
    ): Boolean {
        if (postedQuotesGeneration >= 0 && quotesGeneration != postedQuotesGeneration) return true
        // Nothing parsed or loaded in this process yet: no core state to
        // re-price. An empty cache under a live model is stale like any other.
        if (!coreLive) return false
        if (!hasFreshPrices) return true
        return cacheGeneration != postedGeneration
    }
}
