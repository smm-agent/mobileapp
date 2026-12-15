package op.ui.kit

import op.i18n.tr
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import op.mark
import op.safeArea
import op.theme.Op
import op.theme.Type
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronsUpDown
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.X
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Input
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.LocalContentColor
import cx.m42.superizer.kit.Text
import cx.m42.superizer.kit.TextVariant

private object Fullscreen : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset.Zero
}

/** A dimmed layer over the whole window. [content] gets 0→1 as it enters, to animate itself with. */
@Composable
fun Modal(onDismiss: () -> Unit, content: @Composable BoxScope.(Float) -> Unit) {
    Popup(popupPositionProvider = Fullscreen, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val enter = remember { Animatable(0f) }
        LaunchedEffect(Unit) { enter.animateTo(1f, tween(200)) }
        val scrim = Kit.colors.scrim
        Box(
            Modifier.fillMaxSize().background(scrim.copy(alpha = scrim.alpha * enter.value)).pointerInput(Unit) { detectTapGestures { onDismiss() } },
        ) { content(enter.value) }
    }
}

private fun Modifier.swallowTaps() = pointerInput(Unit) { detectTapGestures { } }

/**
 * A question or a short form over the page: a centred card on a tablet and a desktop, a sheet from the
 * bottom on a phone. The caller does not choose.
 */
@Composable
fun Dialog(
    onDismiss: () -> Unit,
    title: String,
    description: String? = null,
    icon: ImageVector? = null,
    tone: Tone = Tone.Brand,
    width: Dp = 460.dp,
    footer: (@Composable () -> Unit)? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val phone = compact
    val top = safeArea().top
    Modal(onDismiss) { t ->
        val shape = if (phone) RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp) else RoundedCornerShape(16.dp)
        // A sheet follows a finger down from its handle and title, and goes away when pulled far enough.
        var drag by remember { mutableStateOf(0f) }
        val dismiss by rememberUpdatedState(onDismiss)
        val pull = Modifier.pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragEnd = { if (drag > 96.dp.toPx()) dismiss() else drag = 0f },
                onDragCancel = { drag = 0f },
            ) { change, dy ->
                change.consume()
                drag = (drag + dy).coerceAtLeast(0f)
            }
        }
        // A field in the sheet has the focus, or the system reports its keyboard: the keyboard covers the home
        // indicator, so the sheet does not keep that room under its buttons.
        var typing by remember { mutableStateOf(false) }
        val keyboard = typing || WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val scroll = rememberScrollState()
        // A growing field (a new line as the person types, the keyboard taking the room) keeps its last line in sight:
        // the content follows its end instead of leaving the person to type blind below the fold.
        var lastMax by remember { mutableStateOf(0) }
        LaunchedEffect(scroll.maxValue) {
            if (typing && scroll.maxValue > lastMax) scroll.animateScrollTo(scroll.maxValue)
            lastMax = scroll.maxValue
        }
        Column(
            Modifier
                .align(if (phone) Alignment.BottomCenter else Alignment.Center)
                // Never taller than the window below the status bar: the title and its close stay in reach, the keyboard up or not.
                .then(if (phone) Modifier.padding(top = top + 12.dp).fillMaxWidth() else Modifier.padding(24.dp).width(width))
                .graphicsLayer {
                    if (phone) translationY = (1f - t) * 80.dp.toPx() + drag else {
                        scaleX = 0.96f + 0.04f * t
                        scaleY = 0.96f + 0.04f * t
                    }
                    alpha = t
                }
                .shadow(24.dp, shape, ambientColor = Op.colors.shadow, spotColor = Op.colors.shadow)
                .clip(shape)
                .background(Kit.colors.popover)
                .border(1.dp, Kit.colors.border, shape)
                .swallowTaps()
                // A sheet's buttons run across the whole width: on a device they stay above the home indicator and the rounded corners.
                .padding(if (phone) 20.dp else 24.dp)
                .padding(bottom = if (phone && !keyboard) safeArea().under(20.dp) else 0.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CompositionLocalProvider(LocalContentColor provides Kit.colors.onPopover) {
                Column(if (phone) pull else Modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (phone) Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp).clip(Kit.shapes.full).background(Kit.colors.input))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (icon != null) IconTile(icon, tone, 40.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(title, variant = TextVariant.H4)
                            if (description != null) Text(description, variant = TextVariant.Muted)
                        }
                        Icon(Lucide.X, tr("Закрыть"), Modifier.mark("dialog-close").tap(RoundedCornerShape(6.dp), onClick = onDismiss).padding(if (phone) 6.dp else 4.dp), size = if (phone) 18.dp else 16.dp, tint = Kit.colors.mutedForeground)
                    }
                }
                // The content scrolls in what is left: the footer's buttons are never pushed off the screen.
                if (content != null) Column(Modifier.weight(1f, fill = false).heightIn(max = 520.dp).onFocusChanged { typing = it.hasFocus }.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
                footer?.invoke()
            }
        }
    }
}

