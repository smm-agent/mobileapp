package op.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ClipboardCheck
import com.composables.icons.lucide.Lucide
import op.LocalApp
import op.LocalStore
import op.Route
import op.i18n.tr
import op.mark
import op.rememberLoad
import op.theme.Type
import op.ui.kit.EmptyState
import op.ui.kit.Panel
import op.ui.kit.RowLine
import op.ui.kit.Tone
import op.ui.kit.ago
import op.ui.kit.color
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import op.ui.parts.ColorPill
import op.ui.parts.Screen
import op.ui.parts.TaskPill
import op.ui.parts.Top
import openpost.data.Publication
import openpost.data.Task
import openpost.data.Variant
import openpost.data.tasks
import op.ui.kit.Nets

/** Errors the person swept away by hand. Kept while the app runs; whatever is solved on its own never gets here. */
object DismissedTasks {
    private val ids = mutableStateMapOf<String, Boolean>()
    fun has(id: String): Boolean = ids[id] == true
    fun add(all: Collection<String>) = all.forEach { ids[it] = true }
}

/** The variant ended up somewhere that is not an error: out, queued on the platform, or taken off on purpose. */
private val SETTLED = setOf("published", "scheduled", "cancelled", "rejected")

/**
 * A failed task whose trouble is over: its variant has since been published, scheduled or cancelled, or the same
 * variant got a later task that did not fail (a retry, a new attempt, one that was cancelled). It is history now,
 * not an error to act on.
 */
fun resolvedFailure(t: Task, all: List<Task>): Boolean {
    if (t.status != "failed") return false
    if (t.variant?.status in SETTLED) return true
    val v = t.variantId ?: return false
    return all.any { u -> u.id != t.id && u.variantId == v && u.createdAt > t.createdAt && u.status != "failed" }
}

/** Failed tasks that must not show as errors: solved on their own or swept away. */
fun hiddenFailures(all: List<Task>): Set<String> =
    all.filter { it.status == "failed" && (DismissedTasks.has(it.id) || resolvedFailure(it, all)) }.map { it.id }.toSet()

internal fun taskTypeTitle(t: String): String = when (t) {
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

/** The status of a task as the list shows it: an error that is over says «Решено», not a red «Ошибка». */
@Composable
fun TaskStateBadge(t: Task, hidden: Boolean, modifier: Modifier = Modifier) {
    if (t.status == "failed" && hidden) ColorPill(tr("Решено"), Tone.Muted.color(), modifier)
    else TaskPill(t.status, modifier, asking = t.openQuestionCount > 0)
}

/** All the tasks of one platform's variant, newest first: pick the one to open. Opened from «Задания» on the publication. */
@Composable
internal fun VariantTasksView(r: Route.Pub, p: Publication, v: Variant) {
    val app = LocalApp.current
    val store = LocalStore.current
    val l = rememberLoad(r.conn, r.project) { store.client.tasks(r.conn, r.project, limit = 200) }
    Screen {
        Top(tr("Задания"), "${p.name} · ${Nets.of(v.network).title}")
        Loads(l) { page ->
            val all = page.items
            val hidden = hiddenFailures(all)
            val mine = all.filter { it.variantId == v.id }.sortedByDescending { it.createdAt }
            if (mine.isEmpty()) EmptyState(Lucide.ClipboardCheck, tr("Заданий нет"), tr("По этому варианту агент ещё ничего не делал"))
            else {
                val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
                Panel(flush = true, gap = 0.dp) {
                    mine.forEachIndexed { i, t ->
                        if (i > 0) RowLine(inset = 16.dp)
                        Column(
                            Modifier.fillMaxWidth().mark("variant-task:${t.id}").opTap { app.go(Route.Task(r.conn, r.project, t.id)) }.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(taskTypeTitle(t.type), Modifier.weight(1f), style = Type.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                TaskStateBadge(t, t.id in hidden)
                            }
                            val when_ = when (t.status) {
                                "done", "failed", "cancelled" -> (t.finishedAt ?: t.createdAt).let { tr("завершено {0} назад", ago(it, now)) }
                                else -> tr("создано {0} назад", ago(t.createdAt, now))
                            }
                            Text(listOfNotNull(when_, t.attempt.takeIf { it > 1 }?.let { tr("попытка {0}", it) }, t.workerName).joinToString(" · "), style = Type.caption, color = Kit.colors.mutedForeground)
                            t.lastError?.takeIf { t.status == "failed" && t.id !in hidden && it.isNotBlank() }?.let {
                                Text(it, style = Type.caption, color = Kit.colors.destructive, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}
