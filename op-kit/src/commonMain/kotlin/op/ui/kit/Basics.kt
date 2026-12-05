package op.ui.kit

import op.i18n.tr
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import op.theme.Op
import op.theme.Type
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Cloud
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.Lucide
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.LocalContentColor
import cx.m42.superizer.kit.Text
import cx.m42.superizer.kit.TextVariant
import kotlinx.coroutines.delay

// ───────────────────────────── window ─────────────────────────────

enum class WindowClass { Compact, Medium, Expanded }

val LocalWindowClass = staticCompositionLocalOf { WindowClass.Compact }

val compact: Boolean
    @Composable get() = LocalWindowClass.current == WindowClass.Compact
val expanded: Boolean
    @Composable get() = LocalWindowClass.current == WindowClass.Expanded

/** Picks a value by window class without an `if` ladder in every screen. */
@Composable
fun <T> byWindow(compact: T, medium: T, expanded: T): T = when (LocalWindowClass.current) {
    WindowClass.Compact -> compact
    WindowClass.Medium -> medium
    WindowClass.Expanded -> expanded
}

// ───────────────────────────── tones ─────────────────────────────

enum class Tone { Neutral, Running, Success, Warn, Danger, Muted, Brand }

fun toneOf(key: String): Tone = when (key) {
    "running" -> Tone.Running
    "success" -> Tone.Success
    "warn" -> Tone.Warn
    "danger" -> Tone.Danger
    "muted" -> Tone.Muted
    "brand" -> Tone.Brand
    else -> Tone.Neutral
}

/** The pure hue of a tone: dots, icons, chart marks. */
@Composable
fun Tone.color(): Color = when (this) {
    Tone.Neutral -> Kit.colors.mutedForeground
    Tone.Running -> Kit.colors.info
    Tone.Success -> Kit.colors.success
    Tone.Warn -> Kit.colors.warning
    Tone.Danger -> Kit.colors.destructive
    Tone.Muted -> Kit.colors.mutedForeground
    Tone.Brand -> Op.colors.brand
}

/** The hue, darkened (or lightened in the dark theme) until small text in it is readable. */
@Composable
fun Tone.text(): Color = when (this) {
    Tone.Neutral -> Kit.colors.foreground
    Tone.Muted -> Kit.colors.mutedForeground
    Tone.Brand -> Op.colors.brandText
    else -> if (Kit.colors.isDark) lerp(color(), Color.White, 0.25f) else lerp(color(), Color.Black, 0.28f)
}

@Composable
fun Tone.soft(): Color = when (this) {
    Tone.Neutral, Tone.Muted -> Kit.colors.secondary
    Tone.Brand -> Op.colors.brandSoft
    else -> color().copy(alpha = if (Kit.colors.isDark) 0.16f else 0.11f)
}

data class Status(val label: String, val tone: Tone)

/** One dictionary for the whole app; the key is the value the server sends. */
val Statuses: Map<String, Status> = emptyMap()

fun statusOf(key: String): Status = Statuses[key] ?: Status(key, Tone.Neutral)

/** A dot in the tone's colour; a running one breathes. */
@Composable
fun StatusDot(tone: Tone, modifier: Modifier = Modifier, size: Dp = 8.dp) {
    val color = tone.color()
    Box(modifier.size(size + 6.dp), contentAlignment = Alignment.Center) {
        if (tone == Tone.Running || tone == Tone.Success) {
            val t by rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(if (tone == Tone.Running) 1100 else 2400), RepeatMode.Restart))
            Box(Modifier.size(size).scale(1f + t * 0.9f).alpha((1f - t) * 0.5f).clip(CircleShape).background(color))
        }
        Box(Modifier.size(size).clip(CircleShape).background(color))
    }
}

/** The one way a status is shown: a soft pill with a dot. */
@Composable
fun StatusBadge(status: String, modifier: Modifier = Modifier) {
    val s = statusOf(status)
    Pill(s.label, s.tone, modifier, dot = true)
}

