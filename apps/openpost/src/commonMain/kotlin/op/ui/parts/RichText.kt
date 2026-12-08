package op.ui.parts

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

/** Where `@name` leads on a platform; the platforms without their own handles send it to Telegram. */
internal fun mentionUrl(network: String?, name: String): String = when (network) {
    "vk" -> "https://vk.com/$name"
    "instagram" -> "https://instagram.com/$name"
    "threads" -> "https://www.threads.net/@$name"
    "tiktok" -> "https://www.tiktok.com/@$name"
    "youtube" -> "https://www.youtube.com/@$name"
    "twitter" -> "https://x.com/$name"
    "facebook" -> "https://www.facebook.com/$name"
    else -> "https://t.me/$name"
}

private val TAG = Regex("<(/?)([a-zA-Z][a-zA-Z0-9-]*)([^>]*)>")
private val HREF = Regex("(?i)href\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))")

/** Links in plain text: `https://…`, a bare `t.me/…` and `@name`. */
private val AUTO = Regex("(https?://[^\\s<]*[^\\s<.,:;!?)\\]»\"'])|(?<![\\w/])((?:t\\.me|vk\\.com)/[^\\s<]*[^\\s<.,:;!?)\\]»\"'])|(?<![\\w@/.])@([A-Za-z][A-Za-z0-9_]{2,31})")

private fun decode(s: String): String =
    if ('&' !in s) s
    else s.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&")

/**
 * A post's text the way the platform shows it: the HTML it carries (Telegram's `<b>`, `<i>`, `<u>`, `<s>`, `<code>`,
 * `<a href>`, `<br>`, `<p>`) becomes styles and line breaks, and the links in it — tags, plain URLs and `@name` —
 * open on tap. The text itself, with its tags, stays as it is: this is only how it is drawn.
 */
fun richText(html: String, network: String?, link: Color): AnnotatedString {
    val linkStyle = TextLinkStyles(SpanStyle(color = link))
    val out = buildAnnotatedString {
        val open = mutableListOf<Pair<String, Int>>() // a tag and how many styles it pushed
        var inLink = 0

        fun newline() {
            if (length == 0) return
            val tail = toAnnotatedString().text.takeLast(2)
            if (tail != "\n\n") append('\n')
        }

        fun text(raw: String) {
            val s = decode(raw)
            if (inLink > 0) { append(s); return }
            var at = 0
            AUTO.findAll(s).forEach { m ->
                append(s.substring(at, m.range.first))
                val url = m.groups[1]?.value ?: m.groups[2]?.value?.let { "https://$it" } ?: mentionUrl(network, m.groups[3]!!.value)
                pushLink(LinkAnnotation.Url(url, linkStyle))
                append(m.value)
                pop()
                at = m.range.last + 1
            }
            append(s.substring(at))
        }

        var at = 0
        TAG.findAll(html).forEach { m ->
            text(html.substring(at, m.range.first))
            at = m.range.last + 1
            val closing = m.groups[1]!!.value == "/"
            val name = m.groups[2]!!.value.lowercase()
            val attrs = m.groups[3]!!.value
            when {
                name == "br" -> append('\n')
                closing -> {
                    val i = open.indexOfLast { it.first == name }
                    if (i >= 0) {
                        while (open.size > i) {
                            val (n, pushed) = open.removeAt(open.size - 1)
                            repeat(pushed) { pop() }
                            if (n == "a" && pushed > 0) inLink--
                        }
                    }
                    if (name in setOf("p", "div", "li", "blockquote", "pre", "h1", "h2", "h3", "h4", "h5", "h6")) newline()
                }
                else -> {
                    val style = when (name) {
                        "b", "strong", "h1", "h2", "h3", "h4", "h5", "h6" -> SpanStyle(fontWeight = FontWeight.Bold)
                        "i", "em", "blockquote" -> SpanStyle(fontStyle = FontStyle.Italic)
                        "u", "ins" -> SpanStyle(textDecoration = TextDecoration.Underline)
                        "s", "strike", "del" -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                        "code", "pre" -> SpanStyle(fontFamily = FontFamily.Monospace)
                        "tg-spoiler" -> SpanStyle(background = Color(0x33888888))
                        "span" -> if ("tg-spoiler" in attrs) SpanStyle(background = Color(0x33888888)) else null
                        else -> null
                    }
                    var pushed = 0
                    if (name == "a") {
                        val href = HREF.find(attrs)?.let { h -> h.groups[2]?.value ?: h.groups[3]?.value ?: h.groups[4]?.value }?.let(::decode)
                        if (!href.isNullOrBlank()) { pushLink(LinkAnnotation.Url(href, linkStyle)); pushed++; inLink++ }
                    }
                    if (style != null) { pushStyle(style); pushed++ }
                    if (name == "li") append("• ")
                    if (!attrs.trimEnd().endsWith("/")) open += name to pushed
                    else { repeat(pushed) { pop() }; if (name == "a" && pushed > 0) inLink-- }
                }
            }
        }
        text(html.substring(at))
    }
    // No empty lines at the ends; styles and links stay where they were.
    val start = out.text.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
    val end = out.text.indexOfLast { !it.isWhitespace() } + 1
    return if (end <= start) AnnotatedString("") else out.subSequence(start, end)
}
