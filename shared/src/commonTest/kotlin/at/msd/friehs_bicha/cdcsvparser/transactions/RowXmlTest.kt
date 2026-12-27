package at.msd.friehs_bicha.cdcsvparser.transactions

import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RowXmlTest {

    private fun read(xml: String): List<Pair<String, String>> =
        mutableListOf<Pair<String, String>>().also { out -> RowXml.read(xml) { name, text -> out += name to text } }

    @Test
    fun writesTheSerializerShape() {
        assertEquals(
            "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><R><a>1</a><b></b><c>x y</c></R>",
            RowXml.write("R", listOf("a" to "1", "b" to "", "c" to "x y")),
        )
    }

    @Test
    fun escapesMarkupButNotQuotesOrLineBreaks() {
        assertEquals(
            "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><R><a>H&amp;M &lt;b&gt; \"it's\"\n\t\r</a></R>",
            RowXml.write("R", listOf("a" to "H&M <b> \"it's\"\n\t\r")),
        )
    }

    @Test
    fun writesACharacterBeyondTheBmpAsAReference() {
        assertEquals(
            "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><R><a>x&#128512;y</a></R>",
            RowXml.write("R", listOf("a" to "x😀y")),
        )
    }

    @Test
    fun refusesCharactersXmlCannotHold() {
        assertFailsWith<IllegalArgumentException> { RowXml.write("R", listOf("a" to "x\u0001")) }
        assertFailsWith<IllegalArgumentException> { RowXml.write("R", listOf("a" to "x￾")) }
        assertFailsWith<IllegalArgumentException> { RowXml.write("R", listOf("a" to "\uDE00")) }
        assertFailsWith<IllegalArgumentException> { RowXml.write("R", listOf("a" to "\uD83Dx")) }
    }

    @Test
    fun readsTheCoresIndentedPrint() {
        // rapidxml's print: tab indentation, all five entities, an empty value as <x/>.
        val xml = "<TransactionData>\n\t<transactionId>7</transactionId>\n\t<notes/>\n\t" +
            "<description>H&amp;M &lt;&gt; &quot;a&apos;</description>\n</TransactionData>\n\n"
        assertEquals(
            listOf("TransactionData" to "\n\t", "transactionId" to "7", "description" to "H&M <> \"a'"),
            read(xml),
        )
    }

    @Test
    fun readsReferencesCdataAndComments() {
        assertEquals(
            listOf("a" to "x😀yé<raw>zw"),
            read("<?xml version='1.0' ?><!DOCTYPE R><R><a>x&#128512;y&#xE9;<![CDATA[<raw>]]>z<!-- c -->w</a></R>"),
        )
    }

    @Test
    fun reportsOnlyTheLeadingTextOfAnElement() {
        assertEquals(listOf("a" to "x", "b" to "y"), read("<R><a>x<b>y</b>z</a><c a=\"1/\" b='>'/>t</R>"))
    }

    @Test
    fun normalizesLineEnds() {
        assertEquals(listOf("a" to "1\n2\n3"), read("<R><a>1\r\n2\r3</a></R>"))
    }

    @Test
    fun refusesWhatItCannotRead() {
        assertFailsWith<IllegalArgumentException> { read("<R><a>&nbsp;</a></R>") }
        assertFailsWith<IllegalArgumentException> { read("<R><a>& b</a></R>") }
        assertFailsWith<IllegalArgumentException> { read("<R><a") }
        assertFailsWith<IllegalArgumentException> { read("<R><!-- open") }
    }

    @Test
    fun aRowRoundTrips() {
        val row = TransactionData(
            transactionId = 42, description = "Café & <Bar> 😀", walletId = 3, fromWalletId = -1,
            currencyType = "BTC", amount = 0.12345678, nativeAmount = -1234.5, amountBonus = 0.0,
            transactionType = TransactionType.crypto_purchase, date = LocalDateTime(2024, 2, 29, 23, 59, 1),
        ).apply {
            transactionTypeString = "Kauf"
            transHash = "trs:abc"
            toCurrency = "EUR"
            toAmount = 1e-8
            isOutsideTransaction = true
            notes = ""
            source = "TR"
            party = "iban=AT12|mandate=M1"
        }
        val back = TransactionData().apply { fromXml(row.toXml()) }
        assertEquals(row.toXml(), back.toXml())
        assertEquals("Café & <Bar> 😀", back.description)
        assertEquals(LocalDateTime(2024, 2, 29, 23, 59, 1), back.date)
        assertEquals(TransactionType.crypto_purchase, back.transactionType)
        assertEquals("", back.notes)
    }

    @Test
    fun aRowNamesItsDepotApartFromItsFile() {
        val row = TransactionData(date = LocalDateTime(2025, 1, 1, 8, 0)).apply { source = "blockpit" }
        val xml = row.toXml().replace("</TransactionData>", "<depot>Binance</depot></TransactionData>")
        val read = TransactionData().also { it.fromXml(xml) }
        assertEquals("Binance", Transaction.fromData(read).depot)
        assertEquals("blockpit", Transaction.fromData(read).source)
        // A card row sits on its card, not at an exchange.
        assertEquals("", Transaction.fromData(read, isCard = true).depot)
    }
}
