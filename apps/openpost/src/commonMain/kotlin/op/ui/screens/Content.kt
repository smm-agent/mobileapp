package op.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.CalendarDays
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.Lucide
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atStartOfDayIn
import op.LocalApp
import op.LocalStore
import op.Route
import op.i18n.tr
import op.mark
import op.rememberLoad
import op.theme.Op
import op.theme.Type
import op.ui.kit.Chip
import op.ui.kit.Dates
import op.ui.kit.EmptyState
import op.ui.kit.Nets
import op.ui.kit.Panel
import op.ui.kit.RowLine
import op.ui.kit.VariantStatus
import op.ui.kit.compact
import op.ui.kit.formatLabel
import op.ui.kit.whenText
import op.ui.parts.ChipRow
import op.ui.parts.Line
import op.ui.parts.NetBadge
import op.ui.parts.RoundKey
import op.ui.parts.Screen
import op.ui.parts.Seg
import op.ui.parts.StatusPill
import op.ui.parts.Top
import op.ui.parts.plainText
import op.ui.parts.statusColor
import openpost.data.Variant
import openpost.data.calendar
import openpost.data.publications
import openpost.data.variants

private val boardColumns = listOf("draft", "pending_review", "changes_requested", "approved", "scheduled", "published", "failed")

private fun LocalDate.plus(days: Int): LocalDate = LocalDate.fromEpochDays(toEpochDays() + days)

private fun variantDate(v: Variant): LocalDate? = Dates.local(v.publishedAt ?: v.platformScheduledAt ?: v.effectiveScheduledAt)?.date

/** 15–17 — the content of a project: the calendar (day, week, month), the board by status, what was published. */
@Composable
fun ContentScreen(r: Route.Content) {
    val app = LocalApp.current
    val view = r.view ?: "week"
    Screen {
        Top(tr("Контент"), back = false) {
            op.ui.parts.RoundKey(com.composables.icons.lucide.Lucide.CalendarDays, tr("Сегодня"), "today") { app.go(r.copy(day = null)) }
        }
        ChipRow {
            listOf("day" to tr("День"), "week" to tr("Неделя"), "month" to tr("Месяц"), "board" to tr("Доска"), "published" to tr("Опубликованное")).forEach { (key, label) ->
                Chip(label, view == key, { app.go(r.copy(view = key, f = null)) }, Modifier.mark("view:$key"))
            }
        }
        when (view) {
            "board" -> Board(r)
            "published" -> Published(r)
            else -> Calendar(r, view)
        }
    }
}

