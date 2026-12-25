package op.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Bot
import com.composables.icons.lucide.ChartNoAxesColumn
import com.composables.icons.lucide.ClipboardCheck
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.MessageCircle
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.TriangleAlert
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonSize
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import cx.m42.superizer.kit.TextVariant
import op.LocalApp
import op.LocalStore
import op.Route
import op.Tab
import op.i18n.tr
import op.mark
import op.media.rememberLinkSharer
import op.rememberLoad
import op.theme.Type
import op.ui.kit.Grid
import op.ui.kit.IconTile
import op.ui.kit.Nets
import op.ui.kit.Page
import op.ui.kit.Panel
import op.ui.kit.RowLine
import op.ui.parts.Line
import op.ui.kit.Tone
import op.ui.kit.ago
import op.ui.kit.byWindow
import op.ui.kit.color
import op.ui.kit.compact
import op.ui.kit.formatLabel
import op.ui.kit.whenText
import op.ui.parts.NetBadge
import op.ui.parts.Progress
import op.ui.parts.RoundKey
import op.ui.parts.Thumb
import op.ui.parts.plainText
import openpost.data.Task
import openpost.data.TaskQuestion
import openpost.data.Variant
import openpost.data.calendar
import openpost.data.openQuestions
import openpost.data.tasks

/** 02 — a project's home: what waits for the person, what the agents are doing, what goes out next, what happened. */
@Composable
fun HomeScreen(conn: String, projectId: String) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    val p = store.project(conn, projectId)
    LaunchedEffect(conn) { store.refreshAssistant(conn) }
    val running = rememberLoad(conn, projectId, "running") { store.client.tasks(conn, projectId, listOf("claimed"), 10) }
    val questions = rememberLoad(conn, projectId, "questions") { store.client.openQuestions(conn, projectId) }
    val now = remember(store.version) { kotlin.time.Clock.System.now() }
    val upcoming = rememberLoad(conn, projectId, "upcoming") {
        store.client.calendar(conn, projectId, now.toString(), (now + kotlin.time.Duration.parse("30d")).toString())
    }
    if (p == null) {
        Page { Text(if (store.loadedOnce) tr("Проект не найден") else tr("Загрузка…"), variant = TextVariant.H3) }
        return
    }
    val phone = compact
    Page {
        // At the very top, as a social network has them: what waits to be looked at, and the way into the feed.
        StoriesShelf(conn, projectId)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(p.name, variant = if (phone) TextVariant.H2 else TextVariant.H1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(store.connection(conn)?.title ?: "", variant = TextVariant.Muted)
            }
            RoundKey(Lucide.Share2, tr("Поделиться"), "link") { share(shareLink(store, Route.Home(conn, projectId)), p.name) }
            Button(onClick = { app.go(Route.TaskNew(conn, projectId)) }, Modifier.mark("new-task"), size = if (phone) ButtonSize.Sm else ButtonSize.Default) {
                Icon(Lucide.Plus, null, size = 18.dp)
                Text(if (phone) tr("Задание") else tr("Создать задание"))
            }
        }
        Grid(columns = byWindow(2, 4, 4), gap = byWindow(10.dp, 12.dp, 14.dp)) {
            Tile("waiting", Lucide.Clock, Tone.Warn, tr("Ждут согласования"), p.counters.pendingReview) { app.go(Tab.Review) }
            Tile("tasks", Lucide.ClipboardCheck, Tone.Brand, tr("Задания в работе"), p.counters.tasksOpen) { app.go(Route.Tasks(conn, projectId)) }
            Tile("help", Lucide.TriangleAlert, Tone.Danger, tr("Нужна помощь"), p.counters.needsHelp) { app.go(Route.Tasks(conn, projectId, pf = "help")) }
            Tile("published", Lucide.ChartNoAxesColumn, Tone.Success, tr("Опубликовано за неделю"), p.counters.publishedLast7d) { app.go(Route.Tasks(conn, projectId, pf = "out")) }
        }
        if (store.assistant[conn] == true) {
            Panel(flush = true) {
                Line(
                    tr("Спросить ассистента"), Modifier.mark("home:assistant"), sub = tr("Про посты, планы и задания — и поручить дело"), chevron = true,
                    leading = { Icon(Lucide.Sparkles, null, size = 20.dp) }, onClick = { app.openAssistant(conn) },
                )
            }
        }
        QuestionsPanel(conn, projectId, questions.value.orEmpty())
        val agents: @Composable () -> Unit = {
            Panel(title = tr("Сейчас делают агенты"), flush = true) {
                val list = running.value?.items.orEmpty()
                if (list.isEmpty()) Text(if (running.loading && running.value == null) tr("Загрузка…") else tr("Агенты сейчас ничего не делают"), Modifier.padding(16.dp), style = Type.caption, color = Kit.colors.mutedForeground)
                list.forEachIndexed { i, t ->
                    if (i > 0) RowLine(inset = 16.dp)
                    AgentRow(t) { app.go(Route.Task(conn, projectId, t.id)) }
                }
            }
        }
        val next: @Composable () -> Unit = {
            Panel(title = tr("Ближайшие публикации"), flush = true) {
                val list = upcoming.value.orEmpty().filter { it.status in setOf("approved", "scheduled", "pending_review") }
                    .sortedBy { it.effectiveScheduledAt ?: "~" }.take(if (phone) 3 else 5)
                if (list.isEmpty()) Text(tr("Пока ничего не запланировано"), Modifier.padding(16.dp), style = Type.caption, color = Kit.colors.mutedForeground)
                list.forEachIndexed { i, v ->
                    if (i > 0) RowLine(inset = 16.dp)
                    UpcomingRow(conn, v) { app.go(Route.Pub(conn, projectId, v.publicationId, v.id)) }
                }
            }
        }
        if (phone) {
            agents()
            next()
        } else Grid(columns = 2, gap = 16.dp) {
            agents()
            next()
        }
        val events = store.notices[conn].orEmpty().filter { it.projectId == projectId }.take(8)
        Notices(tr("Последние события"), events, tr("Событий пока нет"), sub = { ago(it.createdAt, kotlin.time.Clock.System.now().toEpochMilliseconds()) }) {
            app.go(noticeRoute(conn, it))
        }
    }
}

