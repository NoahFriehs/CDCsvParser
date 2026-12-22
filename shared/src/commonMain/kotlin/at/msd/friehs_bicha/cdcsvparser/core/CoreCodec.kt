package at.msd.friehs_bicha.cdcsvparser.core

/**
 * Every core call as a typed Kotlin function over the one verb entry of
 * [CoreNative] (the core's `nfcore.h` owns the verb table and the framing).
 * A failed call ([log]ged) answers like the old per-function bridge did:
 * false, -1 / 0, 0.0 or null.
 *
 * Framing: fields and list elements are joined with [RS]; a list is sent
 * as its count first. NUL and [RS] cannot cross inside a field: a stray
 * control byte in a picked file must not fail the whole import, so both are
 * sent as a space (the core does the same on its side).
 */
class CoreCodec(private val native: CoreNative, private val log: (String) -> Unit = {}) {

    fun init(logFilePath: String, savePath: String): Boolean =
        flag(call(INIT, fields(logFilePath, savePath)))

    /** The parse mode [lines] ask for; -1 = undecided. */
    fun detectMode(lines: List<String>): Int = int(call(DETECT_MODE, list(lines))) ?: -1

    fun failedLines(): Int = int(call(GET_FAILED_LINES)) ?: -1

    fun wasLastParseBudgetCut(): Boolean = flag(call(WAS_BUDGET_CUT))

    fun lastParseUnprocessedRows(): Int = int(call(GET_UNPROCESSED_ROWS)) ?: 0

    fun initWithData(lines: List<String>, mode: Int, logFilePath: String, parseBudgetMs: Long): Boolean =
        flag(call(INIT_WITH_DATA, list(lines, mode.toString(), parseBudgetMs.toString(), logFilePath)))

    fun appendWithData(lines: List<String>, mode: Int, logFilePath: String, parseBudgetMs: Long): Boolean =
        flag(call(APPEND_WITH_DATA, list(lines, mode.toString(), parseBudgetMs.toString(), logFilePath)))

    fun duplicateSkips(): Long = call(GET_DUP_SKIPS)?.toLongOrNull() ?: 0L

    fun save(savePath: String): Boolean = flag(call(SAVE, single(savePath)))

    fun load(savePath: String) {
        call(LOAD, single(savePath))
    }

    fun modes(): Int = int(call(GET_MODES)) ?: 0

    fun setWalletData(lines: List<String>) {
        call(SET_WALLET_DATA, list(lines))
    }

    fun setTransactionData(lines: List<String>) {
        call(SET_TX_DATA, list(lines))
    }

    fun setCardWalletData(lines: List<String>) {
        call(SET_CARD_WALLET_DATA, list(lines))
    }

    fun setCardTransactionData(lines: List<String>) {
        call(SET_CARD_TX_DATA, list(lines))
    }

    fun clearAll() {
        call(CLEAR_ALL)
    }

    fun calculateBalances() {
        call(CALC_BALANCES)
    }

    fun currencies(): List<String>? = lines(call(GET_CURRENCIES))

    /** Prices in the [currencies] order. */
    fun setPrice(prices: List<Double>) {
        call(SET_PRICE, doubles(prices))
    }

    fun totalMoneySpent(): Double = double(call(GET_TOTAL_SPENT))

    fun totalValueOfAssets(): Double = double(call(GET_TOTAL_VALUE))

    fun totalBonus(): Double = double(call(GET_TOTAL_BONUS))

    fun totalMoneySpentCard(): Double = double(call(GET_TOTAL_SPENT_CARD))

    fun transactions(): List<String>? = lines(call(GET_TX))

    fun wallets(): List<String>? = lines(call(GET_WALLETS))

    fun cardTransactions(): List<String>? = lines(call(GET_CARD_TX))

    fun cardWallets(): List<String>? = lines(call(GET_CARD_WALLETS))

    fun walletValue(walletId: Int): Double = double(call(GET_WALLET_VALUE, single(walletId.toString())))

    fun walletBonus(walletId: Int): Double = double(call(GET_WALLET_BONUS, single(walletId.toString())))

    fun walletSpent(walletId: Int): Double = double(call(GET_WALLET_SPENT, single(walletId.toString())))

    fun dailySeries(): List<String>? = lines(call(DAILY_SERIES))

