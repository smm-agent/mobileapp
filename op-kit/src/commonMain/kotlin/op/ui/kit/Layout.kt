package op.ui.kit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import op.LocalToasts
import op.mark
import op.safeArea
import op.theme.Op
import op.theme.Type
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.CircleCheck
import com.composables.icons.lucide.Lucide
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import cx.m42.superizer.kit.TextVariant

enum class PageWidth(val max: Dp) { Narrow(720.dp), Default(1120.dp), Wide(1360.dp) }

/** The one place gutters, the content's max width and the rhythm between blocks are set. */
@Composable
fun Page(width: PageWidth = PageWidth.Default, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val gutter = byWindow(16.dp, 24.dp, 32.dp)
    val top = byWindow(12.dp, 24.dp, 28.dp)
    Box(modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = width.max + gutter * 2).fillMaxWidth().padding(start = gutter, end = gutter, top = top, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(byWindow(16.dp, 20.dp, 24.dp)),
            content = content,
        )
    }
}

/** Title, what it is about, where it sits and what can be done here. On a phone the actions drop under the title. */
@Composable
fun PageHeader(
    title: String,
    description: String? = null,
    crumbs: List<Pair<String, (() -> Unit)?>> = emptyList(),
    leading: (@Composable () -> Unit)? = null,
    badge: (@Composable () -> Unit)? = null,
    meta: (@Composable RowScope.() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    // Actions sit beside the title only where both fit: a wide window, or a tablet when nothing leads the title.
    val below = compact || (!expanded && leading != null)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (crumbs.isNotEmpty() && !compact) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                crumbs.forEachIndexed { i, (label, route) ->
                    if (i > 0) Icon(Lucide.ChevronRight, null, size = 14.dp, tint = Kit.colors.mutedForeground)
                    Text(
                        label,
                        if (route != null) Modifier.tap(RoundedCornerShape(4.dp), hover = false) { route() } else Modifier,
                        variant = TextVariant.Muted,
                        color = if (route == null) Kit.colors.foreground else Kit.colors.mutedForeground,
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            leading?.invoke()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(title, Modifier.weight(1f, fill = false), variant = if (compact) TextVariant.H3 else TextVariant.H2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    badge?.invoke()
                }
                if (description != null) Text(description, variant = TextVariant.Muted)
                if (meta != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), content = meta)
            }
            if (actions != null && !below) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        }
        if (actions != null && below) Row(if (compact) Modifier.fillMaxWidth() else Modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
    }
}

/** A heading between blocks of a page, with something at its right. */
@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, hint: String? = null, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, variant = TextVariant.Large)
        if (hint != null) Text(hint, variant = TextVariant.Muted)
        Box(Modifier.weight(1f))
        action?.invoke()
    }
}

class Col<T>(val title: String, val weight: Float = 1f, val width: Dp? = null, val end: Boolean = false, val cell: @Composable (T) -> Unit)

/** A table for a wide window: a quiet header, rows that light up under the pointer and open on click. */
@Composable
fun <T> DataTable(rows: List<T>, cols: List<Col<T>>, modifier: Modifier = Modifier, rowHeight: Dp = 60.dp, onRow: ((T) -> Unit)? = null) {
    @Composable
    fun RowScope.cellBox(col: Col<T>, content: @Composable BoxScope.() -> Unit) {
        Box(
            (if (col.width != null) Modifier.width(col.width) else Modifier.weight(col.weight)).padding(horizontal = 10.dp),
            contentAlignment = if (col.end) Alignment.CenterEnd else Alignment.CenterStart,
            content = content,
        )
    }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(40.dp).background(Op.colors.canvas.copy(alpha = 0.6f)).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            cols.forEach { col -> cellBox(col) { Text(col.title, style = Type.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = Kit.colors.mutedForeground, maxLines = 1) } }
        }
        rows.forEach { row ->
            Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.colors.border))
            Row(
                Modifier.fillMaxWidth().defaultMinSize(minHeight = rowHeight).then(if (onRow != null) Modifier.tap { onRow(row) } else Modifier).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { cols.forEach { col -> cellBox(col) { col.cell(row) } } }
        }
    }
}

/** A hairline between rows of a flush panel. */
@Composable
fun RowLine(inset: Dp = 0.dp) {
    Box(Modifier.fillMaxWidth().padding(start = inset).height(1.dp).background(Kit.colors.border))
}

/** Short confirmations of what the person just did; they leave by themselves. */
@Composable
fun BoxScope.Toaster(bottom: Boolean = false) {
    val toasts = LocalToasts.current
    val phone = compact
    Column(
        Modifier.align(if (bottom) Alignment.BottomCenter else if (phone) Alignment.TopCenter else Alignment.BottomEnd).padding(top = if (phone && !bottom) safeArea().top else 0.dp, bottom = if (bottom) safeArea().bottom + 72.dp else 0.dp).padding(if (phone) 12.dp else 24.dp).widthIn(max = 380.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        toasts.items.forEach { t ->
            key(t.id) {
                val shape = RoundedCornerShape(12.dp)
                AnimatedVisibility(true, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically()) {
                    Row(
                        Modifier.fillMaxWidth().mark("toast:${t.id}:${t.title}").shadow(16.dp, shape, ambientColor = Op.colors.shadow, spotColor = Op.colors.shadow).clip(shape)
                            .background(Kit.colors.popover).border(1.dp, Kit.colors.border, shape).padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val tone = toneOf(t.tone)
                        Icon(if (tone == Tone.Danger) Lucide.CircleAlert else Lucide.CircleCheck, null, Modifier.padding(top = 1.dp), size = 18.dp, tint = tone.color())
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(t.title, style = Type.bodyMedium, color = Kit.colors.onPopover)
                            if (t.detail != null) Text(t.detail, variant = TextVariant.Muted)
                        }
                        if (t.action != null) Text(
                            t.action,
                            Modifier.mark("toast-action").tap(RoundedCornerShape(8.dp)) { t.run?.invoke(); toasts.items.remove(t) }.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = Type.bodyMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                            color = Op.colors.brandText,
                        )
                    }
                }
            }
        }
    }
}