@Composable
fun Pill(text: String, tone: Tone = Tone.Neutral, modifier: Modifier = Modifier, dot: Boolean = false, icon: ImageVector? = null) {
    val outline = tone == Tone.Muted
    Row(
        modifier
            .height(24.dp)
            .clip(CircleShape)
            .background(if (outline) Color.Transparent else tone.soft())
            .then(if (outline) Modifier.border(1.dp, Kit.colors.border, CircleShape) else Modifier)
            .padding(start = if (dot) 4.dp else 9.dp, end = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (dot) 2.dp else 5.dp),
    ) {
        if (dot) StatusDot(tone, size = 6.dp)
        if (icon != null) Icon(icon, null, size = 12.dp, tint = tone.text())
        Text(text, style = Type.caption.copy(fontWeight = FontWeight.Medium), color = tone.text(), maxLines = 1)
    }
}

// ───────────────────────────── interaction ─────────────────────────────

/** A click with a hover fill and a hand cursor instead of a ripple. */
fun Modifier.tap(
    shape: Shape? = null,
    enabled: Boolean = true,
    hover: Boolean = true,
    role: Role = Role.Button,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val fill = if (hover && hovered && enabled) Kit.colors.accent else Color.Transparent
    this
        .then(if (shape != null) Modifier.clip(shape) else Modifier)
        .background(fill)
        .hoverable(interaction, enabled)
        .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
        .clickable(interaction, indication = null, enabled = enabled, role = role, onClick = onClick)
}

// ───────────────────────────── surfaces ─────────────────────────────

val PanelShape = RoundedCornerShape(14.dp)

/**
 * The card every block of a page sits in. With a [title] it gets a header row; [flush] drops the body
 * padding for content that goes edge to edge (a table, a list of rows).
 */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    title: String? = null,
    description: String? = null,
    icon: ImageVector? = null,
    action: (@Composable RowScope.() -> Unit)? = null,
    flush: Boolean = false,
    onClick: (() -> Unit)? = null,
    gap: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val pad = if (compact) 16.dp else 20.dp
    Column(
        modifier
            .clip(PanelShape)
            .background(Kit.colors.card)
            .border(1.dp, Kit.colors.border, PanelShape)
            .then(if (onClick != null) Modifier.tap(onClick = onClick) else Modifier),
    ) {
        CompositionLocalProvider(LocalContentColor provides Kit.colors.onCard) {
            if (title != null) {
                Row(
                    Modifier.fillMaxWidth().padding(start = pad, end = pad, top = pad - 2.dp, bottom = if (flush) 12.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (icon != null) Icon(icon, null, size = 16.dp, tint = Kit.colors.mutedForeground)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                        if (description != null) Text(description, variant = TextVariant.Muted)
                    }
                    action?.invoke(this)
                }
            }
            Column(
                if (flush) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().padding(start = pad, end = pad, bottom = pad, top = if (title != null) 14.dp else pad),
                verticalArrangement = Arrangement.spacedBy(if (flush) 0.dp else gap),
                content = content,
            )
        }
    }
}

/** A rounded square holding an icon on the tone's soft fill. */
@Composable
fun IconTile(icon: ImageVector, tone: Tone = Tone.Brand, size: Dp = 36.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(tone.soft()), contentAlignment = Alignment.Center) {
        Icon(icon, null, size = size * 0.5f, tint = if (tone == Tone.Neutral || tone == Tone.Muted) Kit.colors.mutedForeground else tone.text())
    }
}

/** A service's face: its initial on a gradient picked from its name, so each one is recognisable in a list. */
@Composable
fun ServiceMark(name: String, size: Dp = 40.dp, modifier: Modifier = Modifier, dimmed: Boolean = false) {
    val palette = Op.colors.chart
    val base = palette[(name.sumOf { it.code } % 5)]
    val fill = if (dimmed) Brush.linearGradient(listOf(Kit.colors.muted, Kit.colors.muted)) else Brush.linearGradient(listOf(lerp(base, Color.White, 0.18f), lerp(base, Color.Black, 0.22f)))
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(fill), contentAlignment = Alignment.Center) {
        Text(
            name.first().uppercase(),
            style = Kit.typography.small.copy(fontWeight = FontWeight.SemiBold, fontSize = androidx.compose.ui.unit.TextUnit(size.value * 0.42f, androidx.compose.ui.unit.TextUnitType.Sp)),
            color = if (dimmed) Kit.colors.mutedForeground else Color.White,
        )
    }
}

