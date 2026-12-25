package op.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Layers
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Share2
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import op.LocalApp
import op.LocalStore
import op.Route
import op.i18n.tr
import op.mark
import op.media.rememberLinkSharer
import op.rememberLoad
import op.theme.Type
import op.ui.kit.Chip
import op.ui.kit.EmptyState
import op.ui.kit.Nets
import op.ui.kit.Panel
import op.ui.kit.RowLine
import op.ui.kit.Tone
import op.ui.kit.VariantStatus
import op.ui.kit.ago
import op.ui.kit.color
import op.ui.parts.ChipRow
import op.ui.parts.ColorPill
import op.ui.parts.Label
import op.ui.parts.NetBadge
import op.ui.parts.RoundKey
import op.ui.parts.Screen
import op.ui.parts.Top
import openpost.data.Audience
import openpost.data.Publication
import openpost.data.Task
import openpost.data.Variant
import openpost.data.audiences
import openpost.data.publications
import openpost.data.tasks

private val OUT = setOf("published", "manual_published")

private fun rollupLabel(s: String): String = when (s) {
    "draft" -> tr("Черновик")
    "in_progress" -> tr("В работе")
    "approved" -> tr("Утверждено")
    "partially_published" -> tr("Частично вышло")
    "published" -> tr("Вышло")
    "needs_help" -> tr("Нужна помощь")
    "rejected" -> tr("Отклонено")
    else -> s
}

private fun rollupTone(s: String): Tone = when (s) {
    "published" -> Tone.Success
    "partially_published", "in_progress", "approved" -> Tone.Running
    "needs_help" -> Tone.Danger
    "rejected" -> Tone.Muted
    else -> Tone.Neutral
}

/** Variants that stay in the publication: a taken-off platform is not part of its reach. */
private fun live(p: Publication): List<Variant> = p.variants.filter { it.status != "cancelled" && it.status != "rejected" }

private fun isOut(v: Variant) = v.status in OUT

/** The audience of every account, by the account's id: the person thinks in audiences, the server keeps them on accounts. */
private fun audienceByAccount(list: List<Audience>): Map<String, Audience> =
    list.flatMap { a -> a.accounts.map { it.id to a } }.toMap()

private fun audienceTitle(a: Audience?): String = a?.let { listOfNotNull(it.name, it.language?.takeIf { l -> l.isNotBlank() }).joinToString(" · ") } ?: tr("Без аудитории")

/** A platform's mark with the colour of where its post stands: out, waiting, in work, broken. */
@Composable
private fun NetDot(v: Variant) {
    Box(Modifier.size(28.dp)) {
        NetBadge(v.network.ifBlank { "other" }, 26.dp)
        Box(
            Modifier.align(Alignment.BottomEnd).offset(x = 2.dp, y = 2.dp).size(11.dp).clip(CircleShape)
                .background(VariantStatus.tone(v.status).color()).border(2.dp, Kit.colors.card, CircleShape),
        )
    }
}

private fun taskLine(tasks: List<Task>, hidden: Set<String>): String? {
    val running = tasks.count { it.status == "claimed" }
    val queued = tasks.count { it.status == "pending" }
    val errors = tasks.count { it.status == "failed" && it.id !in hidden }
    return listOfNotNull(
        running.takeIf { it > 0 }?.let { tr("в работе: {0}", it) },
        queued.takeIf { it > 0 }?.let { tr("в очереди: {0}", it) },
        errors.takeIf { it > 0 }?.let { tr("ошибок: {0}", it) },
    ).joinToString(" · ").ifEmpty { null }
}