    fun dailyWalletSeries(): List<String>? = lines(call(DAILY_WALLET_SERIES))

    fun uncostedLegs(): List<String>? = lines(call(UNCOSTED_LEGS))

    fun subDailySpentSeries(windowSeconds: Int, fromEpoch: Long): List<String>? =
        lines(call(SUB_DAILY_SPENT, fields(windowSeconds.toString(), fromEpoch.toString())))

    fun subDailyWalletSeries(windowSeconds: Int, fromEpoch: Long): List<String>? =
        lines(call(SUB_DAILY_WALLET, fields(windowSeconds.toString(), fromEpoch.toString())))

    /** The one call that skips the core thread (see [CoreNative.staticPrice]). */
    fun staticPrice(symbol: String): Double = native.staticPrice(symbol)

    fun query(query: String): List<String>? = lines(call(QUERY, single(query)))

    fun sheetSet(line: String): Boolean = flag(call(SHEET_SET, single(line)))

    fun sheetDelete(kindId: String): Boolean = flag(call(SHEET_DELETE, single(kindId)))

    fun sheetClear() {
        call(SHEET_CLEAR)
    }

    fun sheetList(kind: String): List<String>? = lines(call(SHEET_LIST, single(kind)))

    fun sheetSnapshot(): List<String>? = lines(call(SHEET_SNAPSHOT))

    /** The whole export file; null = no live core. */
    fun exportCsv(): String? = text(call(EXPORT_CSV))

    fun alertCheck(): List<String>? = lines(call(ALERT_CHECK))

    /** The metric lines; "" (not null) when no series line was valid. */
    fun computeReturns(series: String): String? = text(call(COMPUTE_RETURNS, single(series)))

    fun previewMapped(lines: List<String>, profile: String): List<String>? =
        lines(call(PREVIEW_MAPPED, list(lines, profile)))

    fun mappedBuiltins(): List<String>? = lines(call(MAPPED_BUILTINS))

    private fun call(verb: String, payload: ByteArray = EMPTY): String? {
        val result = native.call(verb, payload)?.decodeToString()
        if (result == null) {
            log("$verb: no answer from the core")
            return null
        }
        if (result.startsWith(ERROR)) {
            log("$verb failed: $result")
            return null
        }
        return result
    }

