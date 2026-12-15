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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.CalendarClock
import com.composables.icons.lucide.CalendarDays
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Lucide
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import op.LocalApp
import op.LocalStore
import op.Route
import op.i18n.I18n
import op.i18n.tr
import op.mark
import op.rememberLoad
import op.theme.Op
import op.theme.Type
import op.ui.kit.Dates
import op.ui.kit.Nets
import op.ui.kit.Panel
import op.ui.kit.RowLine
import op.ui.kit.compact
import op.ui.kit.formatLabel
import op.ui.parts.Line
import op.ui.parts.NetBadge
import op.ui.parts.RoundKey
import op.ui.parts.StatusPill
import openpost.data.ContentPlan
import openpost.data.Variant
import openpost.data.calendar
import openpost.data.contentPlans

private fun LocalDate.days(n: Int): LocalDate = LocalDate.fromEpochDays(toEpochDays() + n)

private fun variantDate(v: Variant): LocalDate? = Dates.local(v.publishedAt ?: v.platformScheduledAt ?: v.effectiveScheduledAt)?.date

/** How many months [d] is after [from] (negative — before). */
internal fun monthsBetween(from: LocalDate, d: LocalDate): Int = (d.year - from.year) * 12 + (d.month.ordinal - from.month.ordinal)

/**
 * The days in [from] … [until] (exclusive) on which an active plan will set its agents a task: computed from the plan's
 * schedule (daily, weekly by ISO weekdays 1–7, monthly by the day of the month), never before [start] — the plan's next
 * run or today, the past is what went out. A schedule the app does not understand (a custom cron) shows the server's
 * next runs only.
 */
internal fun planDays(p: ContentPlan, from: LocalDate, until: LocalDate, start: LocalDate): List<LocalDate> {
    if (!p.isActive) return emptyList()
    val s = p.schedule
    val lo = maxOf(from, start)
    if (s == null || s.frequency !in setOf("daily", "weekly", "monthly")) {
        return p.nextRuns.mapNotNull { Dates.local(it)?.date }.filter { it >= lo && it < until }.distinct()
    }
    val out = mutableListOf<LocalDate>()
    var d = lo
    while (d < until) {
        val on = when (s.frequency) {
            "daily" -> true
            "weekly" -> (d.dayOfWeek.ordinal + 1) in (s.weekdays?.takeIf { it.isNotEmpty() } ?: listOf(1))
            else -> d.day == (s.monthDay ?: 1)
        }
        if (on) out += d
        d = d.days(1)
    }
    return out
}

private val monthsRu = listOf("Январь", "Февраль", "Март", "Апрель", "Май", "Июнь", "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь")
private val monthsEn = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

private fun monthTitle(d: LocalDate): String = (if (I18n.en) monthsEn else monthsRu)[d.month.ordinal] + " " + d.year

/** A plan's run to come: a dashed ring, unlike a publication's solid dot. */
@Composable
private fun PlanDot(color: Color, size: androidx.compose.ui.unit.Dp = 8.dp) {
    Box(
        Modifier.size(size).drawBehind {
            val w = 1.3.dp.toPx()
            drawCircle(color, radius = this.size.minDimension / 2 - w / 2, style = Stroke(width = w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 1.5.dp.toPx()))))
        },
    )
}