/** The buttons of a dialog: side by side at the right on a desktop, stacked full-width on a phone. */
@Composable
fun DialogActions(
    confirm: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    cancel: String = tr("Отмена"),
    destructive: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val variant = if (destructive) ButtonVariant.Destructive else ButtonVariant.Default
    if (compact) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(confirm, onConfirm, Modifier.fillMaxWidth().mark("button:$confirm"), variant = variant, enabled = enabled, loading = loading, size = cx.m42.superizer.kit.ButtonSize.Lg)
            Button(cancel, onCancel, Modifier.fillMaxWidth(), variant = ButtonVariant.Ghost, size = cx.m42.superizer.kit.ButtonSize.Lg)
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            Button(cancel, onCancel, variant = ButtonVariant.Outline)
            Button(confirm, onConfirm, variant = variant, enabled = enabled, loading = loading)
        }
    }
}

/** Asks before something that cannot be undone. With [typeToConfirm] the person types the object's name. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    icon: ImageVector? = null,
    typeToConfirm: String? = null,
) {
    var typed by remember { mutableStateOf("") }
    Dialog(
        onDismiss, title, text, icon = icon, tone = if (destructive) Tone.Danger else Tone.Brand,
        footer = { DialogActions(confirm, onConfirm, onDismiss, destructive = destructive, enabled = typeToConfirm == null || typed.trim() == typeToConfirm) },
        content = if (typeToConfirm == null) null else {
            {
                cx.m42.superizer.kit.Field(tr("Введите «{0}», чтобы подтвердить", typeToConfirm)) { Input(typed, { typed = it }, placeholder = typeToConfirm) }
            }
        },
    )
}

/** A panel from the right edge (a sheet from the bottom on a phone) for a summary or a longer form. */
@Composable
fun SideSheet(onDismiss: () -> Unit, title: String, description: String? = null, footer: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val phone = compact
    Modal(onDismiss) { t ->
        val shape = if (phone) RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp) else RoundedCornerShape(0.dp)
        Column(
            Modifier
                .align(if (phone) Alignment.BottomCenter else Alignment.CenterEnd)
                .then(if (phone) Modifier.padding(top = safeArea().top + 12.dp).fillMaxWidth().heightIn(max = 640.dp) else Modifier.width(440.dp).fillMaxHeight())
                .graphicsLayer { if (phone) translationY = (1f - t) * 120.dp.toPx() else translationX = (1f - t) * 120.dp.toPx(); alpha = t }
                .clip(shape)
                .background(Kit.colors.popover)
                .swallowTaps(),
        ) {
            Row(Modifier.padding(start = 24.dp, end = 16.dp, top = 20.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, variant = TextVariant.H4)
                    if (description != null) Text(description, variant = TextVariant.Muted)
                }
                Icon(Lucide.X, tr("Закрыть"), Modifier.tap(RoundedCornerShape(8.dp), onClick = onDismiss).padding(8.dp), size = 18.dp, tint = Kit.colors.mutedForeground)
            }
            Column(Modifier.weight(1f, fill = !phone).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
            if (footer != null) Box(Modifier.padding(24.dp)) { footer() } else Spacer(Modifier.height(24.dp))
            if (phone) Spacer(Modifier.height(safeArea().under(24.dp)))
        }
    }
}

// ───────────────────────────── menus ─────────────────────────────

private class Below(val alignEnd: Boolean, val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = (if (alignEnd) anchorBounds.right - popupContentSize.width else anchorBounds.left)
            .coerceIn(8, (windowSize.width - popupContentSize.width - 8).coerceAtLeast(8))
        val below = anchorBounds.bottom + gap
        val y = if (below + popupContentSize.height > windowSize.height - 8) (anchorBounds.top - gap - popupContentSize.height).coerceAtLeast(8) else below
        return IntOffset(x, y)
    }
}

