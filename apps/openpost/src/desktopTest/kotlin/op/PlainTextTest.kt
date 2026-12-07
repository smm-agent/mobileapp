package op

import op.ui.parts.plainText
import kotlin.test.Test
import kotlin.test.assertEquals

class PlainTextTest {
    @Test
    fun aPreviewShowsNoTags() {
        assertEquals("RestoApp 2.5 уже доступна — к новогодним праздникам\nВторой абзац", plainText("<p><b>RestoApp 2.5</b> уже доступна — к новогодним праздникам</p><p>Второй абзац</p>"))
        assertEquals("a\nb & <c>", plainText("a<br/>b &amp; &lt;c&gt;"))
        assertEquals("Просто текст", plainText("Просто текст"))
    }
}
