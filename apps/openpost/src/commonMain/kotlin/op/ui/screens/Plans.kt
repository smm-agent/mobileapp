package op.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.CalendarClock
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Share2
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonSize
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Input
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Switch
import cx.m42.superizer.kit.Text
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
import op.theme.Type
import op.ui.kit.Chip
import op.ui.kit.EmptyState
import op.ui.kit.Panel
import op.ui.kit.RowLine
import op.ui.kit.whenText
import op.ui.parts.ChipRow
import op.ui.parts.Label
import op.ui.parts.RoundKey
import op.ui.parts.Screen
import op.ui.parts.Top
import openpost.data.ContentPlan
import openpost.data.PlanSchedule
import openpost.data.accounts
import openpost.data.contentPlans
import openpost.data.postTypes
import openpost.data.run
import openpost.data.topics
import openpost.data.vars

private val weekdayNames: List<String> get() = listOf(tr("пн"), tr("вт"), tr("ср"), tr("чт"), tr("пт"), tr("сб"), tr("вс"))

/** The server counts weekdays as cron does: 0 and 7 are Sunday, 1 is Monday. */
private fun scheduleText(s: PlanSchedule?, cron: String): String = when (s?.frequency) {
    "daily" -> tr("каждый день в {0}", s.time)
    "weekly" -> tr("каждую неделю: {0} в {1}", s.weekdays.orEmpty().joinToString(", ") { weekdayNames[(it + 6) % 7] }, s.time)
    "monthly" -> tr("каждый месяц {0}-го в {1}", s.monthDay ?: 1, s.time)
    else -> cron
}

/** 19 — plans on a schedule: what comes out when, on and off; a plan opens in its editor by its own link. */
@Composable
fun PlansScreen(r: Route.Plans) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    val l = rememberLoad(r.conn, r.project) { store.client.contentPlans(r.conn, r.project) }
    if (r.plan != null) {
        val plan = l.value?.firstOrNull { it.id == r.plan }
        if (r.plan == "new") PlanEditor(r, null)
        else if (plan != null) PlanEditor(r, plan)
        else Screen { Top(tr("План")); Loads(l) { Text(tr("План не найден")) } }
        if (r.run && plan != null) RunPlanDialog(r, plan)
        return
    }
    Screen {
        Top(tr("Контент-планы"), back = true) {
            RoundKey(Lucide.Share2, tr("Поделиться"), "link") { share(shareLink(store, r), tr("Контент-планы")) }
            Button(tr("Новый"), onClick = { app.go(r.copy(plan = "new")) }, size = ButtonSize.Sm, leadingIcon = Lucide.Plus, modifier = Modifier.mark("new-plan"))
        }
        Loads(l) { plans ->
            if (plans.isEmpty()) EmptyState(Lucide.CalendarClock, tr("Планов нет"), tr("План сам ставит агентам задания по расписанию"))
            plans.forEach { p ->
                Panel(Modifier.mark("plan:${p.id}"), onClick = { app.go(r.copy(plan = p.id)) }, gap = 8.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(p.name, Modifier.weight(1f), style = Type.bodyMedium)
                        Switch(p.isActive, { on ->
                            store.scope.launch {
                                store.client.run(r.conn, "mutation(\$id: ID!, \$i: ContentPlanInput!) { updateContentPlan(id: \$id, input: \$i) { id } }", vars("id" to p.id, "i" to vars("isActive" to on)))
                                    .onSuccess { store.changed(); app.toast(if (on) tr("План включён") else tr("План выключен")) }
                                    .onFailure { app.toasts.error(it) }
                            }
                        }, Modifier.mark("plan-on:${p.id}"), contentDescription = tr("Включён"))
                    }
                    Text(scheduleText(p.schedule, p.cron), style = Type.caption, color = Kit.colors.mutedForeground)
                    if (p.ideasMode) Text(tr("идей: {0} → постов: {1}", p.ideas, p.picks), style = Type.caption, color = Kit.colors.mutedForeground)
                    Text(if (p.isActive) tr("Следующий запуск: {0}", whenText(p.nextRunAt)) else tr("Выключен"), style = Type.caption, color = Kit.colors.mutedForeground)
                }
            }
        }
    }
}