/** The publications of the channel, one card each: its platforms with their state, the audiences, what is out. */
@Composable
fun PublicationsList(r: Route.Tasks) {
    val app = LocalApp.current
    val store = LocalStore.current
    val pubs = rememberLoad(r.conn, r.project) { store.client.publications(r.conn, r.project, limit = 100) }
    val auds = rememberLoad(r.conn, r.project) { store.client.audiences(r.conn, r.project) }
    val tasks = rememberLoad(r.conn, r.project) { store.client.tasks(r.conn, r.project, limit = 200) }
    val f = r.pf
    Loads(pubs) { page ->
        val byAccount = audienceByAccount(auds.value.orEmpty())
        val allTasks = tasks.value?.items.orEmpty()
        val hidden = hiddenFailures(allTasks)
        val items = page.items.sortedByDescending { it.scheduledAt ?: it.variants.maxOfOrNull { v -> v.publishedAt ?: v.scheduledAt ?: "" } ?: "" }
        fun keep(p: Publication, key: String?) = when (key) {
            "going" -> p.rollup in setOf("in_progress", "approved", "partially_published", "draft")
            "out" -> p.rollup == "published"
            "help" -> p.rollup == "needs_help"
            // A declined publication will not go out: it has its own chip and is not among the rest.
            "rejected" -> p.rollup == "rejected"
            else -> p.rollup != "rejected"
        }
        ChipRow {
            listOf(null to tr("Все"), "going" to tr("Идут"), "out" to tr("Вышли"), "help" to tr("Нужна помощь"), "rejected" to tr("Отклонённые")).forEach { (key, label) ->
                Chip(label, f == key, { app.go(r.copy(pf = key)) }, Modifier.mark("pf:${key ?: "all"}"), count = items.count { keep(it, key) })
            }
        }
        val list = items.filter { keep(it, f) }
        if (list.isEmpty()) EmptyState(Lucide.Layers, tr("Публикаций нет"), tr("Здесь появятся публикации: сразу со всеми площадками и аудиториями"))
        else {
            val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
            list.forEach { p ->
                val vs = live(p)
                val audiences = vs.mapNotNull { v -> v.accountId?.let { byAccount[it] } }.distinctBy { it.id }
                val out = vs.count(::isOut)
                val last = vs.mapNotNull { it.publishedAt }.maxOrNull()
                val mine = allTasks.filter { it.publicationId == p.id }
                Panel(Modifier.mark("pub-card:${p.id}"), onClick = { app.go(Route.Pub(r.conn, r.project, p.id, view = "overview")) }, gap = 10.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(p.name, Modifier.weight(1f), style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        ColorPill(rollupLabel(p.rollup), rollupTone(p.rollup).color())
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { vs.forEach { NetDot(it) } }
                    Text(
                        listOfNotNull(tr("Вышло {0} из {1}", out, vs.size), tr("аудиторий: {0}", audiences.size).takeIf { audiences.isNotEmpty() }).joinToString(" · "),
                        style = Type.caption, color = Kit.colors.mutedForeground,
                    )
                    if (audiences.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        audiences.forEach { ColorPill(audienceTitle(it), Kit.colors.mutedForeground, dot = false) }
                    }
                    val line = listOfNotNull(last?.let { tr("вышло {0} назад", ago(it, now)) } ?: p.scheduledAt?.let { tr("запланировано") }, taskLine(mine, hidden)).joinToString(" · ")
                    if (line.isNotEmpty()) Text(line, style = Type.caption, color = Kit.colors.mutedForeground)
                }
            }
        }
    }
}

/** One publication whole: what it reaches, grouped by audience, with its platforms and its tasks. */
@Composable
internal fun PubOverview(r: Route.Pub, p: Publication) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    val auds = rememberLoad(r.conn, r.project) { store.client.audiences(r.conn, r.project) }
    val tasks = rememberLoad(r.conn, r.project) { store.client.tasks(r.conn, r.project, limit = 200) }
    val byAccount = audienceByAccount(auds.value.orEmpty())
    val all = tasks.value?.items.orEmpty()
    val hidden = hiddenFailures(all)
    val vs = live(p)
    val groups = vs.groupBy { v -> v.accountId?.let { byAccount[it] } }
    val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
    Screen {
        Top(p.name, rollupLabel(p.rollup)) {
            RoundKey(Lucide.Share2, tr("Поделиться"), "link") { share(shareLink(store, r.copy(view = null)), p.name) }
        }
        Panel(gap = 6.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { vs.forEach { NetDot(it) } }
            Text(
                listOfNotNull(tr("Площадок: {0}", vs.size), tr("вышло: {0}", vs.count(::isOut)), tr("аудиторий: {0}", groups.keys.count { it != null }).takeIf { groups.keys.any { it != null } }).joinToString(" · "),
                Modifier.mark("overview-summary"), style = Type.bodyMedium,
            )
        }
        groups.entries.sortedBy { audienceTitle(it.key) }.forEach { (a, list) ->
            Label(audienceTitle(a) + " · " + tr("площадок: {0}", list.size))
            Panel(flush = true, gap = 0.dp) {
                list.forEachIndexed { i, v ->
                    if (i > 0) RowLine(inset = 16.dp)
                    Row(
                        Modifier.fillMaxWidth().mark("overview-variant:${v.id}").opTap { app.go(Route.Pub(r.conn, r.project, p.id, v.id)) }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        NetDot(v)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(v.account?.name?.takeIf { it.isNotBlank() } ?: Nets.of(v.network).title, style = Type.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(Nets.of(v.network).title, v.publishedAt?.let { tr("вышло {0} назад", ago(it, now)) } ?: v.effectiveScheduledAt?.let { tr("запланировано") }).joinToString(" · "),
                                style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        ColorPill(VariantStatus.label(v.status), VariantStatus.tone(v.status).color())
                    }
                }
            }
        }
        val mine = all.filter { it.publicationId == p.id }.sortedByDescending { it.createdAt }
        if (mine.isNotEmpty()) {
            Label(tr("Задания") + " · " + mine.size)
            Panel(flush = true, gap = 0.dp) {
                mine.forEachIndexed { i, t ->
                    if (i > 0) RowLine(inset = 16.dp)
                    Row(
                        Modifier.fillMaxWidth().mark("overview-task:${t.id}").opTap { app.go(Route.Task(r.conn, r.project, t.id)) }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(taskTypeTitle(t.type), style = Type.bodyMedium, maxLines = 1)
                            Text(
                                listOfNotNull(t.variantId?.let { id -> p.variants.firstOrNull { it.id == id }?.let { Nets.of(it.network).title } }, ago(t.finishedAt ?: t.createdAt, now).takeIf { it.isNotBlank() }?.let { tr("{0} назад", it) }).joinToString(" · "),
                                style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1,
                            )
                        }
                        TaskStateBadge(t, t.id in hidden)
                    }
                }
            }
        }
    }
}