@Composable
private fun PubDot(color: Color, size: androidx.compose.ui.unit.Dp = 7.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

/**
 * «Публикации → Календарь»: the month with its publications (solid dots, by platform) and the runs of the content plans
 * to come (dashed rings). A tap on a day lists that day under the month, on the same screen.
 */
@Composable
internal fun PublicationsCalendar(r: Route.Tasks) {
    val app = LocalApp.current
    val store = LocalStore.current
    val today = Dates.today()
    val chosen = r.day?.let { today.days(it) }
    val offset = r.month ?: chosen?.let { monthsBetween(today, it) } ?: 0
    val first = LocalDate(today.year, today.month, 1).plus(offset, DateTimeUnit.MONTH)
    val gridStart = first.days(-first.dayOfWeek.ordinal)
    val gridEnd = gridStart.days(42)
    // Nothing chosen: today, when the month on screen holds it.
    val day = chosen ?: today.takeIf { monthsBetween(today, first) == 0 }
    val from = gridStart.atStartOfDayIn(Dates.zone).toString()
    val to = gridEnd.atStartOfDayIn(Dates.zone).toString()
    val l = rememberLoad(r.conn, r.project, from, to) { store.client.calendar(r.conn, r.project, from, to) }
    val plans = rememberLoad(r.conn, r.project, "plans") { store.client.contentPlans(r.conn, r.project) }
    val planStart = { p: ContentPlan -> maxOf(today, Dates.local(p.nextRunAt)?.date ?: today) }
    val runs: Map<LocalDate, List<ContentPlan>> = plans.value.orEmpty()
        .flatMap { p -> planDays(p, gridStart, gridEnd, planStart(p)).map { it to p } }
        .groupBy({ it.first }, { it.second })
    fun go(month: Int?, d: LocalDate?) = app.go(r.copy(month = month, day = d?.let { (it.toEpochDays() - today.toEpochDays()).toInt() }))

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        RoundKey(Lucide.ChevronLeft, tr("Назад"), "prev") { go(offset - 1, null) }
        Text(monthTitle(first), Modifier.weight(1f).mark("range"), style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
        RoundKey(Lucide.CalendarDays, tr("Сегодня"), "today") { go(null, null) }
        RoundKey(Lucide.ChevronRight, tr("Вперёд"), "next") { go(offset + 1, null) }
    }
    Loads(l) { list ->
        val byDay = list.groupBy { variantDate(it) }
        Panel(gap = 4.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0 until 7).forEach { wd ->
                    Text(Dates.weekdayShort(gridStart.days(wd)), Modifier.weight(1f), style = Type.caption, color = Kit.colors.mutedForeground, textAlign = TextAlign.Center)
                }
            }
            (0 until 6).forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (0 until 7).forEach { wd ->
                        val d = gridStart.days(week * 7 + wd)
                        val items = byDay[d].orEmpty()
                        val planned = runs[d].orEmpty()
                        val shape = RoundedCornerShape(8.dp)
                        Column(
                            Modifier.weight(1f).height(if (compact) 50.dp else 76.dp).clip(shape)
                                .background(if (d == today) Op.colors.brandSoft else Kit.colors.muted)
                                .then(if (d == day) Modifier.border(1.5.dp, Op.colors.brand, shape) else Modifier)
                                .mark("day:$d").opTap { go(offset, d) }.padding(4.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(d.day.toString(), style = Type.caption, color = if (d.month == first.month) Kit.colors.foreground else Kit.colors.mutedForeground)
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                items.take(if (planned.isEmpty()) 4 else 3).forEach { PubDot(Nets.of(it.network).color) }
                                if (planned.isNotEmpty()) PlanDot(Op.colors.brandText)
                            }
                        }
                    }
                }
            }
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PubDot(Kit.colors.mutedForeground)
                Text(tr("публикация"), style = Type.caption, color = Kit.colors.mutedForeground)
                Box(Modifier.size(8.dp))
                PlanDot(Op.colors.brandText)
                Text(tr("контент-план"), style = Type.caption, color = Kit.colors.mutedForeground)
            }
        }
        if (day == null) Text(tr("Нажмите на день, чтобы увидеть его публикации"), style = Type.caption, color = Kit.colors.mutedForeground)
        else {
            val items = byDay[day].orEmpty().sortedBy { it.publishedAt ?: it.platformScheduledAt ?: it.effectiveScheduledAt }
            val planned = runs[day].orEmpty()
            val named = Dates.dayName(day)
            Panel(Modifier.mark("day-list"), title = if (Dates.short(day) in named) named else named + " · " + Dates.short(day), flush = true) {
                if (items.isEmpty() && planned.isEmpty()) Text(tr("Пусто"), Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = Type.caption, color = Kit.colors.mutedForeground)
                items.forEachIndexed { i, v ->
                    if (i > 0) RowLine(inset = 16.dp)
                    VariantLine(r.conn, r.project, v, Dates.local(v.publishedAt ?: v.platformScheduledAt ?: v.effectiveScheduledAt)?.let { Dates.clock(it) })
                }
                planned.forEachIndexed { i, p ->
                    if (i > 0 || items.isNotEmpty()) RowLine(inset = 16.dp)
                    Line(
                        listOfNotNull(p.schedule?.time, p.name.ifBlank { tr("Контент-план") }).joinToString(" · "),
                        Modifier.mark("plan-run:${p.id}"),
                        sub = tr("Контент-план: агент получит задание"),
                        leading = { Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { Icon(Lucide.CalendarClock, null, size = 20.dp, tint = Op.colors.brandText) } },
                        chevron = true,
                        onClick = { app.go(Route.Plans(r.conn, r.project, p.id)) },
                    )
                }
            }
        }
    }
}

/** A variant on a day: the time and the publication, the platform and the format, its status. */
@Composable
internal fun VariantLine(conn: String, project: String, v: Variant, time: String?) {
    val app = LocalApp.current
    Line(
        listOfNotNull(time, v.publication?.name).joinToString(" · "),
        Modifier.mark("item:${v.id}"),
        sub = Nets.of(v.network).title + " · " + formatLabel(v.format),
        leading = { NetBadge(v.network) },
        onClick = { app.go(Route.Pub(conn, project, v.publicationId, v.id)) },
    ) { StatusPill(v.status) }
}