@Composable
private fun PlanEditor(r: Route.Plans, plan: ContentPlan?) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    val types = rememberLoad(r.conn, r.project, "types") { store.client.postTypes(r.conn, r.project) }
    val topics = rememberLoad(r.conn, r.project, "topics") { store.client.topics(r.conn, r.project) }
    var name by remember(plan?.id) { mutableStateOf(plan?.name ?: "") }
    var brief by remember(plan?.id) { mutableStateOf(plan?.brief ?: "") }
    var frequency by remember(plan?.id) { mutableStateOf(plan?.schedule?.frequency ?: "weekly") }
    var days by remember(plan?.id) { mutableStateOf(plan?.schedule?.weekdays?.toSet() ?: setOf(1, 4)) }
    var time by remember(plan?.id) { mutableStateOf(plan?.schedule?.time ?: "10:00") }
    var type by remember(plan?.id) { mutableStateOf(plan?.postTypeId) }
    var topic by remember(plan?.id) { mutableStateOf(plan?.topicId) }
    var busy by remember { mutableStateOf(false) }
    val accounts = rememberLoad(r.conn, r.project, "accounts") { store.client.accounts(r.conn, r.project) }
    val chosenType = types.value?.firstOrNull { it.id == type }
    val telegram = accounts.value.orEmpty().any { it.isActive && it.socialNetwork == "telegram" && (chosenType == null || it.id in chosenType.accountIds) }
    // null = not touched: a new plan offers ideas as soon as its post type has Telegram to write for.
    var ideasOn by remember(plan?.id) { mutableStateOf(plan?.ideasMode) }
    val offers = ideasOn ?: (chosenType != null && telegram)
    val numbers = remember(plan?.id) {
        if (plan?.ideasMode == true) IdeaNumbers(plan.ideas, plan.picks, plan.askIdeas) else IdeaNumbers(DEFAULT_IDEAS, DEFAULT_PICKS, plan?.askIdeas ?: true)
    }
    Screen {
        Top(plan?.name ?: tr("Новый план"), plan?.let { tr("Следующий запуск: {0}", whenText(it.nextRunAt)) }, back = true) {
            if (plan != null) RoundKey(Lucide.Share2, tr("Поделиться"), "link") { share(shareLink(store, r.copy(plan = plan.id)), plan.name) }
        }
        Panel(gap = 10.dp) {
            Label(tr("Название"))
            Input(name, { name = it }, Modifier.fillMaxWidth().mark("plan-name"))
            Label(tr("Что готовить"))
            Input(brief, { brief = it }, Modifier.fillMaxWidth().mark("plan-brief"), singleLine = false, minLines = 3)
        }
        Panel(title = tr("Расписание"), gap = 10.dp) {
            ChipRow { listOf("daily" to tr("Каждый день"), "weekly" to tr("По дням недели"), "monthly" to tr("Раз в месяц")).forEach { (k, label) -> Chip(label, frequency == k, { frequency = k }, Modifier.mark("freq:$k")) } }
            if (frequency == "weekly") ChipRow {
                (1..7).forEach { d -> val key = d % 7; Chip(weekdayNames[d - 1], key in days, { days = if (key in days) days - key else days + key }, Modifier.mark("weekday:$key")) }
            }
            Label(tr("Время, ЧЧ:ММ"))
            Input(time, { time = it }, Modifier.fillMaxWidth().mark("plan-time"))
            plan?.nextRuns?.take(3)?.forEach { Text(whenText(it), style = Type.caption, color = Kit.colors.mutedForeground) }
        }
        Panel(title = tr("Тип поста и тема"), gap = 10.dp) {
            ChipRow { types.value.orEmpty().forEach { t -> Chip(t.name, type == t.id, { type = t.id }, Modifier.mark("type:${t.id}")) } }
            ChipRow {
                Chip(tr("Без темы"), topic == null, { topic = null })
                topics.value.orEmpty().forEach { t -> Chip(t.name, topic == t.id, { topic = t.id }, Modifier.mark("topic:${t.id}")) }
            }
        }
        Panel(title = tr("Идеи и выбор"), gap = 10.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Сначала предлагать идеи"), Modifier.weight(1f), style = Type.bodyMedium)
                Switch(offers, { ideasOn = it }, Modifier.mark("plan-ideas-on"), contentDescription = tr("Сначала предлагать идеи"))
            }
            Text(tr("Агент придумает несколько тем и спросит, какие взять. Тексты напишет для Telegram, другие площадки — после одобрения."), style = Type.caption, color = Kit.colors.mutedForeground)
            if (offers) {
                IdeaNumberFields(numbers)
                if (chosenType != null && accounts.value != null && !telegram) Text(tr("Для этого режима в типе поста нужна площадка Telegram"), style = Type.caption, color = Kit.colors.destructive)
            }
        }
        val valid = name.isNotBlank() && brief.isNotBlank() && Regex("([01]\\d|2[0-3]):[0-5]\\d").matches(time) && type != null && (frequency != "weekly" || days.isNotEmpty()) && (!offers || numbers.error == null)
        Button(tr("Сохранить"), modifier = Modifier.fillMaxWidth().mark("plan-save"), enabled = valid && !busy, loading = busy, onClick = {
            busy = true
            val schedule = vars(
                *listOfNotNull(
                    "frequency" to frequency, "time" to time,
                    days.takeIf { frequency == "weekly" }?.let { "weekdays" to JsonArray(it.sorted().map { d -> JsonPrimitive(d) }) },
                    if (frequency == "monthly") "monthDay" to (plan?.schedule?.monthDay ?: 1) else null,
                ).toTypedArray(),
            )
            val input = vars(
                "name" to name.trim(), "brief" to brief.trim(), "schedule" to schedule, "postTypeId" to type, "topicId" to topic,
                "ideas" to if (offers) numbers.ideas else 1, "picks" to if (offers) numbers.picks else 1, "askIdeas" to numbers.ask,
            )
            store.scope.launch {
                val result = if (plan == null) store.client.run(r.conn, "mutation(\$p: ID!, \$i: ContentPlanInput!) { createContentPlan(projectId: \$p, input: \$i) { id } }", vars("p" to r.project, "i" to input))
                else store.client.run(r.conn, "mutation(\$id: ID!, \$i: ContentPlanInput!) { updateContentPlan(id: \$id, input: \$i) { id } }", vars("id" to plan.id, "i" to input))
                result.onSuccess { store.changed(); app.go(r.copy(plan = null)); app.toast(tr("План сохранён")) }.onFailure { app.toasts.error(it) }
                busy = false
            }
        })
        if (plan != null) Button(tr("Сгенерировать сейчас"), variant = ButtonVariant.Outline, modifier = Modifier.fillMaxWidth().mark("plan-run"), onClick = { app.go(r.copy(run = true)) })
    }
}