@Composable
private fun Calendar(r: Route.Content, view: String) {
    val app = LocalApp.current
    val store = LocalStore.current
    val offset = r.day ?: 0
    val today = Dates.today()
    val anchor = today.plus(offset)
    val (first, count, step) = when (view) {
        "day" -> Triple(anchor, 1, 1)
        "month" -> Triple(LocalDate(anchor.year, anchor.month, 1).let { it.plus(-it.dayOfWeek.ordinal) }, 42, 30)
        else -> Triple(anchor.plus(-anchor.dayOfWeek.ordinal), 7, 7)
    }
    val from = first.atStartOfDayIn(Dates.zone).toString()
    val to = first.plus(count).atStartOfDayIn(Dates.zone).toString()
    val l = rememberLoad(r.conn, r.project, from, to) { store.client.calendar(r.conn, r.project, from, to) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        RoundKey(Lucide.ChevronLeft, tr("Назад"), "prev") { app.go(r.copy(day = offset - step)) }
        Text(if (view == "day") Dates.dayName(anchor) + " · " + Dates.short(anchor) else Dates.short(first) + " — " + Dates.short(first.plus(count - 1)), Modifier.weight(1f).mark("range"), style = Type.bodyMedium)
        RoundKey(Lucide.ChevronRight, tr("Вперёд"), "next") { app.go(r.copy(day = offset + step)) }
    }
    Loads(l) { list ->
        val byDay = list.groupBy { variantDate(it) }
        if (view == "month") {
            Panel(gap = 4.dp) {
                (0 until 6).forEach { week ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (0 until 7).forEach { wd ->
                            val d = first.plus(week * 7 + wd)
                            val items = byDay[d].orEmpty()
                            Column(
                                Modifier.weight(1f).height(if (compact) 48.dp else 76.dp).clip(RoundedCornerShape(8.dp)).background(if (d == today) Op.colors.brandSoft else Kit.colors.muted)
                                    .opTap { app.go(r.copy(view = "day", day = (d.toEpochDays() - today.toEpochDays()).toInt())) }.padding(4.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(d.day.toString(), style = Type.caption, color = if (d.month == anchor.month) Kit.colors.foreground else Kit.colors.mutedForeground)
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    items.take(4).forEach { Box(Modifier.size(7.dp).clip(CircleShape).background(Nets.of(it.network).color)) }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            (0 until count).map { first.plus(it) }.forEach { d ->
                val items = byDay[d].orEmpty().sortedBy { it.effectiveScheduledAt ?: it.publishedAt }
                val named = Dates.dayName(d)
                Panel(title = if (Dates.short(d) in named) named else named + " · " + Dates.short(d), flush = true) {
                    if (items.isEmpty()) Text(tr("Пусто"), Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = Type.caption, color = Kit.colors.mutedForeground)
                    items.forEachIndexed { i, v ->
                        if (i > 0) RowLine(inset = 16.dp)
                        VariantLine(r.conn, r.project, v, Dates.local(v.publishedAt ?: v.platformScheduledAt ?: v.effectiveScheduledAt)?.let { Dates.clock(it) })
                    }
                }
            }
        }
    }
}

@Composable
private fun VariantLine(conn: String, project: String, v: Variant, time: String?) {
    val app = LocalApp.current
    Line(
        listOfNotNull(time, v.publication?.name).joinToString(" · "),
        Modifier.mark("item:${v.id}"),
        sub = Nets.of(v.network).title + " · " + formatLabel(v.format),
        leading = { NetBadge(v.network) },
        onClick = { app.go(Route.Pub(conn, project, v.publicationId, v.id)) },
    ) { StatusPill(v.status) }
}

/** 16 — columns by status; a phone shows one column at a time, chosen by the chips. */
@Composable
private fun Board(r: Route.Content) {
    val app = LocalApp.current
    val store = LocalStore.current
    val l = rememberLoad(r.conn, r.project, "board") { store.client.publications(r.conn, r.project) }
    Loads(l) { page ->
        val all = page.items.flatMap { p -> p.variants }
        val column: @Composable (String, Modifier) -> Unit = { status, modifier ->
            val items = all.filter { it.status == status }
            Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!compact) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor(status)))
                    Text(VariantStatus.label(status) + " · " + items.size, style = Type.bodyMedium)
                }
                if (items.isEmpty()) Text(tr("Пусто"), style = Type.caption, color = Kit.colors.mutedForeground)
                items.take(30).forEach { v ->
                    Panel(Modifier.mark("item:${v.id}"), onClick = { app.go(Route.Pub(r.conn, r.project, v.publicationId, v.id)) }, gap = 6.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NetBadge(v.network, 22.dp)
                            Text(v.publication?.name ?: "", Modifier.weight(1f), style = Type.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(plainText(v.content), style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        v.errorReason?.takeIf { status == "failed" }?.let { Text(it, style = Type.caption, color = Kit.colors.destructive, maxLines = 2) }
                    }
                }
            }
        }
        if (compact) {
            val chosen = r.f ?: "pending_review"
            ChipRow { boardColumns.forEach { s -> Chip(VariantStatus.label(s), chosen == s, { app.go(r.copy(f = s)) }, Modifier.mark("status:$s"), count = all.count { it.status == s }) } }
            column(chosen, Modifier.fillMaxWidth())
        } else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            boardColumns.forEach { column(it, Modifier.width(250.dp)) }
        }
    }
}

/** 17 — the register of what went out: the platform, the date, the link. */
@Composable
private fun Published(r: Route.Content) {
    val store = LocalStore.current
    val uri = LocalUriHandler.current
    val l = rememberLoad(r.conn, r.project, "published") { store.client.variants(r.conn, r.project, listOf("published")) }
    Loads(l) { page ->
        val list = page.items.sortedByDescending { it.publishedAt }
        if (list.isEmpty()) EmptyState(Lucide.CalendarDays, tr("Пока ничего не опубликовано"), tr("Опубликованные варианты появятся здесь"))
        else Panel(flush = true, gap = 0.dp) {
            list.forEachIndexed { i, v ->
                if (i > 0) RowLine(inset = 16.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { VariantLine(r.conn, r.project, v, whenText(v.publishedAt)) }
                    v.externalUrl?.let { url -> RoundKey(Lucide.ExternalLink, tr("Открыть на площадке"), "open:${v.id}", Modifier.padding(end = 10.dp)) { runCatching { uri.openUri(url) } } }
                }
            }
        }
    }
}
