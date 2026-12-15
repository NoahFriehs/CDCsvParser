package at.msd.friehs_bicha.cdcsvparser.transactions

import android.util.Xml
import at.msd.friehs_bicha.cdcsvparser.util.Converter.doubleToStringConverter
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlSerializer
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class TransactionData(
    var transactionId: Int,
    var description: String,
    var walletId: Int,
    var fromWalletId: Int,
    var currencyType: String,
    amount: Double,
    nativeAmount: Double,
    amountBonus: Double,
    transactionTypeOrdinal: Int,
    dateSeconds: Int,
    dateMinutes: Int,
    dateHours: Int,
    /** Day of the month; [dateMonth] is 0-based and [dateYear] counts from 1900. */
    dateDay: Int,
    dateMonth: Int,
    dateYear: Int
) {

    var date: Date?

    var amount: Double

    var nativeAmount: Double

    var amountBonus: Double

    var transactionType: TransactionType

    var transactionTypeString: String = ""

    var transHash: String = ""

    var toCurrency: String = ""

    var toAmount: Double = 0.0

    var isOutsideTransaction = false

    var notes: String = ""

    /** Which export the row came from (the core's RowSource tag); "" = unknown. */
    var source: String = ""

    init {
        this.amount = amount
        this.nativeAmount = nativeAmount
        this.amountBonus = amountBonus
        this.transactionType = fromOrdinal(transactionTypeOrdinal)
        this.date = Calendar.getInstance().run {
            clear()
            set(dateYear + 1900, dateMonth, dateDay, dateHours, dateMinutes, dateSeconds)
            time
        }
    }

    constructor() : this(
        0,
        "",
        0,
        0,
        "",
        0.0,
        0.0,
        0.0,
        TransactionType.STRING.ordinal,
        0,
        0,
        0,
        0,
        0,
        0
    )

    fun toXml(): String {
        val serializer: XmlSerializer = Xml.newSerializer()
        val writer = StringWriter()
        serializer.setOutput(writer)

        serializer.startDocument("UTF-8", true)
        serializer.startTag("", "TransactionData")

        serializer.startTag("", "transactionId")
        serializer.text(transactionId.toString())
        serializer.endTag("", "transactionId")

        serializer.startTag("", "description")
        serializer.text(description)
        serializer.endTag("", "description")

        serializer.startTag("", "walletId")
        serializer.text(walletId.toString())
        serializer.endTag("", "walletId")

        serializer.startTag("", "fromWalletId")
        serializer.text(fromWalletId.toString())
        serializer.endTag("", "fromWalletId")

        serializer.startTag("", "currencyType")
        serializer.text(currencyType)
        serializer.endTag("", "currencyType")

        serializer.startTag("", "toCurrencyType")
        serializer.text(toCurrency)
        serializer.endTag("", "toCurrencyType")

        serializer.startTag("", "amount")
        serializer.text(doubleToStringConverter(amount))
        serializer.endTag("", "amount")

        serializer.startTag("", "toAmount")
        serializer.text(doubleToStringConverter(toAmount))
        serializer.endTag("", "toAmount")

        serializer.startTag("", "nativeAmount")
        serializer.text(doubleToStringConverter(nativeAmount))
        serializer.endTag("", "nativeAmount")

        serializer.startTag("", "amountBonus")
        serializer.text(doubleToStringConverter(amountBonus))
        serializer.endTag("", "amountBonus")

        serializer.startTag("", "tTO")
        serializer.text(transactionType.ordinal.toString())
        serializer.endTag("", "tTO")

        serializer.startTag("", "tTS")
        serializer.text(transactionTypeString)
        serializer.endTag("", "tTS")

        serializer.startTag("", "transactionHash")
        serializer.text(transHash)
        serializer.endTag("", "transactionHash")

        serializer.startTag("", "outTx")
        serializer.text(isOutsideTransaction.toString())
        serializer.endTag("", "outTx")

        serializer.startTag("", "notes")
        serializer.text(notes)
        serializer.endTag("", "notes")

        serializer.startTag("", "source")
        serializer.text(source)
        serializer.endTag("", "source")

        // Format date and time as "YYYY-MM-DD HH:mm:ss"
        val dateFormat = storageDateFormat()
        val formattedDate = dateFormat.format(requireNotNull(date) { "transaction $transactionId has no date" })

        serializer.startTag("", "transactionDate")
        serializer.text(formattedDate)
        serializer.endTag("", "transactionDate")

        serializer.endTag("", "TransactionData")
        serializer.endDocument()

        return writer.toString()
    }

    fun fromXml(xml: String) {
        val parser = Xml.newPullParser()
        parser.setInput(xml.reader())

        var eventType = parser.eventType
        var tagName = ""

        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> tagName = parser.name
                // The whitespace after the last element would otherwise
                // land in it (it is still the current tag).
                XmlPullParser.END_TAG -> tagName = ""
                XmlPullParser.TEXT -> {
                    when (tagName) {
                        "transactionId" -> transactionId = parser.text.toInt()
                        "description" -> description = parser.text
                        "walletId" -> walletId = parser.text.toInt()
                        "fromWalletId" -> fromWalletId = parser.text.toInt()
                        "transactionDate" -> {
                            // Parse date from the formatted string
                            val dateFormat =
                                storageDateFormat()
                            date = dateFormat.parse(parser.text)
                        }

                        "currencyType" -> currencyType = parser.text
                        "toCurrencyType" -> toCurrency = parser.text
                        "amount" -> amount = parser.text.toDouble()
                        "toAmount" -> toAmount = parser.text.toDouble()
                        "nativeAmount" -> nativeAmount = parser.text.toDouble()
                        "amountBonus" -> amountBonus = parser.text.toDouble()
                        "tTO" -> transactionType =
                            fromOrdinal(parser.text.toInt())

                        "tTS" -> transactionTypeString =
                            parser.text


                        "transactionHash" -> transHash = parser.text
                        "outTx" -> isOutsideTransaction = parser.text.toBoolean()
                        "notes" -> notes = parser.text
                        "source" -> source = parser.text
                    }
                }
            }
            eventType = parser.next()
        }
    }

    companion object {
        /** The stored "transactionDate" text (a storage format, not a display one). */
        internal fun storageDateFormat(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

        fun fromTransaction(transaction: Transaction): TransactionData {
            val cal = transaction.date?.let { d -> Calendar.getInstance().apply { time = d } }
            return TransactionData(
                transaction.transactionId,
                transaction.description,
                transaction.walletId,
                transaction.fromWalletId,
                transaction.currencyType,
                transaction.amount.toDouble(),
                transaction.nativeAmount.toDouble(),
                transaction.amountBonus?.toDouble() ?: 0.0,
                transaction.transactionType?.ordinal ?: TransactionType.STRING.ordinal,
                cal?.get(Calendar.SECOND) ?: 0,
                cal?.get(Calendar.MINUTE) ?: 0,
                cal?.get(Calendar.HOUR_OF_DAY) ?: 0,
                cal?.get(Calendar.DAY_OF_MONTH) ?: 0,
                cal?.get(Calendar.MONTH) ?: 0,
                (cal?.get(Calendar.YEAR) ?: 1900) - 1900
            ).apply {
                // The core reads the source from the hash prefix, a sale's
                // proceeds from the to-side and a card row's merchant from
                // its type text: a restored row must keep them.
                transHash = transaction.transHash.orEmpty()
                toCurrency = transaction.toCurrency.orEmpty()
                toAmount = transaction.toAmount?.toDouble() ?: 0.0
                isOutsideTransaction = transaction.isOutsideTransaction
                notes = transaction.notes
                source = transaction.source
                if (transaction is CroCardTransaction) transactionTypeString = transaction.transactionTypeString
            }
        }
    }
}