package op.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import op.ui.kit.tap
import com.composables.icons.lucide.X
import openpost.data.Variant
import op.ui.kit.VariantStatus
import op.ui.kit.RemoteImage
import com.composables.icons.lucide.Play
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ClipboardCheck
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.MessageCircle
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.Share2
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonSize
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.ChoiceItem
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Input
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.SwitchItem
import cx.m42.superizer.kit.Text
import cx.m42.superizer.kit.TextVariant
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import op.LocalApp
import op.LocalStore
import op.Route
import op.i18n.tr
import op.mark
import op.media.rememberLinkSharer
import op.rememberLoad
import op.theme.Op
import op.theme.Type
import op.ui.kit.Chip
import op.ui.kit.EmptyState
import op.ui.kit.Nets
import op.ui.kit.Panel
import op.ui.kit.RowLine
import op.ui.kit.TaskStatus
import op.ui.kit.Tone
import op.ui.kit.ago
import op.ui.kit.color
import op.ui.kit.compact
import op.ui.kit.formatLabel
import op.ui.parts.ChipRow
import op.ui.parts.Label
import op.ui.parts.Line
import op.ui.parts.NetBadge
import op.ui.parts.Progress
import op.ui.parts.RoundKey
import op.ui.parts.Screen
import op.ui.parts.Seg
import op.ui.parts.TaskPill
import op.ui.parts.Top
import openpost.data.Task
import openpost.data.TaskQuestion
import openpost.data.accounts
import openpost.data.answerQuestion
import openpost.data.cancelTask
import openpost.data.chunks
import openpost.data.completeTask
import openpost.data.createTask
import openpost.data.postTypes
import openpost.data.sendEdits
import openpost.data.unsentEdits
import openpost.data.discardEdits
import op.ui.kit.ConfirmDialog
import openpost.data.task
import openpost.data.tasks
import openpost.data.topics
import openpost.data.vars

private fun taskType(t: String): String = when (t) {
    "generate" -> tr("Подготовка поста")
    "revise" -> tr("Доработка")
    "publish" -> tr("Публикация")
    "update_listing" -> tr("Обновление карточки")
    "verify" -> tr("Проверка выхода")
    "unschedule" -> tr("Снятие из очереди")
    "check_feedback" -> tr("Проверка отзывов")
    "manual" -> tr("Напоминание человеку")
    else -> t
}

/** [hidden]: failed tasks that are no longer errors (solved on their own or swept away): they show in «Все», not in «Ошибки». */
private fun matches(t: Task, f: String?, hidden: Set<String>): Boolean = when (f) {
    "running" -> t.status == "claimed"
    "queued" -> t.status == "pending"
    "failed" -> t.status == "failed" && t.id !in hidden
    else -> true
}

