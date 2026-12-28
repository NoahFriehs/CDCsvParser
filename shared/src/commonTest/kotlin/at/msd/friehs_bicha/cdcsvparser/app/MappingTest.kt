package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.fieldLabel
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The mapped import's app side: the profile line, the core preview, the guess and the AI suggestion. */
class MappingTest {

    private val broker = listOf(
        "Datum;Typ;ISIN;Bezeichnung;Stück;Kurs;Betrag;Gebühr;Steuer;Währung;Referenz",
        "02.01.2025;Einzahlung;;;;;1.000,00;;;EUR;R1",
        "03.01.2025;Kauf;IE00B4L5Y983;iShares Core MSCI World;10;80,00;800,00;1,00;;EUR;R2",
        "01.04.2025;Verkauf;IE00B4L5Y983;iShares Core MSCI World;4;90,00;360,00;1,00;10,00;EUR;R4",
        "05.05.2025;Depotgebühr;;;;;5,00;;;EUR;R8",
    )

    private val bank = listOf(
        "Kontoauszug Girokonto",
        "Zeitraum: 01.06.2025 - 30.06.2025",
        "Buchungsdatum;Empfänger;Verwendungszweck;Betrag (EUR)",
        "02.06.2025;Billa;Kartenzahlung;-23,40",
        "05.06.2025;Amazon;\"Kartenzahlung; online\";-1.234,56",
    )

    @Test
    fun profileLineRoundTripsWithEscapes() {
        val p = MappingProfile(
            id = "u1",
            name = "A;B|C=D%E",
            delimiter = '\t',
            decimal = ',',
            dateFormat = "%d.%m.%Y",
            headerRows = 2,
            signature = "datum;betrag",
            columns = mapOf("date" to "Datum", "amount" to "Betrag"),
            kinds = listOf("Kauf" to RowKind.BUY, "x=y" to RowKind.SELL),
            defaultKind = RowKind.DEPOSIT,
            sign = SignMode.BY_KIND,
            target = MappingTarget.CASH,
            bookCash = false,
            verified = false,
            domestic = true,
            extra = mapOf("zz" to "later;field"),
        )
        val line = p.toLine()
        assertEquals(3, line.count { it == ';' })
        assertEquals(p, MappingProfile.fromLine(line))
    }

    @Test
    fun readsTheCoresOwnLine() {
        // As the core's MappedCsv::toLine writes the flatex built-in.
        val line = "MP;flatex-depot;flatex;d=%3B|dc=auto|df=auto|hr=0|mc=1|c.date=Buchtag|c.isin=ISIN|" +
            "c.kind=Buchungsinformationen|c.price=Kurs|c.quantity=Nominal|k.Kauf=BUY|k.Verkauf=SELL|" +
            "k.Ablauf=SELL|k.vorz. KO=SELL|k.Thesaurierung=IGNORE|kd=IGNORE|sg=bykind|cu=EUR|t=securities|cl=0|v=0"
        val p = MappingProfile.fromLine(line)!!
        assertEquals(';', p.delimiter)
        assertNull(p.decimal)
        assertTrue(p.matchByColumns)
        assertEquals("Nominal", p.columns["quantity"])
        assertEquals(RowKind.SELL, p.kinds.first { it.first == "vorz. KO" }.second)
        assertFalse(p.bookCash)
        assertFalse(p.verified)
        assertEquals(SignMode.BY_KIND, p.sign)
    }

    @Test
    fun rejectsMalformedLines() {
        assertNull(MappingProfile.fromLine("MP;u1;Name;d=,|kd=BUY"))            // no date column
        assertNull(MappingProfile.fromLine("MP;u1;Name;c.date=D|k.x=NOPE"))     // unknown kind
        assertNull(MappingProfile.fromLine("MP;bad id;Name;c.date=D"))
        assertNull(MappingProfile.fromLine("MP;u1;;c.date=D"))
        assertNull(MappingProfile.fromLine("L;u1;Name;c.date=D"))
        assertNull(MappingProfile.fromLine("MP;u1;Name"))
    }

