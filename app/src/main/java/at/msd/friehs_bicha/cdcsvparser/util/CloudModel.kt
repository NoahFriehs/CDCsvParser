package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import at.msd.friehs_bicha.cdcsvparser.transactions.stringToTransactionType
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import com.google.firebase.Timestamp
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/*
 * The wallet / transaction collections of the cloud document. Older app
 * versions read them, so the keys and value types stay as they are
 * (Long ids on the top level, Int wallet ids inside a row, Double amounts).
 */

/** A nested map under [key]; Firestore erases the generics, so only the map class is checked. */
@Suppress("UNCHECKED_CAST")
internal fun Map<*, *>.mapAt(key: String): HashMap<String, Any>? = this[key] as? HashMap<String, Any>

/** A list of maps under [key]; entries that are not maps are skipped. */
@Suppress("UNCHECKED_CAST")
internal fun Map<*, *>.mapListAt(key: String): List<Map<String, *>>? =
    (this[key] as? List<*>)?.mapNotNull { it as? Map<String, *> }

/**
 * The upload payload: the five collections in Firestore form - exactly
 * the top-level maps the restore path reads back after a round trip.
 */
internal fun buildCollectionsMap(
    wallets: List<Wallet>,
    outsideWallets: List<Wallet>,
    transactions: List<Transaction>,
    cardWallets: List<Wallet>,
    cardTransactions: List<Transaction>,
): HashMap<String, Any> = HashMap<String, Any>().apply {
    this["wallets"] = wallets.mapTo(ArrayList()) { it.toFirestoreMap() }
    this["outsideWallets"] = outsideWallets.mapTo(ArrayList()) { it.toFirestoreMap() }
    this["transactions"] = transactions.mapTo(ArrayList()) { it.toFirestoreMap() }
    this["cardWallets"] = cardWallets.mapTo(ArrayList()) { it.toFirestoreMap() }
    this["cardTransactions"] = cardTransactions.mapTo(ArrayList()) { it.toFirestoreMap() }
}

/**
 * A transaction's entry. Null values are omitted: a null field and an
 * absent one read back the same. Card rows add their merchant text.
 */
internal fun Transaction.toFirestoreMap(): HashMap<String, Any> = HashMap<String, Any>().apply {
    this["transactionId"] = transactionId.toLong()
    this["description"] = description
    this["walletId"] = walletId
    this["fromWalletId"] = fromWalletId
    date?.let { this["date"] = dateToTimestamp(it) }
    this["currencyType"] = currencyType
    this["amount"] = amount.toDouble()
    this["nativeAmount"] = nativeAmount.toDouble()
    amountBonus?.let { this["amountBonus"] = it.toDouble() }
    transactionType?.let { this["transactionType"] = it.name }
    transHash?.let { this["transHash"] = it }
    toCurrency?.let { this["toCurrency"] = it }
    toAmount?.let { this["toAmount"] = it.toDouble() }
    this["outsideTransaction"] = isOutsideTransaction
    if (isCard) this["transactionTypeString"] = transactionTypeString
}

/**
 * A wallet's entry. Card wallets carry their category name and no nested
 * rows: those ride in "cardTransactions" only, the list the restore reads.
 */
internal fun Wallet.toFirestoreMap(): HashMap<String, Any> = HashMap<String, Any>().apply {
    this["walletId"] = walletId.toLong()
    this["currencyType"] = currencyType
    this["amount"] = amount.toDouble()
    this["amountBonus"] = amountBonus.toDouble()
    this["moneySpent"] = moneySpent.toDouble()
    this["outsideWallet"] = isOutsideWallet
    if (isCard) {
        this["transactionType"] = typeString
    } else {
        this["transactions"] = transactions.map { it.toFirestoreMap() }
    }
}

/**
 * The Firestore date object for a row time. The document stores an
 * instant, read as the device zone's wall-clock time (both directions).
 */
private fun dateToTimestamp(date: LocalDateTime): Timestamp {
    val ms = date.toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds()
    return Timestamp(Math.floorDiv(ms, 1000L), (Math.floorMod(ms, 1000L) * 1_000_000).toInt())
}

private fun timestampToDate(stamp: Timestamp): LocalDateTime =
    Instant.fromEpochMilliseconds(stamp.toDate().time).toLocalDateTime(TimeZone.currentSystemDefault())

// Firestore returns 32-bit numbers as Int, so every number goes through Number.
private fun Map<String, *>.long(key: String) = (this[key] as? Number)?.toLong() ?: 0L
private fun Map<String, *>.int(key: String) = (this[key] as? Number)?.toInt() ?: 0
private fun Map<String, *>.double(key: String) = (this[key] as? Number)?.toDouble() ?: 0.0
private fun Map<String, *>.string(key: String) = this[key] as? String

/** A wallet from a stored entry; its nested rows are not needed by the restore. */
internal fun walletFromCloud(entry: Map<String, *>, isCard: Boolean = false): Wallet {
    val currencyType = entry.string("currencyType") ?: ""
    return Wallet(
        walletId = entry.long("walletId").toInt(),
        currencyType = currencyType,
        amount = entry.double("amount"),
        amountBonus = entry.double("amountBonus"),
        moneySpent = entry.double("moneySpent"),
        isOutsideWallet = entry["outsideWallet"] as? Boolean ?: false,
        isCard = isCard,
        typeString = if (isCard) entry.string("transactionType") ?: "" else currencyType,
    )
}

/** A transaction from a stored entry; card rows are typed by their text only. */
internal fun transactionFromCloud(entry: Map<String, *>, isCard: Boolean = false): Transaction = Transaction(
    transactionId = entry.long("transactionId").toInt(),
    description = entry.string("description") ?: "",
    walletId = entry.int("walletId"),
    fromWalletId = entry.int("fromWalletId"),
    date = (entry["date"] as? Timestamp)?.let(::timestampToDate) ?: Instant.fromEpochMilliseconds(0).toLocalDateTime(TimeZone.currentSystemDefault()).also {
        // The placeholder lands in the core as a real date: leave a trace.
        FileLog.w("Transaction", "Cloud row ${entry["transactionId"]} has no date: restored as 1970-01-01")
    },
    currencyType = entry.string("currencyType") ?: "",
    amount = entry.double("amount"),
    nativeAmount = entry.double("nativeAmount"),
    amountBonus = entry.double("amountBonus"),
    transactionType = if (isCard) TransactionType.STRING else stringToTransactionType(entry.string("transactionType")),
    transHash = entry.string("transHash"),
    toCurrency = entry.string("toCurrency"),
    toAmount = (entry["toAmount"] as? Number)?.toDouble(),
    isOutsideTransaction = entry["outsideTransaction"] as? Boolean ?: false,
    isCard = isCard,
    transactionTypeString = if (isCard) entry.string("transactionTypeString") ?: "" else "",
)