/** 03 — «Публикации»: the publications, the agents' tasks (a list with filters or a board by status), the calendar. */
@Composable
fun TasksScreen(r: Route.Tasks) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    val l = rememberLoad(r.conn, r.project) { store.client.tasks(r.conn, r.project, limit = 200) }
    Screen {
        val view = r.view ?: if (r.f != null) "list" else "pubs"
        val tasksView = view == "list" || view == "board"
        Top(if (tasksView) tr("Задания") else tr("Публикации"), if (tasksView) l.value?.let { tr("всего: {0}", it.total) } else null, back = false) {
            RoundKey(Lucide.Share2, tr("Поделиться"), "link") { share(shareLink(store, r), if (tasksView) tr("Задания") else tr("Публикации")) }
            Button(tr("Новое"), onClick = { app.go(Route.TaskNew(r.conn, r.project)) }, size = ButtonSize.Sm, leadingIcon = Lucide.Plus, modifier = Modifier.mark("new-task"))
        }
        Seg(
            listOf("pubs" to tr("Публикации"), "list" to tr("Задания"), "board" to tr("Доска"), "calendar" to tr("Календарь")), view,
            { app.go(Route.Tasks(r.conn, r.project, view = it.takeIf { v -> v != "pubs" }, pf = r.pf.takeIf { _ -> it == "pubs" })) },
            Modifier.mark("pubs-view"),
        )
        // The calendar is the month first: the edits to send stay in the other views.
        if (view != "calendar") UnsentPanel(r)
        if (view == "pubs") PublicationsList(r) else if (view == "calendar") PublicationsCalendar(r) else Loads(l) { page ->
            val all = page.items.sortedByDescending { it.createdAt }
            val hidden = hiddenFailures(page.items)
            if (r.view == "board") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf("pending", "claimed", "done", "failed").forEach { status ->
                        Column(Modifier.width(260.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val column = all.filter { it.status == status && (status != "failed" || it.id !in hidden) }
                            Label(TaskStatus.label(status) + " · " + column.size)
                            column.take(20).forEach { t ->
                                Panel(Modifier.mark("task:${t.id}"), onClick = { app.go(Route.Task(r.conn, r.project, t.id)) }, gap = 6.dp) {
                                    Text(t.title, style = Type.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    Text(taskType(t.type), style = Type.caption, color = Kit.colors.mutedForeground)
                                }
                            }
                        }
                    }
                }
            } else {
                ChipRow {
                    listOf(null to tr("Все"), "running" to tr("В работе"), "queued" to tr("В очереди"), "failed" to tr("Ошибки")).forEach { (key, label) ->
                        Chip(label, r.f == key, { app.go(r.copy(view = "list", f = key)) }, Modifier.mark("f:${key ?: "all"}"), count = all.count { matches(it, key, hidden) })
                    }
                }
                val errors = all.filter { matches(it, "failed", hidden) }
                if (r.f == "failed" && errors.isNotEmpty()) Button(
                    tr("Скрыть все ошибки ({0})", errors.size), variant = ButtonVariant.Outline, size = ButtonSize.Sm,
                    modifier = Modifier.mark("dismiss-all-errors"), onClick = { DismissedTasks.add(errors.map { it.id }); app.toast(tr("Ошибки скрыты")) },
                )
                // Newest first: the list was the server's order, oldest on top.
                val list = all.filter { matches(it, r.f, hidden) }.sortedByDescending { it.createdAt }
                if (list.isEmpty()) EmptyState(Lucide.ClipboardCheck, tr("Заданий нет"), tr("Здесь появятся задания агентов"))
                else Panel(flush = true, gap = 0.dp) {
                    val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
                    list.forEachIndexed { i, t ->
                        if (i > 0) RowLine(inset = 16.dp)
                        TaskCard(r.conn, t, now, t.id in hidden, Modifier.mark("task:${t.id}").opTap { app.go(Route.Task(r.conn, r.project, t.id)) })
                    }
                }
            }
        }
    }
}