    @Test
    fun parsesThePreviewLines() {
        val preview = MappingPreview.parse(
            listOf(
                "SIG;1",
                "HDR;datum%3Bbetrag",
                "ROW;2025-01-03 00:00:00;BUY;IE00B4L5Y983;10;-800;1;0;EUR;iShares %3B Core",
                "ERR;8;date",
                "SUM;7;1;2;1;2025-01-02;2025-05-05",
            ),
        )!!
        assertTrue(preview.matches)
        assertEquals("datum;betrag", preview.header)
        assertEquals(RowKind.BUY, preview.rows.single().kind)
        assertEquals(-800.0, preview.rows.single().cash, 0.0)
        assertEquals("iShares ; Core", preview.rows.single().description)
        assertEquals(MappingPreview.Error(8, "date"), preview.errors.single())
        assertEquals(7, preview.total)
        assertEquals(2, preview.ignored)
        assertEquals("2025-05-05", preview.lastDate)
        assertNull(MappingPreview.parse(listOf("BAD")))
        assertNull(MappingPreview.parse(emptyList()))
    }

    @Test
    fun guessesABrokerExport() {
        val p = MappingGuess.guess(broker, "u1", "Own CSV")
        assertEquals(';', p.delimiter)
        assertEquals(0, p.headerRows)
        assertEquals("Datum", p.columns["date"])
        assertEquals("Betrag", p.columns["amount"])
        assertEquals("Typ", p.columns["kind"])
        assertEquals("ISIN", p.columns["isin"])
        assertEquals("Stück", p.columns["quantity"])
        assertEquals("Gebühr", p.columns["fee"])
        assertEquals("Währung", p.columns["currency"])
        assertEquals("Referenz", p.columns["id"])
        assertEquals(MappingTarget.SECURITIES, p.target)
        // Only magnitudes in the amount column: the kind decides the direction.
        assertEquals(SignMode.BY_KIND, p.sign)
        val kinds = p.kinds.toMap()
        assertEquals(RowKind.DEPOSIT, kinds["Einzahlung"])
        assertEquals(RowKind.BUY, kinds["Kauf"])
        assertEquals(RowKind.SELL, kinds["Verkauf"])
        assertEquals(RowKind.FEE, kinds["Depotgebühr"])
    }

    @Test
    fun guessesABankFileBelowItsTitleBlock() {
        val p = MappingGuess.guess(bank, "u2", "Bank")
        assertEquals(';', p.delimiter)
        assertEquals(2, p.headerRows)
        assertEquals("Buchungsdatum", p.columns["date"])
        assertEquals("Betrag (EUR)", p.columns["amount"])
        assertEquals(MappingTarget.CASH, p.target)
        // No kind column: the sign of the amount decides money in or out.
        assertEquals(RowKind.DEPOSIT, p.defaultKind)
        assertEquals(SignMode.AS_IS, p.sign)
        assertEquals(listOf("02.06.2025", "Billa", "Kartenzahlung", "-23,40"), MappingGuess.split(bank[3], ';'))
        assertEquals("Kartenzahlung; online", MappingGuess.split(bank[4], ';')[2])
    }

    @Test
    fun guessesTheSparkasseStatementColumns() {
        val header = listOf(
            "Buchungsdatum", "Partnername", "Partner IBAN", "BIC/SWIFT", "Partner Kontonummer", "Bankleitzahl",
            "Betrag", "Währung", "Buchungs-Details", "Buchungsreferenz", "Notiz", "Valutadatum",
            "Virtuelle Kartennummer", "Bezahlt mit", "App", "Zahlungsreferenz", "Mandats ID", "Creditor ID",
            "Eigener Kontoname", "Eigene IBAN", "Empfänger-Überprüfung", "Diese IBAN ist registriert auf",
        ).joinToString(";") { "\"$it\"" }
        val row = "\"02.01.2023\";\"Nova Smith\";\"AT099999900077979860\";\"2SKB2SXXX\";\"77979860\";\"99999\";" +
            "\"-1.234,56\";\"EUR\";\"\";\"61750849-5517\";\"\";\"02.01.2023\";\"\";\"\";\"\";\"\";\"\";\"\";" +
            "\"Girokonto\";\"AT989999900000004711\";\"\";\"\""
        val p = MappingGuess.guess(listOf(header, row), "u3", "Giro")
        assertEquals(';', p.delimiter)
        assertEquals(0, p.headerRows)
        // German compounds: "Partnername" holds "name", "Buchungsreferenz" holds "referenz".
        val expected = mapOf(
            "date" to "Buchungsdatum", "name" to "Partnername", "amount" to "Betrag", "currency" to "Währung",
            "description" to "Buchungs-Details", "id" to "Buchungsreferenz", "iban" to "Partner IBAN",
            "mandate" to "Mandats ID", "creditor" to "Creditor ID", "account" to "Eigene IBAN",
        )
        assertEquals(expected, p.columns)
        assertEquals(MappingTarget.CASH, p.target)
        assertEquals(RowKind.DEPOSIT, p.defaultKind)
        assertEquals(SignMode.AS_IS, p.sign)
    }

