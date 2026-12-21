package at.msd.friehs_bicha.cdcsvparser

import android.util.Xml
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.msd.friehs_bicha.cdcsvparser.transactions.RowXml
import java.io.StringWriter
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser

/**
 * [RowXml] against the platform's XML serializer and pull parser it
 * replaced: the same bytes out, the same field texts in. The JVM tests
 * cannot see the platform's (KXml) behaviour.
 */
@RunWith(AndroidJUnit4::class)
class RowXmlParityCheck {

    private val texts = listOf(
        "", "plain", "H&M <b> \"q\" 'a'", "line\nbreak\ttab\rcr\r\nboth", "Café ß €", "x😀y",
        "]]> and ]]", "&amp; already", "  spaced  ",
    )

    private fun platformWrite(fields: List<Pair<String, String>>): String {
        val serializer = Xml.newSerializer()
        val writer = StringWriter()
        serializer.setOutput(writer)
        serializer.startDocument("UTF-8", true)
        serializer.startTag("", "R")
        for ((name, text) in fields) {
            serializer.startTag("", name)
            serializer.text(text)
            serializer.endTag("", name)
        }
        serializer.endTag("", "R")
        serializer.endDocument()
        return writer.toString()
    }

    private fun platformRead(xml: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val parser = Xml.newPullParser()
        parser.setInput(xml.reader())
        var tag = ""
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> tag = parser.name
                XmlPullParser.END_TAG -> tag = ""
                XmlPullParser.TEXT -> if (tag.isNotEmpty()) out += tag to parser.text
            }
            event = parser.next()
        }
        return out
    }

    private fun rowXmlRead(xml: String) =
        mutableListOf<Pair<String, String>>().also { out -> RowXml.read(xml) { name, text -> out += name to text } }

    private fun outcome(block: () -> Any): String = runCatching { block().toString() }.getOrElse { "threw" }

    @Test
    fun writesWhatThePlatformSerializerWrote() {
        texts.forEach { text ->
            assertEquals(text, platformWrite(listOf("a" to text, "b" to "")), RowXml.write("R", listOf("a" to text, "b" to "")))
        }
        listOf("x\u0001", "￾", "\uDE00", "\uD83Dx", "end\uD83D").forEach { bad ->
            assertEquals(bad, outcome { platformWrite(listOf("a" to bad)) }, outcome { RowXml.write("R", listOf("a" to bad)) })
        }
    }

    @Test
    fun readsWhatThePlatformParserRead() {
        val inputs = texts.map { RowXml.write("R", listOf("a" to it, "b" to "")) } + listOf(
            "<TransactionData>\n\t<transactionId>7</transactionId>\n\t<notes/>\n\t" +
                "<description>H&amp;M &lt;&gt; &quot;a&apos;</description>\n</TransactionData>\n\n",
            "<R><a>x&#128512;y&#xE9;<![CDATA[<raw>]]>z<!-- c -->w</a></R>",
            "<R><a>x<b>y</b>z</a><c k=\"1/\"/>t</R>",
            "<R><a>1\r\n2\r3</a></R>",
        )
        inputs.forEach { xml -> assertEquals(xml, platformRead(xml), rowXmlRead(xml)) }
        listOf("<R><a>&nbsp;</a></R>", "<R><a>& b</a></R>").forEach { bad ->
            assertEquals(bad, outcome { platformRead(bad) }, outcome { rowXmlRead(bad) })
        }
    }
}
