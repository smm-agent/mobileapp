package op.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Input
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Switch
import cx.m42.superizer.kit.Text
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import op.LocalApp
import op.LocalStore
import op.Route
import op.i18n.tr
import op.mark
import op.rememberLoad
import op.theme.Type
import op.ui.kit.Chip
import op.ui.kit.Dialog
import op.ui.kit.DialogActions
import op.ui.parts.ChipRow
import op.ui.parts.Label
import openpost.data.ContentPlan
import openpost.data.ExecCatalog
import openpost.data.ExecProfile
import openpost.data.IdTitle
import openpost.data.OpError
import openpost.data.RunOptions
import openpost.data.runOptions
import openpost.data.runPlan
import openpost.data.vars

// Content plans that offer ideas first: how many to propose and to write, and «Сгенерировать сейчас».

internal const val MAX_IDEAS = 30
internal const val MAX_PICKS = 6

/** What the numbers start from when the mode is switched on. */
internal const val DEFAULT_IDEAS = 10
internal const val DEFAULT_PICKS = 3

/** The two numbers as typed, and whether the person is asked which ideas to take. */
@Stable
internal class IdeaNumbers(ideas: Int, picks: Int, ask: Boolean) {
    var ideasText by mutableStateOf(ideas.toString())
    var picksText by mutableStateOf(picks.toString())
    var ask by mutableStateOf(ask)

    val ideas: Int? get() = ideasText.toIntOrNull()
    val picks: Int? get() = picksText.toIntOrNull()

    /** What is wrong with the numbers, as the server would refuse them; null = fine. */
    val error: String?
        get() {
            val k = picks
            if (k == null || k !in 1..MAX_PICKS) return tr("Постов — от 1 до {0}", MAX_PICKS)
            val n = ideas
            return if (n == null || n !in k..MAX_IDEAS) tr("Идей — от {0} до {1}", k, MAX_IDEAS) else null
        }
}

@Composable
internal fun IdeaNumberFields(n: IdeaNumbers) {
    val number = KeyboardOptions(keyboardType = KeyboardType.Number)
    Label(tr("Сколько идей предложить"))
    Input(n.ideasText, { v -> n.ideasText = v.filter { it.isDigit() }.take(2) }, Modifier.fillMaxWidth().mark("ideas-count"), keyboardOptions = number)
    Label(tr("Сколько постов написать"))
    Input(n.picksText, { v -> n.picksText = v.filter { it.isDigit() }.take(1) }, Modifier.fillMaxWidth().mark("picks-count"), keyboardOptions = number)
    n.error?.let { Text(it, style = Type.caption, color = Kit.colors.destructive) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr("Спрашивать меня, какие идеи взять"), Modifier.weight(1f), style = Type.bodyMedium)
        Switch(n.ask, { n.ask = it }, Modifier.mark("ideas-ask"), contentDescription = tr("Спрашивать меня, какие идеи взять"))
    }
}

/** "" = not chosen: the plan's own choice, else the runner's. */
private data class ExecDraft(val harness: String = "", val model: String = "", val effort: String = "") {
    fun input(): JsonObject? =
        if (harness.isEmpty() && model.isEmpty() && effort.isEmpty()) null
        else vars("harness" to harness.ifEmpty { null }, "model" to model.ifEmpty { null }, "effort" to effort.ifEmpty { null })
}

@Composable
private fun ExecRow(label: String, mark: String, value: String, auto: String, options: List<IdTitle>, onChange: (String) -> Unit) {
    Label(label)
    ChipRow {
        Chip(auto, value.isEmpty(), { onChange("") }, Modifier.mark("$mark:auto"))
        options.forEach { o -> Chip(o.title.ifBlank { o.id }, value == o.id, { onChange(o.id) }, Modifier.mark("$mark:${o.id}")) }
    }
}