/** A task in the list: a 65×65 picture of what is inside, the title, the platform and format, the text, who and when. */
@Composable
private fun TaskCard(conn: String, t: Task, now: Long, hidden: Boolean, modifier: Modifier) {
    val v = t.variant
    val net = v?.network?.takeIf { it.isNotBlank() }
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TaskThumb(conn, v, t.type)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(taskType(t.type), Modifier.weight(1f), style = Type.caption.copy(fontWeight = FontWeight.Medium), color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (t.openQuestionCount > 0) Icon(Lucide.MessageCircle, tr("Вопрос агента"), size = 16.dp, tint = Tone.Warn.color())
                TaskStateBadge(t, hidden)
                if (t.status == "failed" && !hidden) Box(Modifier.size(24.dp).clip(CircleShape).tap { DismissedTasks.add(listOf(t.id)) }.mark("dismiss:${t.id}"), contentAlignment = Alignment.Center) {
                    Icon(Lucide.X, tr("Скрыть ошибку"), size = 16.dp, tint = Kit.colors.mutedForeground)
                }
            }
            Text(v?.publication?.name?.takeIf { it.isNotBlank() } ?: t.title, style = Type.bodyMedium.copy(fontWeight = FontWeight.Medium), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (v != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (net != null) NetBadge(net, 16.dp)
                    Text(
                        listOfNotNull(v.account?.name?.takeIf { it.isNotBlank() } ?: net?.let { Nets.of(it).title }, v.format.takeIf { it.isNotBlank() }?.let { formatLabel(it) }, VariantStatus.label(v.status).takeIf { v.status.isNotBlank() }).joinToString(" · "),
                        style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (v.content.isNotBlank()) Text(v.content.trim().replace('\n', ' '), style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(
                listOfNotNull(t.workerName, t.progress?.percent?.let { "$it%" }, ago(t.createdAt, now).takeIf { it.isNotBlank() }).joinToString(" · "),
                style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (t.status == "claimed") t.progress?.percent?.let { Progress(it / 100f, Tone.Brand.color()) }
        }
    }
}

/** 65×65: the first picture or a frame of the video (with ▶); without media — the platform's colour with its mark, or the task's type icon. */
@Composable
private fun TaskThumb(conn: String, v: Variant?, type: String) {
    val media = v?.media?.firstOrNull()
    Box(Modifier.size(65.dp).clip(RoundedCornerShape(12.dp)).background(Kit.colors.muted), contentAlignment = Alignment.Center) {
        if (media != null) {
            RemoteImage(conn, media.previewUrl ?: media.url.takeIf { media.isImage }, Modifier.fillMaxSize())
            if (media.isVideo) Box(Modifier.size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                Icon(Lucide.Play, null, size = 12.dp, tint = Color.White)
            }
        } else if (v != null && v.network.isNotBlank()) NetBadge(v.network, 36.dp)
        else Icon(if (type == "manual") Lucide.MessageCircle else Lucide.ClipboardCheck, null, size = 24.dp, tint = Kit.colors.mutedForeground)
    }
}

/**
 * «Правки к отправке»: variants waiting for review whose edits were placed but not sent. Pick some (or all) and send
 * them in one go; each variant gets its own revise task. Or cancel them.
 */
@Composable
private fun UnsentPanel(r: Route.Tasks) {
    val app = LocalApp.current
    val store = LocalStore.current
    val l = rememberLoad(r.conn, r.project) { store.client.unsentEdits(r.conn, r.project) }
    val items = l.value.orEmpty()
    var picked by remember { mutableStateOf(setOf<String>()) }
    var comment by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    if (items.isEmpty()) return
    // Rows that disappeared (sent elsewhere, or by a live update) leave the selection.
    val chosen = items.filter { it.variantId in picked }
    val total = chosen.sumOf { it.count }
    Panel(title = tr("Правки к отправке") + " · ${items.size}", gap = 4.dp, modifier = Modifier.mark("unsent-edits")) {
        SwitchItem(tr("Выбрать все"), chosen.size == items.size, { on -> picked = if (on) items.map { it.variantId }.toSet() else emptySet() }, Modifier.mark("unsent:all"))
        items.forEach { u ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SwitchItem(
                    "${u.publicationName} · ${u.accountName} — " + tr("правок: {0}", u.count), u.variantId in picked,
                    { on -> picked = if (on) picked + u.variantId else picked - u.variantId },
                    Modifier.weight(1f).mark("unsent:${u.variantId}"),
                )
                Button(tr("Открыть"), onClick = { app.go(Route.Pub(r.conn, r.project, u.publicationId, u.variantId)) }, size = ButtonSize.Sm, variant = ButtonVariant.Ghost)
            }
        }
        Input(comment, { comment = it }, Modifier.fillMaxWidth().mark("unsent:comment"), placeholder = tr("Общий комментарий (необязательно)"))
        Button(
            if (chosen.isEmpty()) tr("Отправить выбранные") else tr("Отправить выбранные ({0}: правок {1})", chosen.size, total),
            onClick = {
                busy = true
                store.scope.launch {
                    store.client.sendEdits(r.conn, chosen.map { it.variantId }, comment.trim().ifEmpty { null }).onSuccess {
                        picked = emptySet(); comment = ""
                        store.changed()
                        app.toast(tr("Правки отправлены"), tr("Агент ответит новыми версиями"))
                    }.onFailure { app.toasts.error(it) }
                    busy = false
                }
            },
            enabled = chosen.isNotEmpty() && !busy, loading = busy, leadingIcon = Lucide.Send, modifier = Modifier.fillMaxWidth().mark("unsent:send"),
        )
        Button(
            tr("Отменить выбранные"), onClick = { confirming = true }, variant = ButtonVariant.Outline,
            enabled = chosen.isNotEmpty() && !busy, leadingIcon = Lucide.Trash2, modifier = Modifier.fillMaxWidth().mark("unsent:discard"),
        )
    }
    if (confirming) ConfirmDialog(
        title = tr("Отменить правки ({0})?", total),
        text = tr("Неотправленные правки выбранных вариантов удалятся, общие — на всех площадках. Переоткрытые вернутся к прежнему ответу агента. Вернуть удалённое нельзя."),
        confirm = tr("Отменить правки"), destructive = true,
        onDismiss = { confirming = false },
        onConfirm = {
            confirming = false
            busy = true
            store.scope.launch {
                store.client.discardEdits(r.conn, chosen.map { it.variantId }).onSuccess {
                    picked = emptySet()
                    store.changed()
                    app.toast(tr("Правки отменены"))
                }.onFailure { app.toasts.error(it) }
                busy = false
            }
        },
    )
}

/** The agent's question with its options and a field of one's own. */
@Composable
private fun QuestionPanel(conn: String, q: TaskQuestion) {
    val app = LocalApp.current
    val store = LocalStore.current
    // The agent's guess arrives ticked; the person unticks and adds.
    var selected by remember(q.id) { mutableStateOf(q.options.filter { it.recommended == true }.map { it.label }.toSet()) }
    var text by remember(q.id) { mutableStateOf("") }
    var busy by remember(q.id) { mutableStateOf(false) }
    val ideas = q.kind == "ideas"
    val uri = LocalUriHandler.current
    Panel(title = q.header ?: if (ideas) tr("Какие идеи взять?") else tr("Вопрос агента"), gap = 10.dp) {
        Text(q.question, Modifier.mark("question-text"), style = Type.bodyMedium)
        q.options.forEach { o ->
            val advised = tr("агент советует").takeIf { o.recommended == true }
            ChoiceItem(o.label, o.label in selected, {
                selected = if (q.multiSelect) { if (o.label in selected) selected - o.label else selected + o.label } else setOf(o.label)
            }, Modifier.mark("option:${o.label}"), description = listOfNotNull(advised, o.description).joinToString(" · ").ifEmpty { null })
            linksIn(o.description).forEach { url ->
                Text(hostOf(url) + " ↗", Modifier.mark("source:$url").opTap { runCatching { uri.openUri(url) } }.padding(horizontal = 16.dp), style = Type.caption, color = Op.colors.brandText)
            }
        }
        if (q.allowOther || q.options.isEmpty()) Input(text, { text = it }, Modifier.fillMaxWidth().mark("answer-text"), placeholder = if (ideas) tr("Своя идея или пожелание (необязательно)") else tr("Свой ответ"), singleLine = false, minLines = 2)
        Button(if (ideas && selected.isNotEmpty()) tr("Взять в работу ({0})", selected.size) else tr("Ответить"), enabled = (selected.isNotEmpty() || text.isNotBlank()) && !busy, loading = busy, modifier = Modifier.mark("answer-send"), onClick = {
            busy = true
            store.scope.launch {
                store.client.answerQuestion(conn, q.id, selected.toList(), text.trim().ifEmpty { null })
                    .onSuccess { store.changed(); app.toast(tr("Ответ отправлен агенту")) }
                    .onFailure { app.toasts.error(it) }
                busy = false
            }
        })
    }
}

/** The sources an option's description names. */
internal fun linksIn(text: String?): List<String> =
    Regex("https?://[^\\s<>()\"«»]+[^\\s<>()\"«».,;:!?]").findAll(text.orEmpty()).map { it.value }.distinct().toList()

internal fun hostOf(url: String): String = url.substringAfter("://").substringBefore('/').substringBefore('?').removePrefix("www.")

/** 04 — a task: the stages of the agent, its question, the attached chunks, the publication, the log. */
@Composable
fun TaskScreen(r: Route.Task) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    val l = rememberLoad(r.conn, r.task) { store.client.task(r.conn, r.task) }
    Screen {
        Top(l.value?.task?.title ?: tr("Задание"), l.value?.task?.let { taskType(it.type) }) {
            RoundKey(Lucide.Share2, tr("Поделиться"), "link") { share(shareLink(store, r), l.value?.task?.title) }
        }
        Loads(l) { c ->
            val t = c.task
            val open = c.questions.filter { it.status == "open" }
            Panel(gap = 10.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TaskPill(t.status, asking = open.isNotEmpty())
                    Text(listOfNotNull(t.workerName, t.lastActivityAt?.let { tr("активность {0} назад", ago(it, kotlin.time.Clock.System.now().toEpochMilliseconds())) }).joinToString(" · "), Modifier.weight(1f), style = Type.caption, color = Kit.colors.mutedForeground)
                }
                t.progress?.percent?.let { Progress(it / 100f, Tone.Brand.color()) }
                t.progress?.stages?.forEach { s ->
                    val mark = when (s.status) { "done" -> "✓"; "active" -> "•"; "failed" -> "×"; "skipped" -> "–"; else -> "○" }
                    Text("$mark  ${s.title}", style = Type.bodyMedium, color = if (s.status == "pending") Kit.colors.mutedForeground else Kit.colors.foreground)
                }
                t.instructions?.takeIf { it.isNotBlank() }?.let { Text(it, style = Type.caption, color = Kit.colors.mutedForeground) }
                t.lastError?.let { Text(it, style = Type.caption, color = Kit.colors.destructive) }
            }
            open.forEach { QuestionPanel(r.conn, it) }
            c.questions.filter { it.status == "answered" }.forEach { q ->
                Panel(title = tr("Отвеченный вопрос"), gap = 6.dp) {
                    Text(q.question, style = Type.bodyMedium)
                    Text(listOfNotNull(q.answer?.selected?.joinToString()?.takeIf { it.isNotEmpty() }, q.answer?.text).joinToString(" — "), Modifier.mark("answered"), style = Type.caption, color = Kit.colors.mutedForeground)
                }
            }
            val pub = c.publication
            Panel(flush = true, gap = 0.dp) {
                // An ideas run writes several posts: all of them, else the task's own one.
                if (t.madePublications.size > 1) t.madePublications.forEachIndexed { i, made ->
                    if (i > 0) RowLine(inset = 16.dp)
                    Line(tr("Публикация"), Modifier.mark("task-made:${made.id}"), sub = made.name, chevron = true, onClick = { app.go(Route.Pub(r.conn, r.project, made.id)) })
                }
                else if (pub != null) Line(tr("Публикация"), Modifier.mark("task-pub"), sub = pub.name, chevron = true, onClick = { app.go(Route.Pub(r.conn, r.project, pub.id, c.variant?.id)) })
                c.accounts.forEach { a ->
                    RowLine(inset = 16.dp)
                    Line(a.name, sub = Nets.of(a.socialNetwork).title, leading = { NetBadge(a.socialNetwork) })
                }
            }
            if (c.chunks.isNotEmpty()) Panel(title = tr("Чанки"), flush = true) {
                c.chunks.forEach { Line(it.name, sub = listOfNotNull(it.version?.let { v -> tr("версия {0}", v) }, it.note).joinToString(" · ")) }
            }
            if (c.log.isNotEmpty()) Panel(title = tr("Журнал"), gap = 8.dp) {
                c.log.takeLast(30).forEach { e ->
                    Text(ago(e.createdAt, kotlin.time.Clock.System.now().toEpochMilliseconds()) + " · " + e.message, style = Type.caption, color = if (e.level == "error") Kit.colors.destructive else Kit.colors.mutedForeground)
                }
            }
            if (t.status == "failed" && !DismissedTasks.has(t.id)) Button(tr("Скрыть ошибку"), variant = ButtonVariant.Outline, modifier = Modifier.mark("task-dismiss"), onClick = { DismissedTasks.add(listOf(t.id)); app.toast(tr("Ошибка скрыта")) })
            if (t.status == "pending" || t.status == "claimed") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fun act(block: suspend () -> Result<Unit>, done: String) {
                    store.scope.launch { block().onSuccess { store.changed(); app.toast(done) }.onFailure { app.toasts.error(it) } }
                }
                Button(tr("Отменить задание"), variant = ButtonVariant.Outline, modifier = Modifier.mark("task-cancel"), onClick = { act({ store.client.cancelTask(r.conn, t.id) }, tr("Задание отменено")) })
                if (t.type == "manual") Button(tr("Сделано"), onClick = { act({ store.client.completeTask(r.conn, t.id) }, tr("Отмечено выполненным")) })
            }
        }
    }
}

