package op.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ChartNoAxesColumn
import com.composables.icons.lucide.ClipboardCheck
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.LogIn
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessageCircle
import com.composables.icons.lucide.TriangleAlert
import com.composables.icons.lucide.WifiOff
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import cx.m42.superizer.kit.TextVariant
import op.LocalApp
import op.Route
import openpost.contract.OpConnection
import openpost.data.Project
import op.LocalStore
import op.ui.kit.connColor
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import op.i18n.plural
import op.i18n.tr
import op.mark
import op.theme.Type
import op.ui.kit.Chip
import op.ui.kit.Grid
import op.ui.kit.IconTile
import op.ui.kit.Panel
import op.ui.kit.RowLine
import op.ui.kit.Tone
import op.ui.kit.byWindow
import op.ui.kit.color
import op.ui.kit.compact
import op.ui.kit.tap
import op.ui.parts.Banner
import op.ui.parts.ChipRow
import op.ui.parts.ConnDot
import op.ui.parts.CountBadge
import op.ui.parts.Line
import op.ui.parts.Screen
import op.ui.parts.Seg
import op.ui.parts.Top

/** «Сводка | Проекты»: the two faces of «Все аккаунты». */
@Composable
private fun AllTabs(at: String) {
    val app = LocalApp.current
    Seg(listOf("summary" to tr("Сводка"), "projects" to tr("Проекты")), at, { app.go(if (it == "summary") Route.Summary else Route.Projects()) }, if (compact) Modifier.fillMaxWidth() else Modifier, fill = compact)
}

