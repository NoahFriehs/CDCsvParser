package at.msd.friehs_bicha.cdcsvparser.sync

import at.msd.friehs_bicha.cdcsvparser.util.str
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.math.BigDecimal
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * The public explorers' replies (pure, JVM-tested) and the rows the
 * on-chain profile books: mempool.space (Bitcoin), Blockchair (Bitcoin
 * Cash) and Blockscout (Ethereum, Etherscan-compatible). A transaction
 * becomes one row per wallet: what it moved in or out of the user's own
 * addresses; an outgoing quantity includes the network fee the wallet paid.
 */
object ChainApi {

    const val HEADER = "chain_time,direction,asset,quantity,txid,note"
    private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC)
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * An amount has at most 78 digits (uint256). The decimals are whatever
     * the token's contract says, and each one is a written digit: a hostile
     * airdrop with millions of them would end the whole sync.
     */
    private val TOKEN_DECIMALS = 0..77

    /** A UTXO transaction: inputs / outputs as (address, satoshis). */
    data class UtxoTx(
        val txid: String,
        val time: Long?,
        val inputs: List<Pair<String, Long>>,
        val outputs: List<Pair<String, Long>>,
    )

    /** The txid column of a rendered row (the files dedup on it). */
    fun idOf(row: String): String = row.split(',').getOrNull(4).orEmpty()

    // ---- mempool.space ------------------------------------------------------------

    fun mempoolAddressUrl(base: String, address: String) = "$base/api/address/$address"
    fun mempoolTxsUrl(base: String, address: String, after: String?) =
        "$base/api/address/$address/txs/chain" + (after?.let { "/$it" } ?: "")

    /** Confirmed + pending transactions of an address; null = unreadable. */
    fun mempoolTxCount(text: String): Int? = runCatching {
        val o = json.parseToJsonElement(text).jsonObject
        if (o["chain_stats"] !is JsonObject) return null
        listOf("chain_stats", "mempool_stats").sumOf { (o[it] as? JsonObject)?.long("tx_count")?.toInt() ?: 0 }
    }.getOrNull()

    /** A page of confirmed transactions (newest first, 25 per page). */
    fun mempoolTxs(text: String): List<UtxoTx>? = runCatching {
        (json.parseToJsonElement(text) as JsonArray).mapNotNull { el ->
            val t = el as? JsonObject ?: return@mapNotNull null
            val status = t["status"] as? JsonObject
            if (status?.get("confirmed")?.let { (it as? JsonPrimitive)?.contentOrNull } != "true") return@mapNotNull null
            UtxoTx(
                txid = t.str("txid") ?: return@mapNotNull null,
                time = status.long("block_time"),
                inputs = (t["vin"] as? JsonArray).orEmpty().mapNotNull { v ->
                    val prev = (v as? JsonObject)?.get("prevout") as? JsonObject ?: return@mapNotNull null
                    (prev.str("scriptpubkey_address") ?: return@mapNotNull null) to (prev.long("value") ?: 0)
                },
                outputs = (t["vout"] as? JsonArray).orEmpty().mapNotNull { v ->
                    val o = v as? JsonObject ?: return@mapNotNull null
                    (o.str("scriptpubkey_address") ?: return@mapNotNull null) to (o.long("value") ?: 0)
                },
            )
        }
    }.getOrNull()

    // ---- Blockchair (Bitcoin Cash) --------------------------------------------------

    const val BLOCKCHAIR = "https://api.blockchair.com/bitcoin-cash"

    fun blockchairAddressesUrl(addresses: List<String>) = "$BLOCKCHAIR/dashboards/addresses/${addresses.joinToString(",")}?limit=0"
    fun blockchairAddressUrl(address: String, offset: Int) = "$BLOCKCHAIR/dashboards/address/$address?limit=100&offset=$offset"
    fun blockchairTxsUrl(hashes: List<String>) = "$BLOCKCHAIR/dashboards/transactions/${hashes.joinToString(",")}"

    /** address -> its transaction count, from the addresses dashboard. */
    fun blockchairCounts(text: String): Map<String, Int>? = runCatching {
        val addresses = (json.parseToJsonElement(text).jsonObject["data"] as JsonObject)["addresses"] as JsonObject
        addresses.mapValues { (_, v) -> (v as JsonObject).long("transaction_count")?.toInt() ?: 0 }
    }.getOrNull()

    /** One address dashboard: its transaction hashes (newest first) and the total. */
    fun blockchairAddressTxs(text: String, address: String): Pair<List<String>, Int>? = runCatching {
        val entry = (json.parseToJsonElement(text).jsonObject["data"] as JsonObject)[address] as JsonObject
        val total = (entry["address"] as JsonObject).long("transaction_count")?.toInt() ?: 0
        (entry["transactions"] as JsonArray).mapNotNull { (it as? JsonPrimitive)?.contentOrNull } to total
    }.getOrNull()

    fun blockchairTxs(text: String): List<UtxoTx>? = runCatching {
        (json.parseToJsonElement(text).jsonObject["data"] as JsonObject).values.mapNotNull { v ->
            val o = v as? JsonObject ?: return@mapNotNull null
            val tx = o["transaction"] as? JsonObject ?: return@mapNotNull null
            if ((tx["block_id"] as? JsonPrimitive)?.longOrNull?.let { it > 0 } != true) return@mapNotNull null
            fun legs(key: String) = (o[key] as? JsonArray).orEmpty().mapNotNull { l ->
                val leg = l as? JsonObject ?: return@mapNotNull null
                (leg.str("recipient") ?: return@mapNotNull null) to (leg.long("value") ?: 0)
            }
            UtxoTx(
                txid = tx.str("hash") ?: return@mapNotNull null,
                time = tx.str("time")?.let { runCatching { LocalDateTime.parse(it.replace(' ', 'T')).toEpochSecond(ZoneOffset.UTC) }.getOrNull() },
                inputs = legs("inputs"),
                outputs = legs("outputs"),
            )
        }
    }.getOrNull()

    /**
     * A Bitcoin address as the explorer lists it: bech32 in lower case (QR
     * codes carry it upper case; mixed case is not an address), others as given.
     */
    fun btcKey(address: String): String {
        val a = address.trim()
        return if (a.startsWith("bc1", ignoreCase = true) && (a == a.uppercase() || a == a.lowercase())) a.lowercase() else a
    }

    /** Bitcoin Cash addresses as Blockchair lists them: cashaddr without the prefix. */
    fun bchKey(address: String): String {
        val given = address.trim()
        val a = if (given.startsWith("bitcoincash:", ignoreCase = true)) given.substringAfter(':') else given
        return if (a.startsWith("1")) ChainKeys.legacyToCashAddr(a) else a.lowercase()
    }

    /** One spelling per address or extended key, to tell whether two are the same. */
    fun addressKey(kind: SyncStore.Kind, address: String): String = when (kind) {
        SyncStore.Kind.KRAKEN -> ""
        SyncStore.Kind.BTC -> btcKey(address)
        SyncStore.Kind.ETH -> address.trim().lowercase()
        SyncStore.Kind.BCH ->
            if (address.trim().startsWith("xpub")) address.trim() else runCatching { bchKey(address) }.getOrDefault(address.trim())
    }

    // ---- UTXO rendering -------------------------------------------------------------

    /**
     * One row per transaction that moved coins in or out of [own]; satoshis -> coins.
     * [changeUnknown] = [own] lacks change addresses: a send whose outputs
     * are not all known is left out, or its change would count as paid away.
     */
    fun renderUtxo(
        txs: Collection<UtxoTx>,
        own: Set<String>,
        asset: String,
        label: String,
        changeUnknown: Boolean = false,
    ): List<String> =
        txs.distinctBy { it.txid }.mapNotNull { tx ->
            val received = tx.outputs.filter { it.first in own }.sumOf { it.second }
            val sent = tx.inputs.filter { it.first in own }.sumOf { it.second }
            if (changeUnknown && sent > 0 && tx.outputs.any { it.first !in own }) return@mapNotNull null
            val net = received - sent
            if (net == 0L || tx.time == null) return@mapNotNull null
            val note = if (net < 0) "$label send incl. fee" else "$label receive"
            row(tx.time, if (net > 0) "in" else "out", asset, BigDecimal.valueOf(kotlin.math.abs(net), 8), tx.txid, note)
        }

    // ---- Blockscout (Ethereum) --------------------------------------------------------

    const val BLOCKSCOUT = "https://eth.blockscout.com/api"

    fun blockscoutUrl(action: String, address: String, startBlock: Long, page: Int) =
        "$BLOCKSCOUT?module=account&action=$action&address=$address&startblock=$startBlock&sort=asc&page=$page&offset=1000"

    /** Etherscan-style "result" rows; an empty list for "No transactions found"; null = an error reply. */
    fun blockscoutRows(text: String): List<JsonObject>? = runCatching {
        val o = json.parseToJsonElement(text).jsonObject
        when (val r = o["result"]) {
            is JsonArray -> r.mapNotNull { it as? JsonObject }
            else -> if (o.str("message")?.startsWith("No ") == true) emptyList() else null
        }
    }.getOrNull()

    /** Native ETH: in when sent to [own], out (value + gas) when sent from it; a failed call still costs gas. */
    fun renderEth(rows: List<JsonObject>, own: String): List<String> = rows.mapNotNull { r ->
        val from = r.str("from")?.lowercase()
        val to = r.str("to")?.lowercase()
        val time = r.str("timeStamp")?.toLongOrNull() ?: return@mapNotNull null
        val hash = r.str("hash") ?: return@mapNotNull null
        val failed = r.str("isError") == "1"
        val value = if (failed) BigInteger.ZERO else (r.str("value")?.toBigIntegerOrNull() ?: BigInteger.ZERO)
        val gas = (r.str("gasUsed")?.toBigIntegerOrNull() ?: BigInteger.ZERO) * (r.str("gasPrice")?.toBigIntegerOrNull() ?: BigInteger.ZERO)
        val wei = when {
            from == own && to == own -> -gas
            from == own -> -(value + gas)
            to == own -> value
            else -> BigInteger.ZERO
        }
        if (wei.signum() == 0) return@mapNotNull null
        row(time, if (wei.signum() > 0) "in" else "out", "ETH", BigDecimal(wei.abs(), 18), hash, if (failed) "failed call, gas" else "ethereum")
    }

    /**
     * ETH a contract moved to / from [own] inside a transaction (a WETH
     * unwrap, a bridge or exchange payout): the plain list does not show
     * it. No gas - the outer transaction paid it. The id carries the trace,
     * since the hash is the outer transaction's.
     */
    fun renderInternal(rows: List<JsonObject>, own: String): List<String> = rows.mapNotNull { r ->
        if (r.str("isError") == "1") return@mapNotNull null
        val from = r.str("from")?.lowercase()
        val to = r.str("to")?.lowercase()
        val time = r.str("timeStamp")?.toLongOrNull() ?: return@mapNotNull null
        val value = r.str("value")?.toBigIntegerOrNull() ?: return@mapNotNull null
        val direction = when {
            from == own && to == own -> return@mapNotNull null
            from == own -> "out"
            to == own -> "in"
            else -> return@mapNotNull null
        }
        if (value.signum() == 0) return@mapNotNull null
        val trace = r.str("traceId")?.ifEmpty { null } ?: r.str("index")?.ifEmpty { null } ?: "0"
        // Etherscan names it "hash", Blockscout its own way.
        val hash = r.str("hash") ?: r.str("transactionHash") ?: return@mapNotNull null
        val id = "$hash:internal:$trace"
        row(time, direction, "ETH", BigDecimal(value, 18), id, "internal")
    }

    /**
     * The mainnet contracts of well-known tokens, by symbol. A token's
     * symbol is self-declared: airdropped fakes named "USDT" or "ETH" are
     * common, so only these contracts book under the plain symbol.
     */
    val KNOWN_TOKENS: Map<String, String> = mapOf(
        "USDT" to "0xdac17f958d2ee523a2206206994597c13d831ec7",
        "USDC" to "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48",
        "DAI" to "0x6b175474e89094c44da98b954eedeac495271d0f",
        "WETH" to "0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2",
        "WBTC" to "0x2260fac5e5542a773aa44fbcfedf7c193bc2c599",
        "LINK" to "0x514910771af9ca656af840dff83e8264ecf986ca",
        "UNI" to "0x1f9840a85d5af5bf1d1762f925bdaddc4201f984",
        "SHIB" to "0x95ad61b0a150d79219dcf64e1e6cc01f0b64c4ce",
        "MATIC" to "0x7d1afa7b718fb893db30a3abc0cfc608aacfebb0",
        "AAVE" to "0x7fc66500c84a76ad7e9c93437bfc5ac33e2ddae9",
        "CRO" to "0xa0b73e1ff0b80914ab6fe0444e65848c4c34450b",
        "PEPE" to "0x6982508145454ce325ddbe47a25d4ec3d2311933",
        "STETH" to "0xae7ab96520de3a18e5e111b5eaab095312d7fe84",
        "MKR" to "0x9f8f72aa9304c8b593d555f12ef6589cc3a579a2",
        "LDO" to "0x5a98fcbea516cf06857215779fd812ca3bef1b32",
        "APE" to "0x4d224452801aced8b2f0aebe155379bb5d594381",
        "GRT" to "0xc944e90c64b2c07662a292be6244bdf05cda44a7",
        "SAND" to "0x3845badade8e6dff049820680d1f14bd3903a5d0",
        "MANA" to "0x0f5d2fb29fb7d3cfee444a200298f468908cc942",
        "BUSD" to "0x4fabb145d64652a948d72533023f6e7a623c7c53",
    )

    /**
     * The asset a token books under: the plain symbol for its known
     * contract, otherwise the symbol tagged with the contract
     * ("USDT@a1b2c3"), which no price source knows - a fake never takes
     * the real coin's price.
     */
    fun tokenAsset(symbol: String, contract: String): String =
        if (KNOWN_TOKENS[symbol.uppercase()] == contract) symbol else symbol + "@" + contract.removePrefix("0x").take(6)

    /** ERC-20 transfers to / from [own] (the gas is on the native row of the same hash). */
    fun renderTokens(rows: List<JsonObject>, own: String): List<String> = rows.mapNotNull { r ->
        val from = r.str("from")?.lowercase()
        val to = r.str("to")?.lowercase()
        val time = r.str("timeStamp")?.toLongOrNull() ?: return@mapNotNull null
        val symbol = r.str("tokenSymbol")?.replace(Regex("[^A-Za-z0-9.]"), "")?.ifEmpty { null } ?: return@mapNotNull null
        val contract = r.str("contractAddress")?.lowercase() ?: return@mapNotNull null
        val decimals = r.str("tokenDecimal")?.toIntOrNull()?.takeIf { it in TOKEN_DECIMALS } ?: return@mapNotNull null
        val raw = r.str("value")?.toBigIntegerOrNull() ?: return@mapNotNull null
        val direction = when {
            from == own && to == own -> return@mapNotNull null
            from == own -> "out"
            to == own -> "in"
            else -> return@mapNotNull null
        }
        if (raw.signum() == 0) return@mapNotNull null
        val id = (r.str("hash") ?: return@mapNotNull null) + ":" + symbol + ":" + (r.str("logIndex") ?: "0")
        row(time, direction, tokenAsset(symbol, contract), BigDecimal(raw, decimals), id, "token")
    }

    private fun row(time: Long, direction: String, asset: String, quantity: BigDecimal, id: String, note: String): String =
        listOf(TIME.format(Instant.ofEpochSecond(time)), direction, asset, quantity.stripTrailingZeros().toPlainString(), id, note.replace(',', ' ').replace("\"", ""))
            .joinToString(",")

    private fun JsonObject.long(k: String): Long? = (this[k] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() }
}