/**
 * A floating list of actions under its anchor. Call it inside the `Box` that holds the trigger:
 * `Box { IconButton(…) ; Menu(open, { open = false }) { MenuItem(…) } }`.
 */
@Composable
fun Menu(expanded: Boolean, onDismiss: () -> Unit, alignEnd: Boolean = true, width: Dp = 220.dp, maxHeight: Dp = 360.dp, content: @Composable ColumnScope.() -> Unit) {
    if (!expanded) return
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    Popup(popupPositionProvider = remember(alignEnd) { Below(alignEnd, gap) }, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val enter = remember { Animatable(0f) }
        LaunchedEffect(Unit) { enter.animateTo(1f, tween(120)) }
        val shape = RoundedCornerShape(12.dp)
        Column(
            Modifier
                .graphicsLayer { alpha = enter.value; translationY = (1f - enter.value) * -6.dp.toPx() }
                .shadow(16.dp, shape, ambientColor = Op.colors.shadow, spotColor = Op.colors.shadow)
                .width(width)
                .clip(shape)
                .background(Kit.colors.popover)
                .border(1.dp, Kit.colors.border, shape)
                .heightIn(max = maxHeight)
                .verticalScroll(rememberScrollState())
                .padding(5.dp),
        ) { CompositionLocalProvider(LocalContentColor provides Kit.colors.onPopover) { content() } }
    }
}

@Composable
fun MenuItem(text: String, onClick: () -> Unit, icon: ImageVector? = null, destructive: Boolean = false, selected: Boolean = false, hint: String? = null, enabled: Boolean = true) {
    val color = if (destructive) Kit.colors.destructive else Kit.colors.foreground
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 36.dp).tap(RoundedCornerShape(8.dp), enabled = enabled, onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) Icon(icon, null, size = 16.dp, tint = if (destructive) color else Kit.colors.mutedForeground)
        Column(Modifier.weight(1f)) {
            Text(text, style = Type.bodyMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (hint != null) Text(hint, style = Type.caption, color = Kit.colors.mutedForeground)
        }
        if (selected) Icon(Lucide.Check, null, size = 16.dp, tint = Op.colors.brandText)
    }
}

@Composable
fun MenuSeparator() {
    Box(Modifier.padding(vertical = 5.dp).fillMaxWidth().height(1.dp).background(Kit.colors.border))
}

@Composable
fun MenuLabel(text: String) {
    Text(text, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = Type.caption, color = Kit.colors.mutedForeground)
}

/** One choice out of a list: a dropdown under the field on a tablet and a desktop, a sheet on a phone. */
@Composable
fun Select(
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    hints: Map<String, String> = emptyMap(),
    leadingIcon: ImageVector? = null,
    small: Boolean = false,
    title: String = tr("Выберите"),
) {
    var open by remember { mutableStateOf(false) }
    var widthPx by remember { mutableStateOf(0) }
    val shape = Kit.shapes.md
    Box(modifier.onSizeChanged { widthPx = it.width }) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(if (small) 36.dp else 44.dp)
                .clip(shape)
                .background(Kit.colors.background)
                .border(if (open) 2.dp else 1.dp, if (open) Kit.colors.ring else Kit.colors.input, shape)
                .tap(hover = false) { open = true }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (leadingIcon != null) Icon(leadingIcon, null, size = 16.dp, tint = Kit.colors.mutedForeground)
            Text(options.firstOrNull { it.first == value }?.second ?: value, Modifier.weight(1f), style = if (small) Type.bodyMedium else Kit.typography.p, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Lucide.ChevronsUpDown, null, size = 14.dp, tint = Kit.colors.mutedForeground)
        }
        if (compact) {
            if (open) Dialog({ open = false }, title) {
                options.forEach { (key, label) ->
                    MenuItem(label, { onSelect(key); open = false }, selected = key == value, hint = hints[key])
                }
            }
        } else {
            val w = with(LocalDensity.current) { widthPx.toDp() }
            Menu(open, { open = false }, alignEnd = false, width = maxOf(w, 180.dp)) {
                options.forEach { (key, label) ->
                    MenuItem(label, { onSelect(key); open = false }, selected = key == value, hint = hints[key])
                }
            }
        }
    }
}