    @Test
    fun theBankTargetRoundTrips() {
        assertEquals(MappingTarget.BANK, MappingTarget.of("bank"))
        val p = MappingGuess.guess(bank, "u9", "Giro").copy(target = MappingTarget.BANK)
        assertEquals(MappingTarget.BANK, MappingProfile.fromLine(p.toLine())?.target)
    }

    @Test
    fun everyFieldHasItsOwnLabel() {
        assertEquals(MappingProfile.FIELDS.size, MappingProfile.FIELDS.map { fieldLabel(it) }.toSet().size)
    }

    @Test
    fun columnWordsMatchWholeWordsOnly() {
        val columns = MappingGuess.columnsOf(listOf("Kartennummer", "Datum", "EUR Amount"))
        assertNull(columns["kind"])
        assertEquals("EUR Amount", columns["amount"])
    }

    @Test
    fun scramblingKeepsTheShape() {
        val text = "02.01.2025;Kauf;IE00B4L5Y983;1.000,00"
        val scrambled = MappingSuggest.scramble(text, Random(7))
        assertEquals(text.length, scrambled.length)
        assertEquals(text.map { it.isDigit() }, scrambled.map { it.isDigit() })
        assertEquals(text.filterNot { it.isDigit() }, scrambled.filterNot { it.isDigit() })
        assertNotEquals(text, scrambled)
        val prompt = MappingSuggest.userPrompt(bank, 2, scrambled = false)
        assertTrue(prompt.endsWith(bank.joinToString("\n")))
    }

    @Test
    fun readsASuggestion() {
        val base = MappingGuess.guess(broker, "u1", "Mine")
        val reply = """
            <think>the columns look German</think>
            ```json
            {"delimiter": ";", "decimal": ",", "dateFormat": "%d.%m.%Y", "headerRows": 0,
             "columns": {"date": "Datum", "amount": "betrag", "quantity": "Stück", "kind": "Typ", "bogus": "Datum",
                         "isin": "NoSuchColumn"},
             "kinds": {"Kauf": "BUY", "Verkauf": "SELL", "Einzahlung": "DEPOSIT", "Depotgebühr": "NOPE"},
             "defaultKind": "IGNORE", "sign": "bykind", "currency": "eur", "target": "securities", "bookCash": true}
            ```
        """.trimIndent()
        val p = MappingSuggest.parseReply(reply, base, broker)!!
        assertEquals("u1", p.id)
        assertEquals("Mine", p.name)
        assertEquals(',', p.decimal)
        assertEquals("%d.%m.%Y", p.dateFormat)
        // Names are matched to the real header cells; unknown fields and columns drop out.
        assertEquals(mapOf("date" to "Datum", "amount" to "Betrag", "quantity" to "Stück", "kind" to "Typ"), p.columns)
        // "NOPE" is no kind: the guessed one of that word stays.
        assertEquals(4, p.kinds.size)
        assertEquals(RowKind.FEE, p.kinds.toMap()["Depotgebühr"])
        assertEquals(SignMode.BY_KIND, p.sign)
        assertEquals("EUR", p.currency)

        assertNull(MappingSuggest.parseReply("I cannot help with that.", base, broker))
        assertNull(MappingSuggest.parseReply("{not json", base, broker))
        // A reply without a date column keeps the guessed columns.
        assertEquals(base.columns, MappingSuggest.parseReply("""{"columns": {"amount": "Betrag"}}""", base, broker)!!.columns)
    }

