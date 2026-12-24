package at.msd.friehs_bicha.cdcsvparser.price

/** A daily close: [price] at the end of the UTC [day] (days since 1970). */
internal data class RecentClose(val price: Double, val day: Long)

/**
 * The pinned price fallback hierarchy (pure, so the JVM tests can pin
 * the order without the price thread / main-thread / provider machinery):
 * fresh (5-minute TTL) -> stale -> static baseline -> 0.0. The caller
 * (`AssetValue.degradedPrice`) puts the history pass's recent close in
 * front of a stale entry older than a day.
 * A stored 0.0 (the endpoint's explicit "no value" answer) counts as
 * the stale entry and beats the static table: a symbol the provider
 * says is priceless keeps pricing at 0.0, not at an invented baseline.
 *
 * @param fresh a cache entry still inside the TTL, if any
 * @param stale the last stored entry of any age, if any (may be 0.0)
 * @param staticBaseline the static table's price (0.0 = unknown symbol)
 * @return the first available level of the hierarchy
 */
internal fun priceFallback(
    fresh: Double?,
    stale: Double?,
    staticBaseline: Double,
): Double = fresh ?: stale ?: staticBaseline
