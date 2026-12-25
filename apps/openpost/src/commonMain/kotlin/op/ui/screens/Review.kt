package op.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.CalendarDays
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.CircleCheck
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.RotateCcw
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.X
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonSize
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Input
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.SwitchItem
import cx.m42.superizer.kit.Text
import kotlinx.coroutines.launch
import op.LocalApp
import op.Route
import op.i18n.plural
import op.i18n.tr
import op.mark
import op.media.rememberLinkSharer
import op.theme.Op
import op.theme.Type
import op.ui.kit.Chip
import op.ui.kit.Dialog
import op.ui.kit.DialogActions
import op.ui.kit.EmptyState
import op.ui.kit.Grid
import op.ui.kit.PanelShape
import op.ui.kit.parseIsoMs
import op.ui.kit.Tone
import op.ui.kit.color
import op.ui.kit.compact
import op.ui.kit.tap
import op.ui.parts.ChipRow
import op.ui.parts.NetBadge
import op.ui.parts.RoundKey
import op.ui.parts.Screen
import op.ui.parts.Thumb
import op.ui.parts.Top
import op.ui.parts.plainText
import kotlin.math.abs
import kotlin.math.roundToInt
import op.AppState
import op.LocalStore
import op.OpStore
import op.rememberLoad
import op.ui.kit.Nets
import op.ui.kit.formatLabel
import op.ui.kit.ago
import op.ui.kit.whenText
import openpost.data.Publication
import openpost.data.Variant
import openpost.data.approve
import openpost.data.noteCounts
import openpost.data.openNoteCount
import openpost.data.openQuestions
import openpost.data.reject
import openpost.data.requestChanges
import openpost.data.revokeApproval
import openpost.data.reviewQueue

/** The time this variant was to go out has already passed: it cannot be approved before a new one is chosen. */
fun pastDue(p: Publication, v: Variant, now: Long = kotlin.time.Clock.System.now().toEpochMilliseconds()): Boolean =
    (v.effectiveScheduledAt ?: p.scheduledAt)?.let(::parseIsoMs)?.let { it <= now } ?: false

/**
 * «Утвердить» the revision on screen; the toast offers to take it back (the server's «revokeApproval»).
 * A variant whose time has passed is not approved: [onPastDue] takes the person to choosing a new time.
 */
fun approve(app: AppState, store: OpStore, conn: String, p: Publication, v: Variant, onPastDue: () -> Unit, force: Boolean = false, then: () -> Unit = {}) {
    val rev = v.currentRevisionId ?: return app.toast(tr("Нет версии для утверждения"), tone = "danger")
    if (pastDue(p, v)) {
        app.toast(tr("Время публикации уже прошло"), tr("Выберите новое время, потом утвердите"), "danger")
        return onPastDue()
    }
    store.scope.launch {
        // Open edits are not handled yet: what is approved would go out without them. Held back unless the person insists.
        if (!force) {
            val open = store.client.openNoteCount(conn, v.id).getOrDefault(0)
            if (open > 0) return@launch app.toast(tr("Есть необработанные правки: {0}", open), tr("Отправьте на доработку. Утвердить всё равно: удерживайте «Утвердить»."), "danger")
        }
        store.client.approve(conn, v.id, rev).onSuccess {
            store.changed()
            then()
            app.toast(tr("Утверждено"), "${Nets.of(v.network).title} · ${p.name}", action = tr("Отменить")) {
                store.scope.launch { store.client.revokeApproval(conn, v.id, tr("Отменено сразу после утверждения")).onSuccess { store.changed() }.onFailure { app.toasts.error(it) } }
            }
        }.onFailure { e ->
            // CONFLICT: the agent sent a newer version while the person was reading this one.
            if ((e as? openpost.data.OpError)?.code == "CONFLICT") { app.toast(tr("Пришла новая версия"), tr("Посмотрите её перед утверждением"), "danger"); store.changed() }
            else app.toasts.error(e)
        }
    }
}

fun decline(app: AppState, store: OpStore, conn: String, p: Publication, v: Variant, comment: String?) {
    store.scope.launch {
        store.client.reject(conn, v.id, comment).onSuccess {
            store.changed()
            app.toast(tr("Отклонено"), "${Nets.of(v.network).title} · ${p.name}")
        }.onFailure { app.toasts.error(it) }
    }
}

private fun isVideo(v: Variant) = v.video != null || v.format == "short" || v.format == "video" || v.format == "video_note"

private fun matches(v: Variant, f: String?): Boolean = when (f) {
    "post" -> v.format == "post"
    "video" -> isVideo(v)
    "story" -> v.format == "story"
    else -> true
}

/**
 * «На доработку»: the person says what to change — a ready phrase or their own words. The variant goes to the
 * agent with that text and comes back as a new version.
 */
