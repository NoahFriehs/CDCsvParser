package at.msd.friehs_bicha.cdcsvparser

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * The shared texts (composeResources) next to the app's Android-only ones.
 * Android lint's MissingTranslation does not read composeResources, and the
 * resource library formats differently from Android: it substitutes only
 * positional `%N$s` / `%N$d`, never unescapes `%%`, and only unescapes
 * `\n`, `\t`, `\\` and `\uXXXX`. These checks keep the files inside that.
 */
class StringKeysParityTest {

    private class Entry(val kind: String, val texts: List<String>, val translatable: Boolean)

    private fun load(path: String): Map<String, Entry> {
        val file = listOf(File(path), File("..", path)).firstOrNull { it.isFile }
            ?: error("$path not found from ${File(".").absolutePath}")
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val out = LinkedHashMap<String, Entry>()
        val nodes = root.childNodes
        for (i in 0 until nodes.length) {
            val e = nodes.item(i) as? Element ?: continue
            val texts = when (e.tagName) {
                "string" -> listOf(e.textContent)
                else -> e.getElementsByTagName("item").let { items -> (0 until items.length).map { items.item(it).textContent } }
            }
            val name = e.getAttribute("name")
            assertTrue("duplicate key $name in $path", out.put(name, Entry(e.tagName, texts, e.getAttribute("translatable") != "false")) == null)
        }
        return out
    }

    private val en = load("shared/src/commonMain/composeResources/values/strings.xml")
    private val de = load("shared/src/commonMain/composeResources/values-de/strings.xml")
    private val appEn = load("app/src/main/res/values/strings.xml")
    private val appDe = load("app/src/main/res/values-de/strings.xml")

    @Test
    fun everyTranslatableTextHasBothLanguages() {
        val translatable = en.filterValues { it.translatable }.keys
        assertEquals("German texts missing", emptySet<String>(), translatable - de.keys)
        assertEquals("German texts without an English one", emptySet<String>(), de.keys - en.keys)
        val fixed = en.filterValues { !it.translatable }.keys
        assertEquals("untranslatable texts also in German", emptySet<String>(), fixed intersect de.keys)
        for ((key, e) in de) {
            assertEquals("kind of $key", en.getValue(key).kind, e.kind)
            if (e.kind == "string-array") assertEquals("item count of $key", en.getValue(key).texts.size, e.texts.size)
        }
    }

    @Test
    fun aTextThatSaysTapHasOneThatSaysClick() {
        // The export guides speak of apps on the phone; no PC has the cloud backup.
        fun phoneOnly(key: String) = key.startsWith("guide") || key.startsWith("cloud_")
        val tap = Regex("\\b(tap|tippen|antippen)\\b", RegexOption.IGNORE_CASE)
        for (texts in listOf(en, de)) {
            val taps = texts.filter { (key, e) -> !phoneOnly(key) && e.kind != "string-array" && e.texts.any(tap::containsMatchIn) }.keys
            assertEquals("without a text for the mouse", emptySet<String>(), taps.filter { it + "_pc" !in texts }.toSet())
        }
    }

    @Test
    fun bothLanguagesUseTheSamePlaceholders() {
        for ((key, e) in de) {
            val enArgs = en.getValue(key).texts.flatMap { placeholders(it) }.toSet()
            val deArgs = e.texts.flatMap { placeholders(it) }.toSet()
            assertEquals("placeholders of $key", enArgs, deArgs)
        }
    }

    @Test
    fun onlyFormatsTheLibrarySubstitutes() {
        for ((file, texts) in listOf("en" to en, "de" to de)) {
            for ((key, e) in texts) {
                for (t in e.texts) {
                    assertTrue("$file $key: %% shows literally, write %", !t.contains("%%"))
                    assertTrue("$file $key: only %N\$s / %N\$d are filled", !Regex("""%\d+\$[^sd]""").containsMatchIn(t))
                    if (key !in LITERAL_PERCENT_PATTERNS) {
                        assertTrue("$file $key: unnumbered %s / %d stays unfilled", !Regex("""%[sd]\b""").containsMatchIn(t))
                        assertTrue("$file $key: %.Nf is not filled", !Regex("""%\.?\d*f\b""").containsMatchIn(t))
                    }
                    assertTrue("$file $key: the quotes around it are shown", !(t.length > 1 && t.startsWith('"') && t.endsWith('"')))
                    assertTrue("$file $key: Android escape left (\\' / \\\")", !t.contains("\\'") && !t.contains("\\\""))
                }
            }
        }
    }

    @Test
    fun sharedTextsAreNotAlsoAppTexts() {
        // The app keeps only what its manifest, widgets and notifications
        // read; a text in both places must say the same.
        for ((app, shared) in listOf(appEn to en, appDe to de)) {
            for (key in app.keys intersect shared.keys) {
                assertTrue("$key is in both places but not in DUPLICATED", key in DUPLICATED)
                assertEquals("$key differs between the app and the shared texts", androidText(app.getValue(key).texts.single()), shared.getValue(key).texts.single())
            }
        }
        val appTranslatable = appEn.filterValues { it.translatable }.keys
        assertEquals("app texts missing in German", appTranslatable, appDe.keys)
    }

    private fun placeholders(text: String) = Regex("""%\d+\$[sd]""").findAll(text).map { it.value }.toList()

    private fun androidText(raw: String) = raw.replace("\\'", "'").replace("\\\"", "\"")

    private companion object {
        /** Texts that show a literal date pattern, never filled. */
        val LITERAL_PERCENT_PATTERNS = setOf("mapping_date_format")

        /** Read by both the in-app screens and an Android-only XML (manifest, widget preview). */
        val DUPLICATED = setOf("app_name", "cdcsvparser", "networth_title", "summary_delta_basis_day")
    }
}
