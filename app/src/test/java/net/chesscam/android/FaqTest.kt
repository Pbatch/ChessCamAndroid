package net.chesscam.android

import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontWeight
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import net.chesscam.android.ui.FAQ_LINKS
import net.chesscam.android.ui.faqText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FaqTest {
    @Test
    fun `turns tags into bold text and links`() {
        val text = faqText("Tap <b>Record</b>, or see <hf>the model</hf>.")
        assertEquals("Tap Record, or see the model.", text.text)
        val bold = text.spanStyles.single { it.item.fontWeight == FontWeight.Bold }
        assertEquals("Record", text.text.substring(bold.start, bold.end))
        val link = text.getLinkAnnotations(0, text.length).single()
        assertEquals("the model", text.text.substring(link.start, link.end))
        assertEquals(FAQ_LINKS["hf"], (link.item as LinkAnnotation.Url).url)
    }

    @Test
    fun `knows every tag in every language`() {
        val files = File("src/main/res").walk().filter { it.name.startsWith("strings") }.toList()
        assertTrue(files.size > 2)
        for (file in files) {
            val strings = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
                .getElementsByTagName("string")
            for (i in 0 until strings.length) {
                val name = strings.item(i).attributes.getNamedItem("name").nodeValue
                if (!name.startsWith("faq_") && !name.startsWith("app_faq_")) continue
                val text = strings.item(i).textContent
                val unknown = Regex("""<(\w+)>""").findAll(text).map { it.groupValues[1] } - (FAQ_LINKS.keys + "b")
                assertEquals("$name in $file", emptyList<String>(), unknown.toList())
                assertTrue("$name in $file has a tag left over", '<' !in faqText(text).text)
            }
        }
    }
}