@Composable
fun ReviseDialog(conn: String, p: Publication, v: Variant, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val store = LocalStore.current
    // Not sent yet, the text outlives the sheet: the person closes it to look at the post again and comes back to add more.
    var text by remember(v.id) { mutableStateOf(store.reviseDrafts[v.id].orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    Dialog(
        onDismiss, tr("Что доработать?"), "${Nets.of(v.network).title} · ${p.name}", icon = Lucide.RotateCcw, tone = Tone.Warn,
        footer = {
            DialogActions(tr("Отправить на доработку"), enabled = text.isNotBlank() && !busy, onCancel = onDismiss, onConfirm = {
                busy = true
                store.scope.launch {
                    store.client.requestChanges(conn, v.id, text.trim()).onSuccess {
                        store.reviseDrafts.remove(v.id)
                        store.changed()
                        onDismiss()
                        app.toast(tr("Отправлено на доработку"), tr("Агент ответит новой версией"))
                    }.onFailure { app.toasts.error(it); busy = false }
                }
            })
        },
    ) {
        ChipRow {
            listOf(tr("Короче"), tr("Другой заголовок"), tr("Меньше рекламы"), tr("Добавить цифры"), tr("Заменить картинку")).forEach { ph ->
                Chip(ph, false, { text = (if (text.isBlank()) ph else text.trimEnd('.', ' ') + ". " + ph).also { store.reviseDrafts[v.id] = it } })
            }
        }
        Input(text, { text = it; store.reviseDrafts[v.id] = it }, Modifier.fillMaxWidth().mark("revise-text"), placeholder = tr("Напишите, что изменить"), singleLine = false, minLines = 3)
        if (v.media.isNotEmpty()) Text(
            if (isVideo(v)) tr("Правки к моментам видео точнее ставить в редакторе правок.") else tr("Замечания к местам на картинке точнее ставить метками."),
            style = Type.caption, color = Kit.colors.mutedForeground,
        )
    }
}

/** «Отклонить»: the variant will not go out. A reason helps the agent, but is not required. */
@Composable
fun DeclineDialog(conn: String, p: Publication, v: Variant, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val store = LocalStore.current
    var text by remember { mutableStateOf("") }
    Dialog(onDismiss, tr("Отклонить вариант?"), "${Nets.of(v.network).title} · ${p.name}", icon = Lucide.X, tone = Tone.Danger, footer = {
        DialogActions(tr("Отклонить"), destructive = true, onCancel = onDismiss, onConfirm = {
            decline(app, store, conn, p, v, text.trim().ifEmpty { null })
            onDismiss()
        })
    }) {
        Text(tr("Вариант не выйдет. Это нельзя отменить — агенту можно будет поручить новый."), style = Type.caption, color = Kit.colors.mutedForeground)
        Input(text, { text = it }, Modifier.fillMaxWidth().mark("decline-text"), placeholder = tr("Причина (необязательно)"), singleLine = false, minLines = 2)
    }
}

/**
 * 06 — the queue of review: every variant that waits for the person. On a phone a card is swiped — right to
 * approve, left to send back; the buttons on the card do the same for those who do not swipe.
 */
@Composable
fun ReviewScreen(r: Route.Review) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    val q = rememberLoad(r.conn, r.project) { store.client.reviewQueue(r.conn, r.project) }
    // What an agent asks waits for the person too, though there is nothing to approve yet.
    val questions = rememberLoad(r.conn, r.project, "questions") { store.client.openQuestions(r.conn, r.project) }
    // Longest-waiting first: what has waited the most is the most urgent; variants without a date go last.
    val all = q.value?.groups.orEmpty().flatMap { g -> g.variants.filter { it.status == "pending_review" }.map { g.publication to it } }
        .sortedBy { (_, v) -> v.waitingSince?.let(::parseIsoMs) ?: Long.MAX_VALUE }
    val list = all.filter { matches(it.second, r.f) }
    val revising = all.firstOrNull { it.second.id == r.revise }
    val now = remember(q.value) { kotlin.time.Clock.System.now().toEpochMilliseconds() }
    Screen {
        Top(tr("Согласование"), if (all.isEmpty()) null else plural(all.size, "вариант ждёт решения", "варианта ждут решения", "вариантов ждут решения", "variant awaits your decision", "variants await your decision")) {
            RoundKey(Lucide.Share2, tr("Поделиться"), "link") { share(shareLink(store, r), tr("Согласование")) }
        }
        QuestionsPanel(r.conn, r.project, questions.value.orEmpty())
        Loads(q) {
            if (all.isNotEmpty()) ChipRow {
                listOf(null to tr("Все"), "post" to tr("Посты"), "video" to tr("Видео"), "story" to tr("Сторис")).forEach { (key, label) ->
                    Chip(label, r.f == key, { app.go(r.copy(f = key)) }, Modifier.mark("f:${key ?: "all"}"), count = all.count { matches(it.second, key) })
                }
            }
            if (compact && list.isNotEmpty()) Text(tr("Смахните вправо — утвердить, влево — на доработку"), style = Type.caption, color = Kit.colors.mutedForeground)
            if (list.isEmpty()) EmptyState(
                Lucide.CircleCheck,
                if (all.isEmpty()) tr("Всё согласовано") else tr("Здесь пусто"),
                if (all.isEmpty()) tr("Новые варианты появятся здесь, когда агенты их подготовят.") else tr("В этом виде ничего не ждёт."),
            ) { Button(tr("Открыть календарь"), onClick = { app.go(Route.Tasks(r.conn, r.project, view = "calendar")) }, variant = ButtonVariant.Outline) }
            else if (compact) list.forEach { (p, v) -> key(v.id) { SwipeCard(r.conn, p, v, now, { force -> approve(app, store, r.conn, p, v, { app.go(Route.Pub(r.conn, r.project, p.id, v.id, view = "time")) }, force) }, { app.go(r.copy(revise = v.id)) }) { app.go(Route.Pub(r.conn, r.project, p.id, v.id)) } } }
            else Grid(columns = 2) { list.forEach { (p, v) -> key(v.id) { QueueCard(r.conn, p, v, now, Modifier, { force -> approve(app, store, r.conn, p, v, { app.go(Route.Pub(r.conn, r.project, p.id, v.id, view = "time")) }, force) }, { app.go(r.copy(revise = v.id)) }) { app.go(Route.Pub(r.conn, r.project, p.id, v.id)) } } } }
        }
    }
    revising?.let { (p, v) -> ReviseDialog(r.conn, p, v) { app.go(r.copy(revise = null)) } }
}

@Composable
private fun SwipeCard(conn: String, p: Publication, v: Variant, now: Long, onApprove: (Boolean) -> Unit, onRevise: () -> Unit, onOpen: () -> Unit) {
    val scope = rememberCoroutineScope()
    val x = remember { Animatable(0f) }
    val limit = with(LocalDensity.current) { 96.dp.toPx() }
    val right = x.value > 0
    val armed = abs(x.value) >= limit
    Box(Modifier.fillMaxWidth().clip(PanelShape).background(if (x.value == 0f) Color.Transparent else if (right) Tone.Success.color() else Op.colors.revise)) {
        if (x.value != 0f) Row(
            Modifier.matchParentSize().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (right) Arrangement.Start else Arrangement.End,
        ) {
            Icon(if (right) Lucide.Check else Lucide.RotateCcw, null, size = 20.dp, tint = Color.White.copy(alpha = if (armed) 1f else 0.6f))
            Text(" " + if (right) tr("Утвердить") else tr("На доработку"), style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White.copy(alpha = if (armed) 1f else 0.6f))
        }
        QueueCard(
            conn, p, v, now,
            Modifier.offset { IntOffset(x.value.roundToInt(), 0) }.draggable(
                rememberDraggableState { d -> scope.launch { x.snapTo(x.value + d) } },
                Orientation.Horizontal,
                onDragStopped = {
                    val go = x.value
                    scope.launch {
                        x.animateTo(0f)
                        if (go >= limit) onApprove(false) else if (go <= -limit) onRevise()
                    }
                },
            ),
            onApprove, onRevise, onOpen,
        )
    }
}

@Composable
private fun QueueCard(conn: String, p: Publication, v: Variant, now: Long, modifier: Modifier, onApprove: (Boolean) -> Unit, onRevise: () -> Unit, onOpen: () -> Unit) {
    val net = Nets.of(v.network)
    val tall = isVideo(v) || v.format == "story"
    Column(
        modifier.fillMaxWidth().mark("queue:${v.id}").clip(PanelShape).background(Kit.colors.card).tap(hover = false, onClick = onOpen).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NetBadge(net, 30.dp)
            Column(Modifier.weight(1f)) {
                Text("${net.title} · ${formatLabel(v.format)}", style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(p.name, style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (v.waitingSince != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Lucide.Clock, null, size = 13.dp, tint = Tone.Warn.color())
                Text(tr("ждёт {0}", ago(v.waitingSince, now)), style = Type.caption, color = Kit.colors.mutedForeground)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(plainText(v.content), Modifier.weight(1f), style = Type.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Thumb(conn, v, Modifier.size(if (tall) 60.dp else 84.dp, if (tall) 84.dp else 64.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // A time already passed is shown in red: such a variant needs a new time before it is approved.
            val late = pastDue(p, v, now)
            val dateColor = if (late) Kit.colors.destructive else Kit.colors.mutedForeground
            Icon(Lucide.CalendarDays, null, size = 14.dp, tint = dateColor)
            Text(whenText(v.effectiveScheduledAt ?: p.scheduledAt), Modifier.weight(1f).mark("when:${v.id}"), style = Type.caption, color = dateColor, maxLines = 1)
            Button(tr("На доработку"), onClick = onRevise, variant = ButtonVariant.Outline, size = ButtonSize.Sm, modifier = Modifier.mark("revise:${v.id}"))
            ApproveButton(conn, v, Modifier.mark("approve:${v.id}"), ButtonSize.Sm) { force -> onApprove(force) }
        }
    }
}

/**
 * «Утвердить». While the variant has open edits the button is held back and says so; a long press offers to approve
 * it anyway (the edits then stay unhandled). [onApprove] gets `force` = true only from that offer.
 */
@Composable
fun ApproveButton(conn: String, v: Variant, modifier: Modifier = Modifier, size: ButtonSize = ButtonSize.Default, sendEdits: Boolean = true, onApprove: (force: Boolean) -> Unit) {
    val store = LocalStore.current
    val app = LocalApp.current
    val counts = rememberLoad(conn, v.id) { store.client.noteCounts(conn, v.id) }.value
    val open = counts?.open ?: 0
    val unsent = counts?.unsent ?: 0
    var ask by remember { mutableStateOf(false) }
    var send by remember { mutableStateOf(false) }
    if (open == 0) {
        Button(tr("Утвердить"), onClick = { onApprove(false) }, size = size, modifier = modifier)
        return
    }
    // The edits that were not sent yet are counted on their own button next to «Утвердить».
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    // The held button is drawn disabled; a layer above it takes the touches (a disabled button would swallow them).
    Box(modifier) {
        Button(tr("Утвердить"), onClick = {}, enabled = false, size = size, modifier = Modifier.mark("approve-held"))
        Box(
            Modifier.matchParentSize().mark("approve-hold").pointerInput(open) {
                detectTapGestures(
                    onTap = { app.toast(tr("Есть необработанные правки: {0}", open), tr("Отправьте правки агенту. Утвердить всё равно: удерживайте «Утвердить»."), "danger") },
                    onLongPress = { ask = true },
                )
            },
        )
    }
    // A caller with its own «Отправить правки» (the feed puts it where «На доработку» stands) asks for none here.
    if (unsent > 0 && sendEdits) Button(
        tr("Отправить правки ({0})", unsent), onClick = { send = true }, size = size, variant = ButtonVariant.Outline, leadingIcon = Lucide.Send,
        modifier = Modifier.mark("send-edits:${v.id}"),
    )
    }
    if (send) SendEditsDialog(conn, v, unsent) { send = false }
    if (ask) Dialog(
        { ask = false }, tr("Есть необработанные правки: {0}", open), tr("Правки ещё не обработаны агентом."), icon = Lucide.RotateCcw, tone = Tone.Warn,
        footer = { DialogActions(tr("Утвердить всё равно"), onCancel = { ask = false }, onConfirm = { ask = false; onApprove(true) }) },
    ) {
        Text(tr("Вариант выйдет без этих правок. Лучше отправить его на доработку: агент учтёт их и вернёт новую версию."), style = Type.caption, color = Kit.colors.mutedForeground)
    }
}

/**
 * «Отправить правки»: the edits placed on this variant and not sent yet go to the agent as one revise task.
 * By default only this variant; the switch sends the shared edits to the other platforms with the same video too.
 */
@Composable
fun SendEditsDialog(conn: String, v: Variant, count: Int, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val store = LocalStore.current
    var comment by remember { mutableStateOf("") }
    var all by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    Dialog(
        onDismiss, tr("Отправить правки"), "${Nets.of(v.network).title} · " + tr("правок: {0}", count), icon = Lucide.Send, tone = Tone.Warn,
        footer = {
            DialogActions(tr("Отправить"), enabled = !busy, onCancel = onDismiss, onConfirm = {
                busy = true
                store.scope.launch {
                    store.client.requestChanges(conn, v.id, comment.trim(), all).onSuccess {
                        store.changed()
                        onDismiss()
                        app.toast(tr("Правки отправлены"), tr("Агент ответит новой версией"))
                    }.onFailure { app.toasts.error(it); busy = false }
                }
            })
        },
    ) {
        Text(tr("Агент получит задание доработать только этот вариант и учтёт правки."), style = Type.caption, color = Kit.colors.mutedForeground)
        SwitchItem(tr("И на другие площадки с этим видео"), all, { all = it }, Modifier.mark("send-edits-all"))
        Input(comment, { comment = it }, Modifier.fillMaxWidth().mark("send-edits-comment"), placeholder = tr("Общий комментарий (необязательно)"), singleLine = false, minLines = 2)
    }
}