    @Test
    fun aSavedProfileEditsWithoutItsFile() {
        val saved = MappingProfile(
            id = "u1", name = "Bank", delimiter = ';', headerRows = 2,
            signature = "Datum;Betrag;Art;Text",
            columns = mapOf("date" to "Datum", "amount" to "Betrag"),
            kinds = listOf("Kauf" to RowKind.BUY),
        )
        val lines = MappingGuess.linesOf(saved)
        assertEquals(listOf("", "", "Datum;Betrag;Art;Text"), lines)
        // Every column of the saved header stays pickable, not only the mapped ones.
        assertEquals(listOf("Datum", "Betrag", "Art", "Text"), MappingGuess.headerCells(lines, saved))
        // Without a signature the mapped column names stand in.
        assertEquals(listOf("Datum", "Betrag"), MappingGuess.headerCells(MappingGuess.linesOf(saved.copy(signature = "")), saved))
    }

    @Test
    fun startFromCopiesTheTemplateButKeepsTheIdAndTheFoundHeader() {
        val current = MappingProfile(id = "u9", name = "Mine", signature = "a,b")
        val template = MappingProfile(
            id = "flatex", name = "flatex", delimiter = ';', decimal = ',',
            columns = mapOf("date" to "Valuta"), target = MappingTarget.SECURITIES, domestic = true,
        )
        val next = MappingGuess.startFrom(current, template)
        assertEquals("u9", next.id)
        assertEquals("a,b", next.signature)
        assertEquals("flatex", next.name)
        assertEquals(';', next.delimiter)
        assertEquals(mapOf("date" to "Valuta"), next.columns)
        assertTrue(next.domestic)
    }

    @Test
    fun taxAndFeeWordsWinOverTheIncomeTheyNameAndATransferIsNoIncome() {
        for (w in listOf("Kapitalertragsteuer", "Zinsabschlagsteuer", "Dividend tax", "Withholding tax on interest"))
            assertEquals(RowKind.TAX, MappingGuess.kindOf(w), w)
        for (w in listOf("Kaufgebühr", "Interest fee")) assertEquals(RowKind.FEE, MappingGuess.kindOf(w), w)
        for (w in listOf("Übertrag", "Depotübertrag", "Uebertrag")) assertEquals(null, MappingGuess.kindOf(w), w)
        for (w in listOf("Ertrag", "Erträgnis Ertragsgutschrift", "Fondsertrag")) assertEquals(RowKind.DIVIDEND, MappingGuess.kindOf(w), w)
        assertEquals(RowKind.BUY, MappingGuess.kindOf("Kauf"))
        assertEquals(RowKind.SELL, MappingGuess.kindOf("Verkauf"))
    }

    @Test
    fun aDateColumnIsNeverTheAmount() {
        val n26 = "Booking Date,Value Date,Partner Name,Partner Iban,Type,Payment Reference,Account Name,Amount (EUR),Original Amount,Original Currency,Exchange Rate"
        val columns = MappingGuess.columnsOf(MappingGuess.split(n26, ','))
        assertEquals("Amount (EUR)", columns["amount"])
        assertTrue(columns["currency"] != "Original Currency", "$columns")
        assertEquals("Amount EUR", MappingGuess.columnsOf(listOf("Booking date", "Value date", "Text", "Amount EUR"))["amount"])
    }

    /** The model saw five rows; the guess read the whole file. */
    @Test
    fun anAiReplyKeepsTheKindsItDidNotSee() {
        val base = MappingProfile(
            id = "u1", name = "Mine",
            kinds = listOf("Kauf" to RowKind.DEPOSIT, "Verkauf" to RowKind.SELL),
        )
        val p = MappingSuggest.parseReply("""{"kinds": {"Kauf": "BUY", "": "IGNORE"}}""", base, emptyList())!!
        assertEquals(mapOf("Kauf" to RowKind.BUY, "Verkauf" to RowKind.SELL), p.kinds.toMap())
    }

