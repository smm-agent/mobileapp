package op.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessageCircle
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.Share2
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Text
import op.i18n.tr
import op.theme.Type
import op.ui.kit.NetInfo
import op.ui.parts.Avatar
import op.ui.parts.NetBadge
import op.ui.kit.RemoteImage
import androidx.compose.foundation.text.BasicText
import op.ui.parts.plainText
import openpost.data.Publication
import openpost.data.Variant

/*
 * Макеты предпросмотра «как покажет площадка» для тех, что у сайта OpenPost уже есть: Threads, Bluesky, Instagram,
 * Facebook, Hacker News, dev.to и статья. Нарисованы по скриншотам самих площадок, без их логотипов (значок —
 * `NetBadge`). Сверять с сайтом: web/src/components/v2/preview/platforms.tsx.
 */

private val Ink = Color(0xFF0F1419)
private val Muted = Color(0xFF6B7280)
private val Line = Color(0xFFE5E7EB)

/** Площадки, у которых в приложении есть свой макет ленты (для формата «пост»). */
internal val FEED_PREVIEWS = setOf("threads", "bluesky", "instagram", "facebook", "hackernews", "devto")

/** Видео у них — вертикальный ролик на весь экран (Reels и подобное), а не вложение поста. */
internal val VIDEO_FIRST_NETS = setOf("youtube", "tiktok", "instagram", "facebook", "rutube")

private fun cut(text: String, at: Int) = if (text.length <= at) text else text.take(at).trimEnd() + "…"

@Composable
private fun Media(conn: String, v: Variant, ratio: Float, shape: RoundedCornerShape, modifier: Modifier = Modifier) {
    val poster = v.video?.previewUrl ?: v.media.firstOrNull { it.isImage }?.url
    if (poster == null && v.video == null) return
    Box(modifier.fillMaxWidth().aspectRatio(ratio).clip(shape).background(Color(0xFFEEF0F3)).border(1.dp, Line, shape)) {
        if (poster != null) RemoteImage(conn, poster, Modifier.fillMaxWidth().aspectRatio(ratio))
        if (v.video != null) Box(Modifier.align(Alignment.Center).size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
            Icon(Lucide.Play, null, size = 22.dp, tint = Color.White)
        }
    }
}

@Composable
private fun Actions(vararg icons: androidx.compose.ui.graphics.vector.ImageVector) {
    Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) { icons.forEach { Icon(it, null, size = 20.dp, tint = Muted) } }
}

/** Threads: чёрный и белый, аватар слева, имя и текст в колонке, значки действий. */
@Composable
internal fun ThreadsPreview(conn: String, v: Variant, project: String, when_: String, modifier: Modifier, open: Modifier) {
    val shape = RoundedCornerShape(16.dp)
    val name = v.account?.name ?: project
    Row(modifier.clip(shape).background(Color.White).border(1.dp, Line, shape).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Avatar(name, 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name.substringBefore(" ("), style = Type.bodyMedium.copy(fontWeight = FontWeight.Bold), color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(when_, style = Type.caption, color = Muted)
            }
            PostText(v, style = Type.bodyMedium, color = Ink, link = Color(0xFF0A66C2))
            Media(conn, v, 4f / 5f, RoundedCornerShape(12.dp), open)
            Actions(Lucide.Heart, Lucide.MessageCircle, Lucide.Share2, Lucide.Send)
            Text(tr("до 500 знаков, ссылка — отдельной строкой"), style = Type.caption, color = Muted)
        }
    }
}

/** Bluesky: белая карточка, имя, @адрес, текст, вложение с тонкой рамкой, четыре действия. */
@Composable
internal fun BlueskyPreview(conn: String, v: Variant, project: String, when_: String, modifier: Modifier, open: Modifier) {
    val shape = RoundedCornerShape(12.dp)
    val name = v.account?.name ?: project
    Column(modifier.clip(shape).background(Color.White).border(1.dp, Line, shape).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(name, 40.dp)
            Column {
                Text(name.substringBefore(" ("), style = Type.bodyMedium.copy(fontWeight = FontWeight.Bold), color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(name.substringAfter("@", "").substringBefore(" (").let { if (it.isEmpty()) when_ else "@$it · $when_" }, style = Type.caption, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        PostText(v, style = Type.bodyMedium, color = Ink, link = Color(0xFF1185FE))
        Media(conn, v, 16f / 9f, RoundedCornerShape(10.dp), open)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(28.dp)) { listOf(Lucide.MessageCircle, Lucide.Share2, Lucide.Heart).forEach { Icon(it, null, size = 18.dp, tint = Muted) } }
    }
}

/** Instagram: шапка с именем, квадрат, действия, подпись, свёрнутая на 125 знаках. */
@Composable
internal fun InstagramPreview(conn: String, v: Variant, project: String, modifier: Modifier, open: Modifier) {
    val shape = RoundedCornerShape(12.dp)
    val name = (v.account?.name ?: project).substringBefore(" (")
    val text = plainText(v.content)
    Column(modifier.clip(shape).background(Color.White).border(1.dp, Line, shape), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            NetBadge("instagram", 30.dp)
            Text(name, style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Media(conn, v, 1f, RoundedCornerShape(0.dp), open)
        Row(Modifier.padding(horizontal = 12.dp)) { Actions(Lucide.Heart, Lucide.MessageCircle, Lucide.Send) }
        BasicText(
            androidx.compose.ui.text.buildAnnotatedString {
                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)); append(name); pop(); append("  "); append(cut(text, 125))
                if (text.length > 125) { pushStyle(androidx.compose.ui.text.SpanStyle(color = Muted)); append(" ${tr("ещё")}"); pop() }
            },
            Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), style = Type.bodyMedium.copy(color = Ink),
        )
    }
}