    companion object {
        const val RS = '\u001e'
        private const val NUL = '\u0000'
        private const val ERROR = "ERR;"
        private val EMPTY = ByteArray(0)

        const val INIT = "INIT"
        const val DETECT_MODE = "DETECT_MODE"
        const val GET_FAILED_LINES = "GET_FAILED_LINES"
        const val WAS_BUDGET_CUT = "WAS_BUDGET_CUT"
        const val GET_UNPROCESSED_ROWS = "GET_UNPROCESSED_ROWS"
        const val INIT_WITH_DATA = "INIT_WITH_DATA"
        const val APPEND_WITH_DATA = "APPEND_WITH_DATA"
        const val GET_DUP_SKIPS = "GET_DUP_SKIPS"
        const val SAVE = "SAVE"
        const val LOAD = "LOAD"
        const val GET_MODES = "GET_MODES"
        const val SET_WALLET_DATA = "SET_WALLET_DATA"
        const val SET_TX_DATA = "SET_TX_DATA"
        const val SET_CARD_WALLET_DATA = "SET_CARD_WALLET_DATA"
        const val SET_CARD_TX_DATA = "SET_CARD_TX_DATA"
        const val CLEAR_ALL = "CLEAR_ALL"
        const val CALC_BALANCES = "CALC_BALANCES"
        const val GET_CURRENCIES = "GET_CURRENCIES"
        const val SET_PRICE = "SET_PRICE"
        const val GET_TOTAL_SPENT = "GET_TOTAL_SPENT"
        const val GET_TOTAL_VALUE = "GET_TOTAL_VALUE"
        const val GET_TOTAL_BONUS = "GET_TOTAL_BONUS"
        const val GET_TOTAL_SPENT_CARD = "GET_TOTAL_SPENT_CARD"
        const val GET_TX = "GET_TX"
        const val GET_WALLETS = "GET_WALLETS"
        const val GET_CARD_TX = "GET_CARD_TX"
        const val GET_CARD_WALLETS = "GET_CARD_WALLETS"
        const val GET_WALLET_VALUE = "GET_WALLET_VALUE"
        const val GET_WALLET_BONUS = "GET_WALLET_BONUS"
        const val GET_WALLET_SPENT = "GET_WALLET_SPENT"
        const val DAILY_SERIES = "DAILY_SERIES"
        const val DAILY_WALLET_SERIES = "DAILY_WALLET_SERIES"
        const val UNCOSTED_LEGS = "UNCOSTED_LEGS"
        const val SUB_DAILY_SPENT = "SUB_DAILY_SPENT"
        const val SUB_DAILY_WALLET = "SUB_DAILY_WALLET"
        const val QUERY = "QUERY"
        const val SHEET_SET = "SHEET_SET"
        const val SHEET_DELETE = "SHEET_DELETE"
        const val SHEET_CLEAR = "SHEET_CLEAR"
        const val SHEET_LIST = "SHEET_LIST"
        const val SHEET_SNAPSHOT = "SHEET_SNAPSHOT"
        const val EXPORT_CSV = "EXPORT_CSV"
        const val ALERT_CHECK = "ALERT_CHECK"
        const val COMPUTE_RETURNS = "COMPUTE_RETURNS"
        const val PREVIEW_MAPPED = "PREVIEW_MAPPED"
        const val MAPPED_BUILTINS = "MAPPED_BUILTINS"

        /** One text payload: only NUL would cut it short. */
        internal fun single(value: String): ByteArray =
            (if (value.indexOf(NUL) < 0) value else value.replace(NUL, ' ')).encodeToByteArray()

        internal fun fields(vararg values: String): ByteArray =
            values.joinToString(RS.toString()) { clean(it) }.encodeToByteArray()

        /**
         * [head] fields, then the count and the [items]. Encoded per item into
         * one array: a StringBuilder turns UTF-16 at the first non-Latin-1
         * character and costs a second full copy to encode.
         */
        internal fun list(items: List<String>, vararg head: String): ByteArray {
            val parts = ArrayList<ByteArray>(head.size + 1 + items.size)
            for (field in head) parts.add(clean(field).encodeToByteArray())
            parts.add(items.size.toString().encodeToByteArray())
            for (item in items) parts.add(clean(item).encodeToByteArray())
            var size = parts.size - 1
            for (part in parts) size += part.size
            val out = ByteArray(size)
            var at = 0
            for ((index, part) in parts.withIndex()) {
                if (index > 0) out[at++] = RS.code.toByte()
                part.copyInto(out, at)
                at += part.size
            }
            return out
        }

        /**
         * Each value's IEEE-754 bits as 16 hex digits, nothing between: exact,
         * and one array for the whole list (a price push runs per publish).
         */
        internal fun doubles(values: List<Double>): ByteArray {
            val out = ByteArray(values.size * DOUBLE_DIGITS)
            var at = 0
            for (value in values) {
                val bits = value.toRawBits()
                for (shift in 60 downTo 0 step 4) out[at++] = HEX[(bits ushr shift).toInt() and 0xf]
            }
            return out
        }

        private const val DOUBLE_DIGITS = 16
        private val HEX = "0123456789abcdef".encodeToByteArray()

        private fun clean(value: String): String =
            if (value.indexOf(NUL) < 0 && value.indexOf(RS) < 0) {
                value
            } else {
                value.replace(NUL, ' ').replace(RS, ' ')
            }

        internal fun flag(result: String?): Boolean = result == "1"

        internal fun int(result: String?): Int? = result?.toIntOrNull()

        internal fun double(result: String?): Double = result?.toDoubleOrNull() ?: 0.0

        /** "L" RS count (RS element)*; null for anything else. */
        internal fun lines(result: String?): List<String>? {
            if (result == null || !result.startsWith("L$RS")) return null
            var end = result.indexOf(RS, 2)
            if (end < 0) end = result.length
            val count = result.substring(2, end).toIntOrNull() ?: return null
            val out = ArrayList<String>(count)
            var start = end + 1
            while (start <= result.length && end < result.length) {
                end = result.indexOf(RS, start)
                if (end < 0) end = result.length
                out.add(result.substring(start, end))
                start = end + 1
            }
            return if (out.size == count) out else null
        }

        /** "S" RS text, or null ("NULL" or anything else). */
        internal fun text(result: String?): String? =
            if (result != null && result.startsWith("S$RS")) result.substring(2) else null
    }
}