/** The product's mark: a cloud on the brand gradient. */
@Composable
fun BrandMark(size: Dp = 32.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(Op.colors.hero), contentAlignment = Alignment.Center) {
        Icon(Lucide.Cloud, null, size = size * 0.56f, tint = Color.White)
    }
}

// ───────────────────────────── small parts ─────────────────────────────

@Composable
fun Overline(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier, style = Type.overline, color = Kit.colors.mutedForeground)
}

@Composable
fun Kbd(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier.defaultMinSize(minWidth = 20.dp).height(20.dp).clip(RoundedCornerShape(5.dp)).background(Kit.colors.background)
            .border(1.dp, Kit.colors.border, RoundedCornerShape(5.dp)).padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.caption.copy(fontWeight = FontWeight.Medium), color = Kit.colors.mutedForeground) }
}

/** A filter chip: a label, an optional count, selected or not. */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, count: Int? = null, dot: Tone? = null) {
    val c = Kit.colors
    Row(
        modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(if (selected) c.foreground else c.card)
            .then(if (selected) Modifier else Modifier.border(1.dp, c.border, CircleShape))
            .tap(hover = !selected, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (dot != null) Box(Modifier.size(6.dp).clip(CircleShape).background(dot.color()))
        Text(text, variant = TextVariant.Small, color = if (selected) c.background else c.foreground, maxLines = 1)
        if (count != null) Text(count.toString(), style = Type.caption.copy(fontFeatureSettings = "tnum"), color = if (selected) c.background.copy(alpha = 0.7f) else c.mutedForeground)
    }
}

/** Underlined tabs for the sections of a record; they scroll sideways when they do not fit. */
@Composable
fun LineTabs(items: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val border = Kit.colors.border
    val brand = Op.colors.brand
    Row(
        modifier.fillMaxWidth().drawBehind { drawLine(border, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1.dp.toPx()) }
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier
                    .height(44.dp)
                    .drawBehind { if (on) drawRect(brand, Offset(8.dp.toPx(), size.height - 2.dp.toPx()), Size(size.width - 16.dp.toPx(), 2.dp.toPx())) }
                    .tap(hover = false, role = Role.Tab) { onSelect(i) }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = Type.bodyMedium, color = if (on) Kit.colors.foreground else Kit.colors.mutedForeground, maxLines = 1)
            }
        }
    }
}

/** A value a person copies: mono text and a button that confirms with a tick. */
@Composable
fun CopyValue(value: String, modifier: Modifier = Modifier, mono: Boolean = true, color: Color = Color.Unspecified) {
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1400)
            copied = false
        }
    }
    Row(modifier.tap(RoundedCornerShape(6.dp), hover = false) { copied = true }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(value, Modifier.weight(1f, fill = false), variant = if (mono) TextVariant.Mono else TextVariant.P, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(if (copied) Lucide.Check else Lucide.Copy, tr("Скопировать"), size = 14.dp, tint = if (copied) Kit.colors.success else Kit.colors.mutedForeground)
    }
}

/** "Label ........ value" rows: what a person quotes when asking about a record. */
@Composable
fun FactRow(label: String, value: String? = null, modifier: Modifier = Modifier, mono: Boolean = false, copy: Boolean = false, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().defaultMinSize(minHeight = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, variant = TextVariant.Muted, maxLines = 1)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            when {
                trailing != null -> trailing()
                copy && value != null -> CopyValue(value, mono = mono)
                value != null -> Text(value, style = if (mono) Kit.typography.mono else Type.num, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
            }
        }
    }
}