@Composable
private fun ConnHead(c: OpConnection) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ConnDot(connColor(c.color), 12.dp)
        Text(c.title, style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
        Text(c.server.substringAfter("://") + (if (c.userName.isNotEmpty()) " · " + c.userName else ""), Modifier.weight(1f), style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ConnTrouble(c: OpConnection) {
    val app = LocalApp.current
    when {
        !c.signedIn -> Banner(tr("Нужен вход — данные могли устареть"), Tone.Warn, Lucide.LogIn, action = tr("Открыть")) { app.go(Route.Connections(c.id)) }
        !c.reachable -> Banner(tr("Сервер недоступен. Показаны данные последнего обновления."), Tone.Danger, Lucide.WifiOff, action = tr("Открыть")) { app.go(Route.Connections(c.id)) }
        else -> LocalStore.current.errors[c.id]?.let { Banner(it, Tone.Danger, Lucide.WifiOff) }
    }
}

/** 01 — the projects of every connected account, under the connection they belong to. */
@Composable
fun ProjectsScreen(r: Route.Projects) {
    val app = LocalApp.current
    val store = LocalStore.current
    val connections by store.session.connections.collectAsState()
    val all = store.projects.values.flatten()
    Screen {
        Top(tr("Проекты"), plural(all.size, "проект", "проекта", "проектов", "project", "projects") + " · " + plural(connections.size, "подключение", "подключения", "подключений", "connection", "connections"))
        AllTabs("projects")
        ChipRow {
            Chip(tr("Все аккаунты"), r.f == null, { app.go(Route.Projects()) })
            connections.forEach { c -> Chip(c.title, r.f == c.id, { app.go(Route.Projects(c.id)) }, Modifier.mark("conn:${c.id}"), count = store.projects[c.id].orEmpty().size) }
        }
        if (!store.loadedOnce && all.isEmpty()) Text(tr("Загрузка…"), variant = TextVariant.Muted)
        connections.filter { r.f == null || it.id == r.f }.forEach { c ->
            ConnHead(c)
            ConnTrouble(c)
            Grid(columns = byWindow(1, 2, 3)) {
                store.projects[c.id].orEmpty().forEach { p ->
                    Panel(Modifier.mark("project:${c.id}:${p.id}"), onClick = { app.go(Route.Home(c.id, p.id)) }, gap = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(p.name, Modifier.weight(1f), style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (p.counters.pendingReview > 0) CountBadge(p.counters.pendingReview, color = connColor(c.color))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Fact(Lucide.Clock, p.counters.pendingReview, tr("ждут"), Tone.Warn, Modifier.weight(1f))
                            Fact(Lucide.ClipboardCheck, p.counters.tasksOpen, tr("задания"), Tone.Brand, Modifier.weight(1f))
                            Fact(Lucide.TriangleAlert, p.counters.needsHelp, tr("помощь"), Tone.Danger, Modifier.weight(1f))
                            Fact(Lucide.ChartNoAxesColumn, p.counters.publishedLast7d, tr("за 7 дней"), Tone.Success, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Fact(icon: ImageVector, value: Int, label: String, tone: Tone, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, size = 13.dp, tint = if (value > 0) tone.color() else Kit.colors.mutedForeground)
            Text(value.toString(), style = Type.num.copy(fontWeight = FontWeight.SemiBold), color = if (value > 0) Kit.colors.foreground else Kit.colors.mutedForeground)
        }
        Text(label, style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * 35 — «Все аккаунты»: the sums over every connection, then what needs the person — one list out of all of
 * them, each row saying whose it is — then each connection with its projects.
 */
@Composable
fun SummaryScreen() {
    val app = LocalApp.current
    val store = LocalStore.current
    val connections by store.session.connections.collectAsState()
    val all = connections.flatMap { c -> store.projects[c.id].orEmpty().map { c to it } }
    val questions = store.questions
    Screen {
        // What waits in every project of every account, as stories, and the way into the feed of all of them.
        StoriesShelf(null, null)
        Top(tr("Общая сводка"), plural(connections.size, "подключение", "подключения", "подключений", "connection", "connections") + " · " + plural(all.size, "проект", "проекта", "проектов", "project", "projects"))
        AllTabs("summary")
        Grid(columns = byWindow(2, 4, 4), gap = byWindow(10.dp, 12.dp, 14.dp)) {
            @Composable
            fun tile(icon: ImageVector, tone: Tone, label: String, value: Int, to: Route) {
                Panel(Modifier.mark("sum:$label"), onClick = { app.go(to) }, gap = 0.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconTile(icon, tone, size = if (compact) 40.dp else 46.dp)
                        Column(Modifier.weight(1f)) {
                            Text(label, style = Type.caption.copy(fontWeight = FontWeight.Medium), color = Kit.colors.mutedForeground, maxLines = 2)
                            Text(value.toString(), style = Type.metric)
                        }
                    }
                }
            }
            tile(Lucide.Clock, Tone.Warn, tr("Ждут согласования"), all.sumOf { it.second.counters.pendingReview }, Route.Notifications(kind = "review"))
            tile(Lucide.TriangleAlert, Tone.Danger, tr("Нужна помощь"), all.sumOf { it.second.counters.needsHelp }, Route.Projects())
            tile(Lucide.MessageCircle, Tone.Brand, tr("Вопросы агентов"), questions, Route.Notifications(kind = "question"))
            tile(Lucide.ChartNoAxesColumn, Tone.Success, tr("Опубликовано за неделю"), all.sumOf { it.second.counters.publishedLast7d }, Route.Projects())
        }

        // One list out of every connection: the most there is to decide comes first.
        class Need(val p: Project, val c: OpConnection, val icon: ImageVector, val tone: Tone, val text: String, val to: Route)
        val needs = all.flatMap { (c, p) ->
            listOfNotNull(
                p.counters.needsHelp.takeIf { it > 0 }?.let { Need(p, c, Lucide.TriangleAlert, Tone.Danger, plural(it, "публикация требует помощи", "публикации требуют помощи", "публикаций требуют помощи", "publication needs help", "publications need help"), Route.Tasks(c.id, p.id, pf = "help")) },
                p.counters.pendingReview.takeIf { it > 0 }?.let { Need(p, c, Lucide.Clock, Tone.Warn, plural(it, "вариант ждёт согласования", "варианта ждут согласования", "вариантов ждут согласования", "variant awaits review", "variants await review"), Route.Review(c.id, p.id)) },
            )
        }.sortedBy { it.tone != Tone.Danger }
        Panel(title = tr("Требует внимания"), flush = true) {
            if (needs.isEmpty()) Text(tr("Сейчас ничего не ждёт вашего решения"), Modifier.padding(16.dp), style = Type.caption, color = Kit.colors.mutedForeground)
            needs.forEachIndexed { i, n ->
                if (i > 0) RowLine(inset = 62.dp)
                Row(Modifier.fillMaxWidth().mark("need:${n.c.id}:${n.p.id}:$i").tap { app.go(n.to) }.padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(n.icon, n.tone, 34.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(n.text, style = Type.bodyMedium.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ConnDot(connColor(n.c.color), 8.dp)
                            Text(n.c.title + " · " + n.p.name, style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        Grid(columns = byWindow(1, 2, 2)) {
            connections.forEach { c ->
                Panel(flush = true, gap = 0.dp) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ConnHead(c)
                        ConnTrouble(c)
                    }
                    store.projects[c.id].orEmpty().forEach { p ->
                        RowLine(inset = 16.dp)
                        Line(p.name, Modifier.mark("sum-project:${c.id}:${p.id}"), sub = tr("задания: {0} · за 7 дней: {1}", p.counters.tasksOpen, p.counters.publishedLast7d), chevron = true, onClick = { app.go(Route.Home(c.id, p.id)) }) {
                            if (p.counters.pendingReview > 0) CountBadge(p.counters.pendingReview, color = connColor(c.color))
                        }
                    }
                }
            }
        }
    }
}
