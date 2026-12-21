package at.msd.friehs_bicha.cdcsvparser.transactions

import android.util.Xml
import at.msd.friehs_bicha.cdcsvparser.app.DAY_SECOND
import at.msd.friehs_bicha.cdcsvparser.util.Converter.doubleToStringConverter
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlSerializer
import java.io.StringWriter
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format.DateTimeFormat

class TransactionData(
    var transactionId: Int = 0,
    var description: String = "",
    var walletId: Int = 0,
    var fromWalletId: Int = 0,
    var currencyType: String = "",
    var amount: Double = 0.0,
    var nativeAmount: Double = 0.0,
    var amountBonus: Double = 0.0,
    var transactionType: TransactionType = TransactionType.STRING,
    var date: LocalDateTime? = null,
) {
    var transactionTypeString: String = ""
    var transHash: String = ""
    var toCurrency: String = ""
    var toAmount: Double = 0.0
    var isOutsideTransaction = false
    var notes: String = ""

    /** Which export the row came from (the core's RowSource tag); "" = unknown. */
    var source: String = ""

    /** A bank row's counterparty and account, the core's `iban=…|mandate=…` pairs; "" = none. */
    var party: String = ""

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

        serializer.startTag("", "party")
        serializer.text(party)
        serializer.endTag("", "party")

        val formattedDate = STORAGE_DATE.format(requireNotNull(date) { "transaction $transactionId has no date" })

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
                        "transactionDate" -> date = LocalDateTime.parse(parser.text, STORAGE_DATE)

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
                        "party" -> party = parser.text
                    }
                }
            }
            eventType = parser.next()
        }
    }

    companion object {
        /** The stored "transactionDate" text (a storage format, not a display one). */
        internal val STORAGE_DATE: DateTimeFormat<LocalDateTime> = DAY_SECOND

        fun fromTransaction(transaction: Transaction): TransactionData =
            TransactionData(
                transaction.transactionId,
                transaction.description,
                transaction.walletId,
                transaction.fromWalletId,
                transaction.currencyType,
                transaction.amount.toDouble(),
                transaction.nativeAmount.toDouble(),
                transaction.amountBonus?.toDouble() ?: 0.0,
                transaction.transactionType ?: TransactionType.STRING,
                transaction.date,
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
                if (transaction.isCard) transactionTypeString = transaction.transactionTypeString
            }
    }
}
