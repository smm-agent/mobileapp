package op

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontWeight
import op.ui.parts.richText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RichTextTest {
    private fun links(s: androidx.compose.ui.text.AnnotatedString) =
        s.getLinkAnnotations(0, s.length).map { s.text.substring(it.start, it.end) to (it.item as LinkAnnotation.Url).url }

    @Test
    fun telegramTagsBecomeStyles() {
        val s = richText("<b>RestoApp</b>\nБесплатная система &amp; ещё", "telegram", Color.Blue)
        assertEquals("RestoApp\nБесплатная система & ещё", s.text)
        val bold = s.spanStyles.single { it.item.fontWeight == FontWeight.Bold }
        assertEquals("RestoApp", s.text.substring(bold.start, bold.end))
    }

    @Test
    fun mentionsUrlsAndAnchorsOpen() {
        val s = richText("— Про доставку еды · @pro_dostavku_edy, <a href=\"https://resto.app/x\">сайт</a> и https://t.me/c/1.", "telegram", Color.Blue)
        assertEquals(listOf("@pro_dostavku_edy" to "https://t.me/pro_dostavku_edy", "сайт" to "https://resto.app/x", "https://t.me/c/1" to "https://t.me/c/1"), links(s))
        assertEquals("https://vk.com/pro_dostavku_edy", links(richText("@pro_dostavku_edy", "vk", Color.Blue)).single().second)
    }

    @Test
    fun paragraphsAndEndsAreTidy() {
        val s = richText("<p>Один</p><p>Два<br>три</p>\n", null, Color.Blue)
        assertEquals("Один\nДва\nтри", s.text)
        assertTrue(richText("", null, Color.Blue).text.isEmpty())
    }
}