/** 05 — a new task: what to do, the post type, the platform to try first, the topic, chunks, the time. */
@Composable
fun TaskNewScreen(r: Route.TaskNew) {
    val app = LocalApp.current
    val store = LocalStore.current
    val accounts = rememberLoad(r.conn, r.project, "accounts") { store.client.accounts(r.conn, r.project) }
    val types = rememberLoad(r.conn, r.project, "types") { store.client.postTypes(r.conn, r.project) }
    val topics = rememberLoad(r.conn, r.project, "topics") { store.client.topics(r.conn, r.project) }
    val chunks = rememberLoad(r.conn, r.project, "chunks") { store.client.chunks(r.conn, r.project) }
    var text by remember { mutableStateOf("") }
    var type by remember { mutableStateOf<String?>(null) }
    var prototype by remember { mutableStateOf<String?>(null) }
    var topic by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    var busy by remember { mutableStateOf(false) }
    val postType = types.value?.firstOrNull { it.id == type } ?: types.value?.firstOrNull { it.isDefault } ?: types.value?.firstOrNull()
    val platforms = accounts.value.orEmpty().filter { it.isActive && (postType == null || it.id in postType.accountIds) }
    Screen {
        Top(tr("Новое задание"), store.project(r.conn, r.project)?.name)
        Panel(title = tr("Что сделать"), gap = 10.dp) {
            Input(text, { text = it }, Modifier.fillMaxWidth().mark("task-text"), placeholder = tr("Например: пост о новой функции доставки"), singleLine = false, minLines = 4)
        }
        Panel(title = tr("Тип поста"), gap = 10.dp) {
            ChipRow { types.value.orEmpty().forEach { t -> Chip(t.name, postType?.id == t.id, { type = t.id; prototype = null }, Modifier.mark("type:${t.id}")) } }
            Label(tr("Сначала на одной площадке"))
            Text(tr("Агент сделает пост для неё; после вашего утверждения — для остальных."), style = Type.caption, color = Kit.colors.mutedForeground)
            ChipRow { platforms.forEach { a -> Chip(Nets.of(a.socialNetwork).title, prototype == a.id, { prototype = a.id }, Modifier.mark("platform:${a.id}")) } }
        }
        Panel(title = tr("Тема"), gap = 10.dp) {
            ChipRow {
                Chip(tr("Без темы"), topic == null, { topic = null })
                topics.value.orEmpty().forEach { t -> Chip(t.name, topic == t.id, { topic = t.id }, Modifier.mark("topic:${t.id}")) }
            }
        }
        val usable = chunks.value.orEmpty().filter { it.isActive }
        if (usable.isNotEmpty()) Panel(title = tr("Чанки"), gap = 4.dp) {
            usable.forEach { c -> SwitchItem(c.name, c.id in picked, { on -> picked = if (on) picked + c.id else picked - c.id }, Modifier.mark("chunk:${c.id}")) }
        }
        Button(tr("Создать задание"), modifier = Modifier.fillMaxWidth().mark("task-create"), enabled = text.isNotBlank() && prototype != null && !busy, loading = busy, onClick = {
            busy = true
            val first = prototype!!
            val input = vars(
                *listOfNotNull(
                    "projectId" to r.project,
                    "type" to "generate",
                    "title" to text.trim().lineSequence().first().take(80),
                    "instructions" to text.trim(),
                    postType?.let { "postTypeId" to it.id },
                    "accountIds" to JsonArray((postType?.accountIds ?: listOf(first)).map { JsonPrimitive(it) }),
                    "prototypeAccountId" to first,
                    topic?.let { "topicId" to it },
                    picked.takeIf { it.isNotEmpty() }?.let { "chunkIds" to it.toList() },
                ).toTypedArray(),
            )
            store.scope.launch {
                store.client.createTask(r.conn, input)
                    .onSuccess { store.changed(); app.go(Route.Task(r.conn, r.project, it.id)); app.toast(tr("Задание создано")) }
                    .onFailure { app.toasts.error(it) }
                busy = false
            }
        })
        if (prototype == null) Text(tr("Выберите площадку, с которой начать"), variant = TextVariant.Muted)
    }
}
