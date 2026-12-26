package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.app.E1kvLines
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPdf
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.YearMonth
import kotlinx.io.files.Path
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Surface
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey

/** The iOS platform implementations, against the texts the Android ones write. */
class IosPlatformTest {

    @Test
    fun numbersReadAsOnAndroid() {
        assertEquals("1,234.57", Fmt.number(1234.567, 2, 2, localeTag = "en-US"))
        assertEquals("1.234,57", Fmt.number(1234.567, 2, 2, localeTag = "de-DE"))
        assertEquals("1.234,57", Fmt.number(1234.567, 2, 2, localeTag = "de-AT"))
        assertEquals("12%", Fmt.percent(0.12, localeTag = "en-US"))
        assertEquals("12\u00A0%", Fmt.percent(0.12, localeTag = "de-DE"))
        assertEquals("1234.57", Fmt.fixed(1234.567, 2))
        assertEquals(1234.56, Fmt.parseNumber("1.234,56", "de-DE"))
    }

    @Test
    fun datesReadAsOnAndroid() {
        val day = LocalDate(2024, 2, 8)
        val time = LocalDateTime(2024, 2, 8, 18, 19)
        assertEquals("Feb 8, 2024", Fmt.date(day, localeTag = "en-US"))
        assertEquals("08.02.2024", Fmt.date(day, localeTag = "de-DE"))
        assertEquals("2/8/24", Fmt.date(day, DateStyle.SHORT, "en-US"))
        assertEquals("08.02.24", Fmt.date(day, DateStyle.SHORT, "de-DE"))
        assertEquals("Feb 8, 2024, 6:19 PM", Fmt.dateTime(time, "en-US"))
        assertEquals("08.02.2024, 18:19", Fmt.dateTime(time, "de-DE"))
        assertEquals("März 2026", Fmt.yearMonth(YearMonth(2026, 3), MonthStyle.STANDALONE, "de-DE"))
        assertEquals("Mar 26", Fmt.yearMonth(YearMonth(2026, 3), MonthStyle.AXIS, "en-US"))
        assertEquals("January", Fmt.monthName(1, "en-US"))
    }

    @Test
    fun regionsHaveNames() {
        assertEquals("Deutschland", Fmt.countryName("DE", "de-DE"))
        assertEquals("Germany", Fmt.countryName("DE", Fmt.ENGLISH))
        assertNull(Fmt.countryName("1"))
        assertTrue("AT" in Fmt.isoCountries())
    }

    @Test
    fun aFileKeepsTheTimeItIsGiven() {
        val file = Path(NSTemporaryDirectory(), "platform-test.txt").apply { writeText("x") }
        assertTrue(file.setLastModified(1_700_000_000_000))
        assertEquals(1_700_000_000_000, file.lastModified())
        file.delete()
        assertEquals(0L, file.lastModified())
    }

    @Test
    fun threadsAreToldApart() {
        val here = PlatformThread.current()
        assertTrue(here === PlatformThread.current())
        assertFalse(here === runBlocking(serialDispatcher("platform-test")) { PlatformThread.current() })
    }

    /** With a key outside the Keychain: a bare test binary has no entitlement for it. */
    @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
    @Test
    fun theSecretCipherOpensOnlyItsOwn() {
        val cipher = KeychainSecretCipher(KeychainSecretCipher.ephemeralKey())
        val plain = "a secret with ü and 🛒".encodeToByteArray()
        val sealed = cipher.seal(plain)
        assertContentEquals(plain, cipher.open(sealed))
        val damaged = sealed.copyOf().also { it[it.size - 1] = (it.last() + 1).toByte() }
        assertFailsWith<UnreadableSecretException> { cipher.open(damaged) }
        assertFailsWith<UnreadableSecretException> { KeychainSecretCipher(KeychainSecretCipher.ephemeralKey()).open(sealed) }
    }

    @Test
    fun imagesDecodeAndScale() {
        val png = assertNotNull(Surface.makeRasterN32Premul(8, 4).makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)).bytes
        assertEquals(8, imageCodec.decode(png)?.width)
        assertEquals(16, imageCodec.decode(assertNotNull(imageCodec.scaledPng(png, 16)))?.height)
        assertNull(imageCodec.decode("no image".encodeToByteArray()))
        assertNull(imageCodec.scaledPng(ByteArray(0), 16))
    }

    /** The written PDF read back: both PDF seams at once. */
    @Test
    fun aRenderedPdfReadsBack() {
        val lines = listOf(E1kvLines.ReportLine.Heading("Übersicht"), E1kvLines.ReportLine.Row("Kennzahl 863", "1.234,56"))
        val pdf = E1kvPdf.render(lines)
        assertTrue(PdfText.isPdf(pdf))
        val text = IosPdfText.lines(pdf).joinToString("\n")
        assertTrue("Übersicht" in text && "Kennzahl 863" in text && "1.234,56" in text, text)
        assertFailsWith<Exception> { IosPdfText.lines("%PDF broken".encodeToByteArray()) }
    }

    @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
    @Test
    fun logsAndCachesStayOutOfTheBackup() {
        val files = Path(NSTemporaryDirectory(), "backup-test")
        Path(files, "log").mkdirs()
        Path(files, "stock_prices.json").writeText("{}")
        Path(files, "settings.preferences_pb").writeText("x")
        try {
            IosBackup.exclude(files)
            fun excluded(name: String) = NSURL.fileURLWithPath(Path(files, name).toString())
                .resourceValuesForKeys(listOf(NSURLIsExcludedFromBackupKey), error = null)
                ?.get(NSURLIsExcludedFromBackupKey) as? Boolean
            assertEquals(true, excluded("log"))
            assertEquals(true, excluded("stock_prices.json"))
            assertEquals(false, excluded("settings.preferences_pb"))
        } finally {
            files.deleteRecursively()
        }
    }
}
