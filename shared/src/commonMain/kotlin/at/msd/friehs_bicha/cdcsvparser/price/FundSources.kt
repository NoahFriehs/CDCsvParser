package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * The issuers' published fund holdings, parsed and summarized for the
 * look-through (pure, JVM-tested on recorded replies). Each issuer publishes
 * differently: Amundi and Vanguard through their websites' data services,
 * Xtrackers as a CSV download. A fund is summarized to its country and
 * sector weights and its holdings; lines that are no equity (cash,
 * futures) are left out, so their weight ends up as OTHER in the core.
 */
object FundSources {

    enum class Issuer { AMUNDI, VANGUARD, XTRACKERS }

    data class Holding(
        /** The constituent's ISIN; null for a line without one. */
        val isin: String?,
        val name: String,
        val weightPct: Double,
        /** ISO 3166 alpha-2, or null when the issuer names none we know. */
        val country: String?,
        /** GICS sector name, or null. */
        val sector: String?,
    )

    @Serializable
    data class Top(val key: String, val name: String, val pct: Double)

    /** A fund's summary as cached; [swap] = the issuer's composition is a substitute basket. */
    @Serializable
    data class Fund(
        val isin: String,
        val issuer: Issuer? = null,
        val fetchedDay: Long = 0,
        val swap: Boolean = false,
        val countries: Map<String, Double> = emptyMap(),
        val sectors: Map<String, Double> = emptyMap(),
        /** Every holding by key, the largest first. */
        val top: List<Top> = emptyList(),
        /** false = cached by a build that kept only the 50 largest: the rest read as OTHER. */
        val whole: Boolean = false,
        /** Failed refreshes in a row and the day of the last try. */
        val failures: Int = 0,
        val lastTryDay: Long = 0,
    ) {
        val hasData: Boolean get() = issuer != null && !swap && (countries.isNotEmpty() || sectors.isNotEmpty())
    }

    /** Vanguard addresses funds by its own id; the share classes we know. */
    val VANGUARD_PORT_IDS = mapOf(
        "IE00BK5BQT80" to "9679",
        "IE00B3RBWM25" to "9505",
    )

    private val json = Json { ignoreUnknownKeys = true }

    // ---- Amundi -----------------------------------------------------------

    fun amundiRequest(isin: String): String =
        """{"context":{"countryCode":"DEU","languageCode":"de","userProfileName":"RETAIL"},""" +
            """"productIds":["$isin"],"productType":"PRODUCT","characteristics":["FUND_REPLICATION_METHODOLOGY"],""" +
            """"composition":{"compositionFields":["isin","name","weight","sector","countryOfRisk","type"]}}"""

    /** The reply's holdings and whether the fund is swap-based; null = Amundi does not know the fund. */
    fun parseAmundi(text: String): Pair<Boolean, List<Holding>>? {
        val product = runCatching {
            json.parseToJsonElement(text).jsonObject["products"]?.jsonArray?.firstOrNull()?.jsonObject
        }.getOrNull() ?: return null
        val method = product["characteristics"].obj()?.get("FUND_REPLICATION_METHODOLOGY").str()
        val swap = method?.contains("Swap", ignoreCase = true) == true || method?.startsWith("Indirect") == true
        val rows = product["composition"].obj()?.get("compositionData").arr() ?: return swap to emptyList()
        val holdings = rows.mapNotNull { row ->
            val c = row.obj()?.get("compositionCharacteristics").obj() ?: return@mapNotNull null
            val type = c["type"].str().orEmpty()
            if (!type.startsWith("EQUITY") && type != "PREFERENCE_SHARES") return@mapNotNull null
            val weight = c["weight"].num() ?: return@mapNotNull null
            Holding(
                isin = c["isin"].str(),
                name = c["name"].str() ?: return@mapNotNull null,
                weightPct = weight * 100.0,
                country = countryCode(c["countryOfRisk"].str()),
                sector = sector(c["sector"].str()),
            )
        }
        return swap to holdings
    }

    // ---- Xtrackers --------------------------------------------------------

    fun xtrackersUrl(isin: String) = "https://etf.dws.com/etfdata/export/GBR/ENG/csv/product/constituent/$isin/"

    /** The constituents CSV (';', a header row); empty = not a file we can read. */
    fun parseXtrackers(text: String): List<Holding> {
        val lines = text.lineSequence().filter { it.isNotBlank() }.toList()
        val header = lines.firstOrNull()?.split(';') ?: return emptyList()
        val iIsin = header.indexOf("Constituent ISIN")
        val iName = header.indexOf("Constituent Name")
        val iCountry = header.indexOf("Constituent Country")
        val iWeight = header.indexOf("Constituent Weighting")
        val iSector = header.indexOf("Constituent Industry Classification Name")
        if (listOf(iIsin, iName, iCountry, iWeight, iSector).any { it < 0 }) return emptyList()
        return lines.drop(1).mapNotNull { line ->
            val f = line.split(';')
            val weight = f.getOrNull(iWeight)?.toDoubleOrNull() ?: return@mapNotNull null
            val isin = f.getOrNull(iIsin)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Holding(
                isin = isin,
                name = f.getOrNull(iName).orEmpty(),
                weightPct = weight * 100.0,
                country = countryCode(f.getOrNull(iCountry)),
                sector = sector(f.getOrNull(iSector)),
            )
        }
    }

    // ---- Vanguard ---------------------------------------------------------

