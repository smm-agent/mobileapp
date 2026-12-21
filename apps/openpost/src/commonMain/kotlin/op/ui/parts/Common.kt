package op.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Play
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import cx.m42.superizer.kit.TextVariant
import op.LocalApp
import op.LocalStore
import op.detail
import op.ui.kit.VariantStatus
import op.ui.kit.TaskStatus
import op.ui.kit.RemoteImage
import openpost.data.Variant
import op.i18n.tr
import op.mark
import op.safeArea
import op.theme.Op
import op.theme.Type
import op.ui.kit.Page
import op.ui.kit.PageWidth
import op.ui.kit.PullToRefresh
import op.ui.kit.Tone
import op.ui.kit.color
import op.ui.kit.compact
import op.ui.kit.tap

/**
 * A screen: what scrolls, and — when the screen has its own actions — a bar under it that does not. On a phone a
 * record's bar sits right above the tab bar, which keeps clear of the home indicator.
 */
@Composable
fun Screen(width: PageWidth = PageWidth.Default, bottom: (@Composable RowScope.() -> Unit)? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        val store = LocalStore.current
        PullToRefresh(store.pulling, store::pull, Modifier.weight(1f).fillMaxWidth().then(modifier)) { Page(width, content = content) }
        if (bottom != null) ActionBar(content = bottom)
    }
}

@Composable
fun ActionBar(content: @Composable RowScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Kit.colors.card)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.colors.border))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = if (compact) 16.dp else 32.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

/**
 * The title of a screen. A record (a route that is a `detail`) gets the arrow back before it: back returns to
 * where the person came from, or to the parent when the screen was opened by a link.
 */