/** The agents' open questions, on the home and above the review queue: a tap opens the task, where it is answered. */
@Composable
internal fun QuestionsPanel(conn: String, projectId: String, list: List<TaskQuestion>) {
    if (list.isEmpty()) return
    val app = LocalApp.current
    Panel(Modifier.mark("questions"), title = tr("Вопросы агентов"), flush = true) {
        list.forEachIndexed { i, q ->
            if (i > 0) RowLine(inset = 58.dp)
            Row(Modifier.fillMaxWidth().opMark("question:${q.id}").opTap { app.go(Route.Task(conn, projectId, q.taskId)) }.padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconTile(Lucide.MessageCircle, Tone.Warn, size = 30.dp)
                Column(Modifier.weight(1f)) {
                    Text(q.question, style = Type.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(q.task?.title ?: "", style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun AgentRow(t: Task, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().opMark("agent:${t.id}").opTap(onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconTile(Lucide.Bot, Tone.Brand, size = 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text((t.workerName ?: tr("Агент")) + " — " + t.title, style = Type.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val percent = t.progress?.percent
            if (percent != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Progress(percent / 100f, Tone.Brand.color(), Modifier.weight(1f))
                Text("$percent%", style = Type.num, color = Kit.colors.mutedForeground)
            }
            t.progress?.message?.let { Text(it, style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun UpcomingRow(conn: String, v: Variant, onClick: () -> Unit) {
    val net = Nets.of(v.network)
    Row(
        Modifier.fillMaxWidth().opMark("upcoming:${v.id}").opTap(onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        NetBadge(net, 32.dp, Modifier.align(Alignment.Top))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("${net.title} · ${formatLabel(v.format)} · ${whenText(v.effectiveScheduledAt)}", style = Type.caption.copy(fontWeight = FontWeight.Medium), color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(plainText(v.content), style = Type.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (v.media.isNotEmpty()) Box { Thumb(conn, v, Modifier.size(width = 72.dp, height = 52.dp)) }
    }
}