    fun vanguardRequest(portId: String, lastItemKey: String?): String {
        val key = lastItemKey?.let { JsonPrimitive(it).toString() } ?: "null"
        return """{"operationName":"FundsHoldingsQuery","variables":{"portIds":["$portId"],"lastItemKey":$key},""" +
            """"query":"query FundsHoldingsQuery(${'$'}portIds:[String!],${'$'}lastItemKey:String){borHoldings(portIds:${'$'}portIds){""" +
            """holdings(limit:1500,lastItemKey:${'$'}lastItemKey){totalHoldings lastItemKey items{issuerName """ +
            """gicsSectorDescription marketValuePercentage bloombergIsoCountry securityType isin}}}}"}"""
    }

    /** One page: its holdings and the key of the next page (null = the last). Null = no usable reply. */
    fun parseVanguard(text: String): Pair<List<Holding>, String?>? {
        val holdings = runCatching {
            json.parseToJsonElement(text).jsonObject["data"].obj()?.get("borHoldings").arr()
                ?.firstOrNull().obj()?.get("holdings").obj()
        }.getOrNull() ?: return null
        val items = holdings["items"].arr() ?: return null
        val list = items.mapNotNull { item ->
            val o = item.obj() ?: return@mapNotNull null
            if (o["securityType"].str()?.startsWith("EQ.") != true) return@mapNotNull null
            Holding(
                isin = o["isin"].str(),
                name = o["issuerName"].str() ?: return@mapNotNull null,
                weightPct = o["marketValuePercentage"].num() ?: return@mapNotNull null,
                country = o["bloombergIsoCountry"].str()?.uppercase()?.takeIf { it.length == 2 },
                sector = sector(o["gicsSectorDescription"].str()),
            )
        }
        return list to holdings["lastItemKey"].str()
    }

    // ---- Summary ----------------------------------------------------------

    /** [holdings] summed per country, sector and key: a cut would hide a company that is small in every fund. */
    fun summarize(isin: String, issuer: Issuer, day: Long, swap: Boolean, holdings: List<Holding>): Fund {
        val countries = HashMap<String, Double>()
        val sectors = HashMap<String, Double>()
        val byKey = LinkedHashMap<String, Top>()
        for (h in holdings) {
            if (!(h.weightPct > 0.0)) continue
            h.country?.let { countries[it] = (countries[it] ?: 0.0) + h.weightPct }
            h.sector?.let { sectors[it] = (sectors[it] ?: 0.0) + h.weightPct }
            val key = keyOf(h.isin ?: h.name)
            if (key.isEmpty()) continue
            val old = byKey[key]
            byKey[key] = Top(key, old?.name ?: clean(h.name), (old?.pct ?: 0.0) + h.weightPct)
        }
        val top = byKey.values.sortedByDescending { it.pct }
        return Fund(isin, issuer, day, swap, countries, sectors, top, whole = true)
    }

    /** The core's composition lines of [funds] (only those with data); without [holdings] a world fund's thousands stay out. */
    fun fcLines(funds: Collection<Fund>, holdings: Boolean = true): String = buildList {
        for (f in funds) {
            if (!f.hasData) continue
            f.countries.forEach { (k, v) -> add("FC;${f.isin};COUNTRY;$k;${fmt(v)}") }
            f.sectors.forEach { (k, v) -> add("FC;${f.isin};SECTOR;${keyOf(k)};${fmt(v)}") }
            if (holdings) f.top.forEach { add("FC;${f.isin};HOLDING;${it.key};${fmt(it.pct)}") }
        }
    }.joinToString("|")

    /** Display names of the holdings keys across [funds]. */
    fun holdingNames(funds: Collection<Fund>): Map<String, String> =
        funds.flatMap { f -> f.top.map { it.key to it.name } }.toMap()

    // ---- Normalization ----------------------------------------------------

    /** The ISO code of an English country name ("United States" -> US); null = unknown. */
    fun countryCode(name: String?): String? {
        val n = name?.trim().orEmpty()
        if (n.isEmpty()) return null
        if (n.length == 2 && n.all { it.isUpperCase() }) return n
        ALIASES[n.lowercase()]?.let { return it }
        return COUNTRIES[n.lowercase()]
    }

    /** A GICS sector name for a GICS or an ICB name; null = none / unknown. */
    fun sector(name: String?): String? {
        val n = name?.trim().orEmpty()
        if (n.isEmpty() || n.equals("unknown", ignoreCase = true) || n == "-") return null
        return ICB_TO_GICS[n] ?: n
    }

    private val ICB_TO_GICS = mapOf(
        "Technology" to "Information Technology",
        "Telecommunications" to "Communication Services",
        "Basic Materials" to "Materials",
    )

    private val ALIASES = mapOf(
        "uae" to "AE",
        "hong kong" to "HK",
        "macau" to "MO",
        "south korea" to "KR",
        "korea" to "KR",
        "korea, republic of" to "KR",
        "czech republic" to "CZ",
        "russia" to "RU",
        "taiwan" to "TW",
        "turkey" to "TR",
        "vietnam" to "VN",
        "usa" to "US",
        "uk" to "GB",
    )

    private val COUNTRIES: Map<String, String> by lazy {
        Fmt.isoCountries().associateBy { Fmt.countryName(it, Fmt.ENGLISH).orEmpty().lowercase() }
    }

    /** A key the core's ';' / '|' lines can carry. */
    private fun keyOf(s: String): String = clean(s)

    private fun clean(s: String): String = s.replace(';', ',').replace('|', '/').trim()

    private fun fmt(v: Double): String = Fmt.fixed(v, 6)

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.str(): String? =
        (this as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content
    private fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull
}