    /** The core books a word by the exact rule, then by the longest rule word it contains. */
    @Test
    fun theShownKindIsTheOneTheCoreBooks() {
        val p = MappingProfile(
            id = "u1", name = "Mine", defaultKind = RowKind.IGNORE,
            kinds = listOf("Überweisung" to RowKind.WITHDRAWAL, "in" to RowKind.DEPOSIT, "SEPA Einzug" to RowKind.FEE),
        )
        assertEquals(RowKind.WITHDRAWAL, MappingGuess.shownKind(p, "SEPA Überweisung"))
        assertEquals(RowKind.WITHDRAWAL, MappingGuess.shownKind(p, "Überweisung"))
        assertEquals(RowKind.DEPOSIT, MappingGuess.shownKind(p, "Zinsen"))
        assertEquals(RowKind.FEE, MappingGuess.shownKind(p, "sepa einzug"))
        assertEquals(RowKind.IGNORE, MappingGuess.shownKind(p, "Kauf"))
    }

    @Test
    fun aReplyThatCorrectsTheHeaderLineKeepsItsColumns() {
        val lines = listOf("Datum;Betrag;Art", "02.06.2025;5,00;Kauf;", "03.06.2025;6,00;Kauf;")
        // As if the header line had been set by hand to the first booking.
        val base = MappingGuess.guess(lines, "u1", "Mine").copy(headerRows = 1, columns = emptyMap())
        val p = MappingSuggest.parseReply(
            """{"delimiter": ";", "headerRows": 0, "columns": {"date": "Datum", "amount": "Betrag", "kind": "Art"}}""", base, lines,
        )!!
        assertEquals(0, p.headerRows)
        assertEquals(mapOf("date" to "Datum", "amount" to "Betrag", "kind" to "Art"), p.columns)
        // A reply with a wrong header line but right names keeps the line they are on.
        val right = base.copy(headerRows = 0, columns = mapOf("date" to "Datum"))
        val q = MappingSuggest.parseReply("""{"headerRows": 2, "columns": {"date": "Datum", "amount": "Betrag"}}""", right, lines)!!
        assertEquals(0, q.headerRows)
        assertEquals(mapOf("date" to "Datum", "amount" to "Betrag"), q.columns)
    }

    @Test
    fun rowsWithACellMoreThanTheHeaderDoNotPassForIt() {
        val p = MappingGuess.guess(listOf("Datum;Betrag;Art", "02.06.2025;5,00;Kauf;", "03.06.2025;6,00;Kauf;"), "u1", "Mine")
        assertEquals(0, p.headerRows)
        assertEquals(mapOf("date" to "Datum", "amount" to "Betrag", "kind" to "Art"), p.columns)
        assertEquals(listOf("Kauf"), MappingGuess.kindWords(listOf("Datum;Betrag;Art", "02.06.2025;5,00;Kauf;"), p))
        // A title that names a day is no header.
        assertEquals(1, MappingGuess.guess(listOf("Kontoauszug Datum: 01.06.2025", "Datum;Betrag;Art", "02.06.2025;5,00;Kauf"), "u1", "Mine").headerRows)
    }

    @Test
    fun aReplyThatFitsNoHeaderLeavesTheFormatAlone() {
        val lines = listOf("Datum;Betrag;Art", "02.06.2025;5,00;Kauf")
        val base = MappingGuess.guess(lines, "u1", "Mine")
        val p = MappingSuggest.parseReply("""{"delimiter": ",", "headerRows": 1, "columns": {"date": "Date"}}""", base, lines)!!
        assertEquals(listOf<Any?>(';', 0, base.columns), listOf(p.delimiter, p.headerRows, p.columns))
    }

    @Test
    fun onlyWhatTheCoreTakesCanBeSaved() {
        val p = MappingProfile(id = "u1", name = "Mine", columns = mapOf("date" to "Datum"))
        assertTrue(p.savable)
        assertTrue(p.copy(dateFormat = "%d.%m.%Y").savable)
        assertFalse(p.copy(dateFormat = "dd.MM.yyyy").savable)
        assertFalse(p.copy(currency = " ").savable)
        assertFalse(p.copy(name = "").savable)
        assertFalse(p.copy(columns = emptyMap()).savable)
    }