/** Facebook: шапка, текст, картинка, строка «Нравится · Коммент. · Поделиться». */
@Composable
internal fun FacebookPreview(conn: String, v: Variant, project: String, when_: String, modifier: Modifier, open: Modifier) {
    val shape = RoundedCornerShape(10.dp)
    val name = (v.account?.name ?: project).substringBefore(" (")
    Column(modifier.clip(shape).background(Color.White).border(1.dp, Line, shape)) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            NetBadge("facebook", 36.dp)
            Column {
                Text(name, style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(when_, style = Type.caption, color = Muted)
            }
        }
        PostText(v, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), Type.bodyMedium, Ink, Color(0xFF1877F2))
        Media(conn, v, 1.91f, RoundedCornerShape(0.dp), Modifier.padding(top = 8.dp).then(open))
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(tr("Нравится"), tr("Коммент."), tr("Поделиться")).forEach { Text(it, style = Type.caption.copy(fontWeight = FontWeight.SemiBold), color = Muted, maxLines = 1) }
        }
    }
}

/** Hacker News: оранжевая полоса, заголовок со ссылкой, строка «баллы · автор · комментарии». */
@Composable
internal fun HackerNewsPreview(v: Variant, project: String, modifier: Modifier) {
    val title = v.currentRevision?.title?.takeIf { it.isNotBlank() } ?: plainText(v.content).lineSequence().firstOrNull().orEmpty()
    val rest = plainText(v.content).lines().drop(if (v.currentRevision?.title.isNullOrBlank()) 1 else 0).joinToString("\n").trim()
    Column(modifier.background(Color(0xFFF6F6EF)).border(1.dp, Line)) {
        Box(Modifier.fillMaxWidth().background(Color(0xFFFF6600)).padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text("Hacker News   new | past | comments | ask | show | submit", style = Type.caption.copy(fontWeight = FontWeight.Bold), color = Color.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("1.", style = Type.caption, color = Muted)
                Text("▲", style = Type.caption, color = Muted)
                Text(title.ifBlank { tr("Заголовок") }, style = Type.bodyMedium, color = Color.Black)
            }
            Text("1 point by ${(v.account?.name ?: project).substringBefore(" (")} 1 hour ago | 0 comments", style = Type.caption, color = Muted)
            if (rest.isNotBlank()) Text(cut(rest, 400), Modifier.padding(top = 6.dp), style = Type.bodyMedium, color = Color.Black)
        }
        Text(tr("заголовок до 80 знаков; ссылка или текст, не оба сразу"), Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp), style = Type.caption, color = Muted)
    }
}

/** dev.to и статья вообще: обложка 1000×420, заголовок, теги из #хэштегов, абзацы. */
@Composable
internal fun ArticlePreview(conn: String, v: Variant, project: String, net: NetInfo, modifier: Modifier, open: Modifier) {
    val shape = RoundedCornerShape(10.dp)
    val body = plainText(v.content)
    val title = v.currentRevision?.title?.takeIf { it.isNotBlank() } ?: body.lineSequence().firstOrNull().orEmpty()
    val tags = Regex("#([\\p{L}\\p{N}_]+)").findAll(body).map { it.groupValues[1].lowercase() }.distinct().take(4).toList()
    val text = body.replace(Regex("#[\\p{L}\\p{N}_]+"), "").lines().drop(if (v.currentRevision?.title.isNullOrBlank()) 1 else 0).joinToString("\n").trim()
    Column(modifier.clip(shape).background(Color.White).border(1.dp, Line, shape)) {
        Media(conn, v, 1000f / 420f, RoundedCornerShape(0.dp), open)
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                NetBadge(net, 28.dp)
                Text((v.account?.name ?: project).substringBefore(" ("), style = Type.caption.copy(fontWeight = FontWeight.SemiBold), color = Ink)
            }
            Text(title, style = Type.bodyMedium.copy(fontWeight = FontWeight.ExtraBold), color = Ink)
            if (tags.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { tags.forEach { Text("#$it", style = Type.caption, color = Muted) } }
            if (text.isNotBlank()) Text(cut(text, 500), style = Type.bodyMedium, color = Color(0xFF374151))
        }
    }
}
