package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import java.io.File
import java.nio.file.Files
import java.util.Locale
import kotlinx.datetime.LocalDate
import kotlin.test.assertTrue

/** The app over the real core in a new folder. One per process (`desktopAppTest` forks per class): the app's singletons are filled once. */
internal class RealCore {
    /** An umlaut and a blank: a user's folder can have both. */
    val folder = File(Files.createTempDirectory("cdcsv").toFile(), "Datenträger für Müller")

    init {
        Locale.setDefault(Locale.GERMANY)
        // A fixed rate: the start's own price pass may or may not reach the network.
        FiatCash.rateLookup = { if (it == "USD") USD_RATE else null }
        FiatCash.dailyLookup = { if (it == "USD") listOf(LocalDate(2025, 12, 1).toEpochDays() to USD_RATE) else null }
        DesktopApp.start(folder, debug = true)
        assertTrue(CoreService.isCoreInitialized, "the core library did not load")
    }

    fun import(name: String, text: String, mode: Int) {
        File(folder, name).writeText(text)
        assertTrue(CoreService.importFileBlocking(name, mode), "$name was not imported")
        settle()
    }

    /** As new: no model, no entries, no file. */
    fun empty() {
        CoreService.clearCoreState()
        ImportPrefs.modelFiles = emptyList()
        folder.listFiles { file -> file.extension == "csv" }.orEmpty().forEach { it.delete() }
    }

    /** Behind every job asked for so far; a job can ask for one more. */
    fun settle() = repeat(4) { CoreService.onCoreThread { } }

    companion object {
        const val USD_RATE = 0.9
        const val BLOCKPIT = 5
        const val MAPPED = 3
        private const val HEADER = "Date (UTC);Integration Name;Label;Outgoing Asset;Outgoing Amount;Incoming Asset;Incoming Amount;" +
            "Fee Asset (optional);Fee Amount (optional);Comment (optional);Trx. ID (optional);Source Type;Source Name"

        /** A BlockPit export of [rows]: "label;out asset;out amount;in asset;in amount", one a day from 1 January 2026. */
        fun blockPit(vararg rows: String): String = (listOf(HEADER) + rows.mapIndexed { i, row ->
            "${(i + 1).toString().padStart(2, '0')}.01.2026 10:00:00;Kraken;$row;;;;t$i;API;Kraken"
        }).joinToString("\n")

        private const val BANK_HEADER = "\"Buchungsdatum\";\"Partnername\";\"Partner IBAN\";\"BIC/SWIFT\";\"Partner Kontonummer\";\"Bankleitzahl\";" +
            "\"Betrag\";\"Währung\";\"Buchungs-Details\";\"Buchungsreferenz\";\"Notiz\";\"Valutadatum\";\"Virtuelle Kartennummer\";\"Bezahlt mit\";" +
            "\"App\";\"Zahlungsreferenz\";\"Mandats ID\";\"Creditor ID\";\"Eigener Kontoname\";\"Eigene IBAN\";\"Empfänger-Überprüfung\";" +
            "\"Diese IBAN ist registriert auf\""

        /** A statement of the Sparkasse (its mapping is built in) of [rows]: partner to amount as written, one a day from 1 January 2026. */
        fun bank(vararg rows: Pair<String, String>): String = (listOf(BANK_HEADER) + rows.mapIndexed { i, (partner, amount) ->
            val day = "${(i + 1).toString().padStart(2, '0')}.01.2026"
            listOf(day, partner, "", "", "", "", amount, "EUR", "", "ref-$i", "", day, "", "", "", "", "", "", "Girokonto", "AT989999900000004711", "", "")
                .joinToString(";") { "\"$it\"" }
        }).joinToString("\n")
    }
}