    @Test
    fun aLookAtTheCardTargetLeavesTheMoneyMovementsOn() {
        val p = MappingProfile(id = "u1", name = "Mine", bookCash = true)
        assertTrue(p.withTarget(MappingTarget.CARD).withTarget(MappingTarget.CASH).bookCash)
        assertFalse(p.copy(bookCash = false).withTarget(MappingTarget.CASH).bookCash)
    }

    @Test
    fun anAmountIsNegativeHoweverItsMinusIsWritten() {
        val profile = MappingProfile(id = "u", name = "n", delimiter = ';', columns = mapOf("date" to "Date", "amount" to "Amount"))
        for (amount in listOf("-5", "5-", "(5)", "€ -12,00", "\u221212,00", "EUR \u22125")) {
            assertTrue(MappingGuess.hasNegativeAmounts(listOf("Date;Amount", "2026-01-01;$amount"), profile), amount)
        }
        for (amount in listOf("5", "€ 12,00", "", "-", "\u2212")) {
            assertFalse(MappingGuess.hasNegativeAmounts(listOf("Date;Amount", "2026-01-01;$amount"), profile), amount)
        }
    }

    @Test
    fun theModelKnowsTheBankTargetAndThatDigitsAreRandom() {
        assertTrue("\"bank\"" in MappingSuggest.SYSTEM)
        val lines = listOf("Date;Amount", "03/04/2025;5")
        assertTrue("random" in MappingSuggest.userPrompt(lines, 0, scrambled = true))
        assertFalse("random" in MappingSuggest.userPrompt(lines, 0, scrambled = false))
    }

    private val twoHeads = listOf("Datum;Betrag", "Buchungsdatum;Betrag;Art;Name", "01.02.2025;5,00;Kauf;A", "02.02.2025;7,00;Verkauf;B")

    @Test
    fun anotherHeaderLineIsGuessedAgain() {
        val wrong = MappingGuess.guess(twoHeads, "id", "name")
        assertEquals(0, wrong.headerRows)
        val right = MappingGuess.reread(twoHeads, wrong, headerRows = 1)
        assertEquals(mapOf("date" to "Buchungsdatum", "amount" to "Betrag", "kind" to "Art", "name" to "Name"), right.columns)
        assertEquals(SignMode.BY_KIND, right.sign)
        assertEquals(RowKind.IGNORE, right.defaultKind)
        assertEquals(mapOf("Kauf" to RowKind.BUY, "Verkauf" to RowKind.SELL), right.kinds.toMap())
        assertEquals(wrong, MappingGuess.reread(twoHeads, right, headerRows = 0))
    }

    @Test
    fun whatTheUserSetStaysWhenTheHeaderLineMoves() {
        val set = MappingGuess.guess(twoHeads, "id", "name")
            .copy(sign = SignMode.AS_IS, target = MappingTarget.SECURITIES, defaultKind = RowKind.CARD, kinds = listOf("Kauf" to RowKind.FEE))
            .let { it.copy(columns = it.columns + ("description" to "Name")) }
        val moved = MappingGuess.reread(twoHeads, set, headerRows = 1)
        assertEquals(MappingTarget.SECURITIES, moved.target)
        assertEquals(RowKind.CARD, moved.defaultKind)
        assertEquals("Name", moved.columns["description"])
        assertEquals(mapOf("Kauf" to RowKind.FEE, "Verkauf" to RowKind.SELL), moved.kinds.toMap())
    }

    @Test
    fun anotherSeparatorIsGuessedAgain() {
        val commas = listOf("Date,Amount,Type", "2025-01-02,5.00,Buy")
        val wrong = MappingGuess.reread(commas, MappingGuess.guess(commas, "id", "name"), delimiter = ';')
        assertEquals(';', wrong.delimiter)
        val right = MappingGuess.reread(commas, wrong, delimiter = ',')
        assertEquals(MappingGuess.guess(commas, "id", "name"), right)
    }
}