/** A dashed frame for "nothing yet" and "nothing matches". */
@Composable
fun EmptyState(icon: ImageVector, title: String, description: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    val border = Kit.colors.input
    Column(
        modifier.fillMaxWidth().drawBehind {
            drawRoundRect(border, cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx()), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))))
        }.padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        IconTile(icon, Tone.Brand, 48.dp)
        Spacer(Modifier.height(8.dp))
        Text(title, variant = TextVariant.Large, textAlign = TextAlign.Center)
        Text(description, Modifier.widthIn(max = 380.dp), variant = TextVariant.Muted, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(10.dp))
            action()
        }
    }
}

/** A number with its name: the tile of a dashboard. */
@Composable
fun Stat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    icon: ImageVector? = null,
    tone: Tone = Tone.Neutral,
    onClick: (() -> Unit)? = null,
    extra: (@Composable () -> Unit)? = null,
) {
    Panel(modifier, onClick = onClick, gap = 0.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) Icon(icon, null, size = 15.dp, tint = Kit.colors.mutedForeground)
            Text(label, Modifier.weight(1f), variant = TextVariant.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(10.dp))
        Text(value, style = Type.metric, maxLines = 1)
        if (hint != null) {
            Spacer(Modifier.height(4.dp))
            Text(hint, style = Type.caption, color = if (tone == Tone.Neutral) Kit.colors.mutedForeground else tone.text(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (extra != null) {
            Spacer(Modifier.height(12.dp))
            extra()
        }
    }
}

/** Numbered steps of a flow: done ones carry a tick, the current one the brand colour. */
@Composable
fun Stepper(steps: List<String>, current: Int, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        steps.forEachIndexed { i, label ->
            val done = i < current
            val on = i == current
            Box(
                Modifier.size(24.dp).clip(CircleShape).background(if (done || on) Op.colors.brand else Kit.colors.secondary),
                contentAlignment = Alignment.Center,
            ) {
                if (done) Icon(Lucide.Check, null, size = 13.dp, tint = Color.White)
                else Text((i + 1).toString(), style = Type.caption.copy(fontWeight = FontWeight.SemiBold), color = if (on) Color.White else Kit.colors.mutedForeground)
            }
            if (on || !compact) Text(label, style = Type.bodyMedium, color = if (on) Kit.colors.foreground else Kit.colors.mutedForeground, maxLines = 1)
            if (i < steps.lastIndex) Box(Modifier.width(if (compact) 16.dp else 28.dp).height(1.dp).background(Kit.colors.input))
        }
    }
}

// ───────────────────────────── layout ─────────────────────────────

/**
 * Equal columns with one gap; cells of a row share the row's height, so cards line up. The number of
 * columns is the caller's (usually `byWindow(1, 2, 3)`); [spans] lets a cell take several.
 */
@Composable
fun Grid(columns: Int, modifier: Modifier = Modifier, gap: Dp = 16.dp, spans: List<Int> = emptyList(), content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val g = gap.roundToPx()
        val cell = (constraints.maxWidth - g * (columns - 1)) / columns
        // Lay the cells out into rows by span.
        val rows = mutableListOf<MutableList<Int>>()
        var used = columns
        measurables.indices.forEach { i ->
            val span = (spans.getOrNull(i) ?: 1).coerceAtMost(columns)
            if (used + span > columns) {
                rows.add(mutableListOf())
                used = 0
            }
            rows.last().add(i)
            used += span
        }
        fun widthOf(i: Int): Int {
            val span = (spans.getOrNull(i) ?: 1).coerceAtMost(columns)
            return cell * span + g * (span - 1)
        }
        val heights = rows.map { row -> row.maxOf { measurables[it].maxIntrinsicHeight(widthOf(it)) } }
        val placeables = rows.mapIndexed { r, row -> row.map { measurables[it].measure(Constraints.fixed(widthOf(it), heights[r])) } }
        val total = heights.sum() + g * (rows.size - 1).coerceAtLeast(0)
        layout(constraints.maxWidth, total) {
            var y = 0
            placeables.forEachIndexed { r, row ->
                var x = 0
                row.forEach {
                    it.place(x, y)
                    x += it.width + g
                }
                y += heights[r] + g
            }
        }
    }
}