@Composable
fun Top(title: String, sub: String? = null, back: Boolean = LocalApp.current.route.detail, actions: @Composable RowScope.() -> Unit = {}) {
    val app = LocalApp.current
    val phone = compact
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (phone) 8.dp else 12.dp)) {
        if (back) Box(
            Modifier.offset(x = (-8).dp).size(40.dp).mark("back").clip(CircleShape).tap { app.back() },
            contentAlignment = Alignment.Center,
        ) { Icon(Lucide.ArrowLeft, tr("Назад"), size = 22.dp, tint = Kit.colors.foreground) }
        Column(Modifier.weight(1f).offset(x = if (back) (-8).dp else 0.dp)) {
            Text(title, variant = if (!phone) TextVariant.H2 else if (back) TextVariant.H3 else TextVariant.H2, maxLines = if (phone) 2 else 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, variant = TextVariant.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

/** A row of chips that scrolls sideways when it does not fit. */
@Composable
fun ChipRow(modifier: Modifier = Modifier, state: ScrollState = rememberScrollState(), content: @Composable RowScope.() -> Unit) {
    Row(modifier.horizontalScroll(state), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/** A choice of a few views of one thing: all of them visible, one in force. */
@Composable
fun Seg(items: List<Pair<String, String>>, value: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier, fill: Boolean = false) {
    val shape = RoundedCornerShape(10.dp)
    Row(modifier.clip(shape).background(Kit.colors.muted).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEach { (key, label) ->
            val on = key == value
            Box(
                (if (fill) Modifier.weight(1f) else Modifier).mark("seg:$key").clip(RoundedCornerShape(8.dp)).background(if (on) Kit.colors.card else Color.Transparent)
                    .tap(hover = false) { onSelect(key) }.padding(horizontal = if (fill) 2.dp else 12.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = Type.bodyMedium.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium), color = if (on) Kit.colors.foreground else Kit.colors.mutedForeground, maxLines = 1)
            }
        }
    }
}

/** The colour of a variant's status, as the server names it. */
@Composable
fun statusColor(status: String): Color = when (status) {
    "draft", "rejected", "cancelled" -> Kit.colors.mutedForeground
    "pending_review" -> Tone.Warn.color()
    "changes_requested" -> Op.colors.revise
    "approved" -> Tone.Success.color()
    "scheduled", "publishing", "generating" -> Op.colors.scheduled
    "published" -> Op.colors.published
    "failed" -> Tone.Danger.color()
    else -> Kit.colors.mutedForeground
}

/** The colour of a task's status; [asking] — a question of the agent waits for the person. */
@Composable
fun taskColor(status: String, asking: Boolean = false): Color = when {
    asking -> Tone.Warn.color()
    status == "claimed" -> Op.colors.brand
    status == "failed" -> Tone.Danger.color()
    status == "done" -> Tone.Success.color()
    else -> Kit.colors.mutedForeground
}

/** A status in its own colour: a dot and a word on the colour's soft fill. */
@Composable
fun ColorPill(text: String, color: Color, modifier: Modifier = Modifier, dot: Boolean = true) {
    val ink = if (Kit.colors.isDark) lerp(color, Color.White, 0.3f) else lerp(color, Color.Black, 0.3f)
    Row(
        modifier.clip(CircleShape).background(color.copy(alpha = if (Kit.colors.isDark) 0.2f else 0.12f)).padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (dot) Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Text(text, style = Type.caption.copy(fontWeight = FontWeight.Medium), color = ink, maxLines = 1)
    }
}

@Composable
fun StatusPill(status: String, modifier: Modifier = Modifier) = ColorPill(VariantStatus.label(status), statusColor(status), modifier)

@Composable
fun TaskPill(status: String, modifier: Modifier = Modifier, asking: Boolean = false) = ColorPill(TaskStatus.label(status, asking), taskColor(status, asking), modifier)

/** A variant's media: the picture, with the sign of a video over it. */
@Composable
fun Thumb(conn: String, v: Variant, modifier: Modifier = Modifier) {
    val media = v.media.firstOrNull() ?: return
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(Kit.colors.muted), contentAlignment = Alignment.Center) {
        RemoteImage(conn, media.previewUrl ?: media.url.takeIf { media.isImage }, Modifier.fillMaxSize())
        if (media.isVideo) Box(Modifier.size(28.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
            Icon(Lucide.Play, null, size = 14.dp, tint = Color.White)
        }
    }
}

/** Platforms side by side, overlapping: where a publication goes. */
@Composable
fun NetStack(nets: List<String>, size: Dp = 22.dp, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
        nets.forEach { n -> Box(Modifier.clip(CircleShape).background(Kit.colors.card).padding(1.5.dp)) { NetBadge(n, size) } }
    }
}

/** The row of a list: something at the left, a title with a line under it, something at the right; opens on a tap. */
@Composable
fun Line(
    title: String,
    modifier: Modifier = Modifier,
    sub: String? = null,
    leading: (@Composable () -> Unit)? = null,
    chevron: Boolean = false,
    selected: Boolean = false,
    titleLines: Int = 1,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().background(if (selected) Op.colors.brandSoft else Color.Transparent).then(if (onClick != null) Modifier.tap(onClick = onClick) else Modifier).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Type.bodyMedium.copy(fontWeight = FontWeight.Medium), maxLines = titleLines, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke(this)
        if (chevron) Icon(Lucide.ChevronRight, null, size = 18.dp, tint = Kit.colors.mutedForeground)
    }
}

/** A small round button with one icon: an action of a header or a row. */
@Composable
fun RoundKey(icon: ImageVector, label: String, key: String, modifier: Modifier = Modifier, tint: Color = Color.Unspecified, onClick: () -> Unit) {
    Box(modifier.size(40.dp).mark("key:$key").clip(CircleShape).border(1.dp, Kit.colors.border, CircleShape).background(Kit.colors.card).tap(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, size = 19.dp, tint = if (tint == Color.Unspecified) Kit.colors.foreground else tint)
    }
}

/** A note about the state of something, in a tone: an error with a way out, a hint. */
@Composable
fun Banner(text: String, tone: Tone, icon: ImageVector, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    val c = tone.color()
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.copy(alpha = if (Kit.colors.isDark) 0.18f else 0.1f)).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, size = 18.dp, tint = c)
        Text(text, Modifier.weight(1f), style = Type.bodyMedium)
        if (action != null && onAction != null) Text(
            action,
            Modifier.mark("banner-action").tap(RoundedCornerShape(8.dp), onClick = onAction).padding(horizontal = 6.dp, vertical = 4.dp),
            style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = Op.colors.brandText,
        )
    }
}

/** The label of a group inside a form or a card. */
@Composable
fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = Type.caption.copy(fontWeight = FontWeight.Medium), color = Kit.colors.mutedForeground)
}

/**
 * A post's text for a one- or two-line preview: the HTML a platform's text carries (Telegram's `<b>`, `<p>`, `<br>`)
 * becomes plain text — tags dropped, lines and paragraphs kept as line breaks, the common entities decoded.
 */
fun plainText(html: String): String {
    if ('<' !in html && '&' !in html) return html
    return html
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</(p|div|li|h[1-6])\\s*>"), "\n")
        .replace(Regex("<[^>]*>"), "")
        .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
        .replace("&amp;", "&")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
}