/** Program, model and effort of this one run — what the agents announced, else the server's catalogue. */
@Composable
private fun ExecChooser(value: ExecDraft, options: RunOptions?, project: String, planned: ExecProfile?, onChange: (ExecDraft) -> Unit) {
    val catalog = options?.execCatalog ?: ExecCatalog()
    val announced = options?.workers.orEmpty()
        .filter { it.status == "active" && it.scope != "consult" && (it.allowedProjectIds.isEmpty() || project in it.allowedProjectIds) }
        .flatMap { it.capabilities }
    val harnesses = if (announced.isEmpty()) catalog.harnesses.map { IdTitle(it.key, it.title) }
    else announced.distinctBy { it.harness }.map { IdTitle(it.harness, it.harnessTitle) }
    val harness = value.harness.ifEmpty { planned?.harness.orEmpty() }
    val known = catalog.harnesses.firstOrNull { it.key == harness }
    val ids = announced.filter { it.harness == harness }.flatMap { it.models }.distinct()
    val models = if (ids.isEmpty()) known?.models.orEmpty() else ids.map { id -> IdTitle(id, known?.models?.firstOrNull { it.id == id }?.title ?: id) }
    fun auto(fromPlan: String?) = fromPlan?.let { tr("План: {0}", it) } ?: tr("На усмотрение агента")

    ExecRow(tr("Программа"), "harness", value.harness, auto(planned?.harnessTitle ?: planned?.harness), harnesses) { onChange(value.copy(harness = it, model = "")) }
    if (harness.isNotEmpty()) {
        val fromPlan = if (value.harness.isEmpty() || value.harness == planned?.harness) planned?.modelTitle ?: planned?.model else null
        ExecRow(tr("Модель"), "model", value.model, auto(fromPlan), models) { onChange(value.copy(model = it)) }
    }
    ExecRow(tr("Усердие"), "effort", value.effort, auto(planned?.effortTitle ?: planned?.effort), catalog.efforts) { onChange(value.copy(effort = it)) }
}

/** An unscheduled run: the plan as saved, with this run's numbers, wish and model. Its link: plans/<id>?run=1. */
@Composable
internal fun RunPlanDialog(r: Route.Plans, plan: ContentPlan) {
    val app = LocalApp.current
    val store = LocalStore.current
    val options = rememberLoad(r.conn, "run-options") { store.client.runOptions(r.conn) }
    val numbers = remember(plan.id) { IdeaNumbers(plan.ideas, plan.picks, plan.askIdeas) }
    var note by remember(plan.id) { mutableStateOf("") }
    var exec by remember(plan.id) { mutableStateOf(ExecDraft()) }
    var busy by remember(plan.id) { mutableStateOf(false) }
    var openTask by remember(plan.id) { mutableStateOf<String?>(null) }
    val close = { app.go(r.copy(run = false)) }
    fun toTask(task: String) {
        close()
        app.go(Route.Task(r.conn, r.project, task))
    }
    fun start() {
        busy = true
        openTask = null
        val input = vars(
            *listOfNotNull(
                "ideas" to numbers.ideas, "picks" to numbers.picks, "askIdeas" to numbers.ask,
                note.trim().ifEmpty { null }?.let { "note" to it },
                exec.input()?.let { "exec" to it },
            ).toTypedArray(),
        )
        store.scope.launch {
            store.client.runPlan(r.conn, plan.id, input)
                .onSuccess { task -> store.changed(); app.toast(tr("Задание поставлено в очередь")); toTask(task) }
                .onFailure { e -> val open = (e as? OpError)?.taskId; if (open != null) openTask = open else app.toasts.error(e) }
            busy = false
        }
    }
    Dialog(close, tr("Сгенерировать сейчас"), tr("Внеплановый запуск «{0}». Расписание не меняется.", plan.name), footer = {
        DialogActions(tr("Запустить"), { start() }, close, enabled = numbers.error == null && !busy, loading = busy)
    }) {
        openTask?.let { task ->
            Text(tr("Прошлый запуск этого плана ещё не закончен. Дождитесь его, ответьте на вопрос агента или отмените задание."), Modifier.mark("run-open"), style = Type.bodyMedium, color = Kit.colors.destructive)
            Button(tr("Открыть задание"), variant = ButtonVariant.Outline, modifier = Modifier.fillMaxWidth().mark("run-open-task"), onClick = { toTask(task) })
        }
        IdeaNumberFields(numbers)
        Label(tr("Пожелание к этому запуску"))
        Input(note, { note = it }, Modifier.fillMaxWidth().mark("run-note"), placeholder = tr("Необязательно: «без праздников», «упор на доставку»"), singleLine = false, minLines = 2)
        ExecChooser(exec, options.value, r.project, plan.exec) { exec = it }
    }
}
