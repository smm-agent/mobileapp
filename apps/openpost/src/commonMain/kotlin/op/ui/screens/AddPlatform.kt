package op.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plus
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Input
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import kotlinx.coroutines.launch
import op.LocalApp
import op.LocalStore
import op.Route
import op.i18n.tr
import op.mark
import op.rememberLoad
import op.theme.Op
import op.theme.Type
import op.ui.kit.Chip
import op.ui.kit.Dialog
import op.ui.kit.DialogActions
import op.ui.kit.Nets
import op.ui.kit.Tone
import op.ui.kit.formatLabel
import op.ui.kit.tap
import op.ui.parts.ChipRow
import op.ui.parts.Label
import op.ui.parts.NetBadge
import openpost.data.Account
import openpost.data.AdaptItem
import openpost.data.AdaptPlan
import openpost.data.Publication
import openpost.data.Variant
import openpost.data.accounts
import openpost.data.adaptPlan
import openpost.data.adaptVariant
import openpost.data.addVariant
import openpost.data.cancelVariant

/** Frames the agent can remake the copied pictures and video into: ratio → name (for the task text, in Russian). */
private val REFRAMES = listOf("9:16" to "Вертикальный 9:16", "16:9" to "Горизонтальный 16:9", "1:1" to "Квадрат 1:1", "4:5" to "Вертикальный 4:5")

/** The one frame a format needs, when it needs a specific one (a post and a story take several). */
private val FORMAT_ASPECT = mapOf("short" to "9:16", "video" to "16:9", "video_note" to "1:1")

private val LANGUAGES = mapOf(
    "ru" to "Русский", "en" to "Английский", "es" to "Испанский", "pt" to "Португальский", "de" to "Немецкий", "fr" to "Французский",
    "it" to "Итальянский", "tr" to "Турецкий", "uk" to "Украинский", "kk" to "Казахский", "vi" to "Вьетнамский", "id" to "Индонезийский",
)

/** The Russian name of a language code; an unknown code stays as it is. */
internal fun languageName(code: String): String = LANGUAGES[code] ?: code

private fun frameName(ratio: String): String = REFRAMES.firstOrNull { it.first == ratio }?.second ?: ratio

/** The accounts of the project that have no variant in the publication yet. */
internal fun freeAccounts(all: List<Account>, p: Publication): List<Account> {
    val used = p.variants.mapNotNull { it.accountId }.toSet()
    return all.filter { it.id !in used }
}

/** The accounts picked in the list: the ids tapped on, or the first free one until the person taps. */
internal fun pickedAccounts(free: List<Account>, chosen: Set<String>?): List<Account> =
    chosen?.let { s -> free.filter { it.id in s } } ?: listOfNotNull(free.firstOrNull())

/** The format each picked platform gets when several are added: the one the person tapped, else [startFormat]. */
internal fun pickedFormat(account: Account, tapped: Map<String, String>, openFormat: String): String =
    tapped[account.id]?.takeIf { it in account.formats.orEmpty().ifEmpty { listOf("post") } } ?: startFormat(account, openFormat)

/** The format a new platform starts with: the open one's when the platform has it, else the platform's first. */
internal fun startFormat(account: Account?, openFormat: String): String {
    val formats = account?.formats.orEmpty().ifEmpty { listOf("post") }
    return openFormat.takeIf { it in formats } ?: formats.first()
}

/**
 * «+ Площадка»: another platform for the publication — a new variant that is approved on its own. It can start as
 * a copy of the open one, be sent for review at once, and be given to the agent to translate, to remake into
 * another frame, or to follow the person's note. A view of the publication's route, so it has its own link.
 * Several platforms can be picked at once: each gets its own variant, in the format asked under its card and in
 * its own language, with the edits and chunks the server offers by default (the per-item list is for one platform).
 */
@Composable
fun AddPlatformDialog(r: Route.Pub, p: Publication, open: Variant, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val store = LocalStore.current
    val l = rememberLoad(r.conn, p.projectId) { store.client.accounts(r.conn, p.projectId) }
    val free = l.value?.let { freeAccounts(it, p) }.orEmpty()
    var chosen by remember { mutableStateOf<Set<String>?>(null) }
    val picked = pickedAccounts(free, chosen)
    val many = picked.size > 1
    val account = picked.firstOrNull()
    val formats = account?.formats.orEmpty().ifEmpty { listOf("post") }
    var pickedFormat by remember(account?.id) { mutableStateOf<String?>(null) }
    // Several platforms: the format tapped under each card, by account id.
    var formatsTapped by remember { mutableStateOf(emptyMap<String, String>()) }
    val format = pickedFormat?.takeIf { it in formats } ?: startFormat(account, open.format)
    val language = account?.language?.takeIf { it.isNotBlank() }
    // The server looks through every platform of the publication: the closest approved variant is the base, and the
    // edits and chunks agreed there are listed with what goes in and what does not.
    val planLoad = rememberLoad(r.conn, p.id, account?.id, format) {
        account?.let { store.client.adaptPlan(r.conn, p.id, it.id, format) } ?: Result.success(AdaptPlan())
    }
    val plan = planLoad.value
    val source = plan?.source
    var copy by remember { mutableStateOf(true) }
    var submit by remember { mutableStateOf(false) }
    // On by default when the platform speaks another language than the base.
    // Several platforms: on, each one is adapted only when its language differs from its base.
    var adapt by remember(account?.id, source?.variantId, many) { mutableStateOf(many || (language != null && language != source?.language)) }
    var frame by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    // The person's switches over the defaults of the plan, by item key.
    var flips by remember(account?.id, format) { mutableStateOf(emptyMap<String, Boolean>()) }
    val items = plan?.items.orEmpty()
    fun on(i: AdaptItem) = flips[i.key] ?: i.include

    // The plain copy starts from the open variant's current version.
    val rev = open.revisions.firstOrNull { it.id == open.currentRevisionId } ?: open.revisions.maxByOrNull { it.number }
    val text = rev?.content ?: open.content
    val title = rev?.title?.takeIf { it.isNotBlank() }
    val mediaIds = rev?.mediaIds ?: open.mediaIds
    val baseMedia = p.variants.firstOrNull { it.id == source?.variantId }?.let { b -> b.revisions.firstOrNull { it.id == b.approvedRevisionId }?.mediaIds ?: b.mediaIds } ?: mediaIds
    val hasMedia = baseMedia.isNotEmpty()
    val carried = items.count(::on)
    val task = if (many) (adapt && picked.any { !it.language.isNullOrBlank() }) || (hasMedia && frame.isNotEmpty()) || note.isNotBlank()
    else adapt || (hasMedia && frame.isNotEmpty()) || note.isNotBlank() || carried > 0
    val needs = FORMAT_ASPECT[format]

    Dialog(
        onDismiss, tr("Добавить площадку"), tr("Новый вариант публикации для другой площадки. Его согласуют отдельно."), icon = Lucide.Plus,
        footer = {
            DialogActions(tr("Добавить"), enabled = account != null && !busy, loading = busy, onCancel = onDismiss, onConfirm = {
                val a = account ?: return@DialogActions
                busy = true
                store.scope.launch {
                    if (many) {
                        // One by one: a platform that fails is reported, the others are still added.
                        var first: String? = null
                        var added = 0
                        var tasks = 0
                        for (b in picked) {
                            val f = pickedFormat(b, formatsTapped, open.format)
                            val lang = b.language?.takeIf { it.isNotBlank() }
                            val pl = store.client.adaptPlan(r.conn, p.id, b.id, f).getOrNull()
                            val translate = adapt && lang != null && lang != pl?.source?.language
                            val withTask = translate || (hasMedia && frame.isNotEmpty()) || note.isNotBlank() || pl?.items.orEmpty().any { it.include }
                            val made = if (withTask && pl?.source != null) {
                                store.client.adaptVariant(r.conn, p.id, b.id, f, translate, frame.takeIf { hasMedia && it.isNotEmpty() }, note.trim().ifEmpty { null }, emptyList(), emptyList())
                                    .map { tasks++; it.variant.id }
                            } else {
                                store.client.addVariant(r.conn, p.id, b.id, if (copy) text else "", if (copy) title else null, if (copy) mediaIds else emptyList(), submit, f).map { it.id }
                            }
                            made.onSuccess { first = first ?: it; added++ }.onFailure { app.toasts.error(it) }
                        }
                        if (first != null) {
                            store.changed()
                            app.go(r.copy(net = first, view = null))
                            app.toast(tr("Добавлено площадок: {0}", added), if (tasks > 0) tr("Агент получил задание и вернёт вариант на согласование") else null)
                        } else busy = false
                    } else if (task && source != null) {
                        store.client.adaptVariant(
                            r.conn, p.id, a.id, format, adapt, frame.takeIf { hasMedia && it.isNotEmpty() }, note.trim().ifEmpty { null },
                            items.filter { !it.include && on(it) }.map { it.key }, items.filter { it.include && !on(it) }.map { it.key },
                        ).onSuccess { done ->
                            store.changed()
                            app.go(r.copy(net = done.variant.id, view = null))
                            app.toast(tr("Площадка добавлена"), tr("Агент получил задание и вернёт вариант на согласование"))
                        }.onFailure { app.toasts.error(it); busy = false }
                    } else {
                        store.client.addVariant(r.conn, p.id, a.id, if (copy) text else "", if (copy) title else null, if (copy) mediaIds else emptyList(), submit, format).onSuccess { added ->
                            store.changed()
                            app.go(r.copy(net = added.id, view = null))
                            app.toast(tr("Площадка добавлена"), null)
                        }.onFailure { app.toasts.error(it); busy = false }
                    }
                }
            })
        },
    ) {
        Loads(l) {
            if (free.isEmpty()) {
                Text(tr("Все площадки проекта уже есть в публикации."), style = Type.caption, color = Kit.colors.mutedForeground)
                return@Loads
            }
            Label(tr("Площадки"))
            if (free.size > 1) Text(tr("Можно выбрать несколько."), style = Type.caption, color = Kit.colors.mutedForeground)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                free.forEach { a ->
                    val on = picked.any { it.id == a.id }
                    val shape = RoundedCornerShape(12.dp)
                    Row(
                        Modifier.fillMaxWidth().mark("add-net:${a.id}").clip(shape)
                            .border(if (on) 2.dp else 1.dp, if (on) Op.colors.brand else Kit.colors.border, shape)
                            .background(if (on) Op.colors.brandSoft else Kit.colors.card)
                            .tap { val ids = picked.map { it.id }.toSet(); chosen = if (on) ids - a.id else ids + a.id }.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        NetBadge(Nets.of(a.socialNetwork), 28.dp)
                        Column(Modifier.weight(1f)) {
                            Text(a.name.ifBlank { Nets.of(a.socialNetwork).title }, style = Type.bodyMedium.copy(fontWeight = FontWeight.Medium))
                            Text(
                                listOfNotNull(Nets.of(a.socialNetwork).title, a.language?.takeIf { it.isNotBlank() }?.let { tr(languageName(it)) }, if (!a.isActive) tr("неактивна") else null).joinToString(" · "),
                                style = Type.caption, color = Kit.colors.mutedForeground,
                            )
                        }
                        if (on) Icon(Lucide.Check, null, size = 18.dp, tint = Op.colors.brand)
                    }
                    // Several picked: the format is asked under each card, as it is for one platform.
                    if (on && many) {
                        val f = pickedFormat(a, formatsTapped, open.format)
                        ChipRow(Modifier.mark("add-formats:${a.id}")) {
                            a.formats.orEmpty().ifEmpty { listOf("post") }.forEach { x ->
                                Chip(formatLabel(x), x == f, { formatsTapped = formatsTapped + (a.id to x) }, Modifier.mark("add-format:${a.id}:$x"))
                            }
                        }
                    }
                }
            }
            if (picked.isEmpty()) return@Loads
            if (many) {
                Label(tr("Как начать"))
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.Start) {
                    Chip(tr("Скопировать текст и медиа"), copy || task, { copy = !copy }, Modifier.mark("add-copy"))
                    Chip(tr("Сразу на согласование"), submit || task, { submit = !submit }, Modifier.mark("add-submit"))
                    Chip(tr("Адаптировать на язык каждой площадки"), adapt, { adapt = !adapt }, Modifier.mark("add-adapt"))
                }
                Text(tr("Формат — под каждой площадкой. Правки и чанки других площадок попадут в задание, как предложит сервер."), style = Type.caption, color = Kit.colors.mutedForeground)
                if (picked.any { it.language.isNullOrBlank() }) Text(tr("У некоторых площадок не указан язык — задайте его на странице «Площадки»."), style = Type.caption, color = Kit.colors.mutedForeground)
            } else {
                if (formats.isNotEmpty()) {
                    Label(tr("Формат"))
                    ChipRow { formats.forEach { f -> Chip(formatLabel(f), f == format, { pickedFormat = f }, Modifier.mark("add-format:$f")) } }
                }
                Label(tr("Как начать"))
                // A column, not a scrolling row: «Адаптировать» is on by default and must not hide off the edge.
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.Start) {
                    Chip(tr("Скопировать текст и медиа"), copy || task, { copy = !copy }, Modifier.mark("add-copy"))
                    Chip(tr("Сразу на согласование"), submit || task, { submit = !submit }, Modifier.mark("add-submit"))
                    if (language != null) Chip(tr("Адаптировать на язык: {0}", tr(languageName(language))), adapt, { adapt = !adapt }, Modifier.mark("add-adapt"))
                }
                Label(tr("Что попадёт в задание агенту"))
                if (planLoad.loading && plan == null) Text(tr("Смотрю остальные площадки публикации…"), style = Type.caption, color = Kit.colors.mutedForeground)
                if (source != null) Text(
                    tr("Основа: вариант «{0}»{1}.", source.name, if (source.approved) tr(", утверждённая версия") else tr(" (утверждённых вариантов нет)")),
                    style = Type.caption, color = Kit.colors.mutedForeground, modifier = Modifier.mark("add-source"),
                )
                if (plan != null && items.isEmpty()) Text(tr("Правок и чанков на других площадках нет."), style = Type.caption, color = Kit.colors.mutedForeground)
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items.forEach { i ->
                        val checked = on(i)
                        val dim = !i.include && !checked
                        Column(Modifier.fillMaxWidth().mark("add-item:${i.key}")) {
                            Chip(
                                (if (i.kind == "chunk") tr("Чанк") else tr("Правка")) + " «${i.title}»" + if (i.translate && checked) " · " + tr("перевести") else "",
                                checked, { flips = flips + (i.key to !checked) }, Modifier.mark("add-item-toggle:${i.key}"),
                            )
                            val sub = listOfNotNull(
                                i.detail.takeIf { it.isNotBlank() },
                                i.from.takeIf { it.isNotEmpty() }?.let { tr("Для: {0}", it.joinToString(", ")) },
                                i.reason?.let { if (i.include) it else tr("не включено: {0}", it) },
                            ).joinToString(" · ")
                            Text(sub, style = Type.caption, color = if (dim) Kit.colors.mutedForeground.copy(alpha = 0.7f) else Kit.colors.mutedForeground)
                        }
                    }
                }
                if (language == null) Text(tr("У площадки не указан язык — задайте его на странице «Площадки»."), style = Type.caption, color = Kit.colors.mutedForeground)
            }
            if (hasMedia) {
                Label(tr("Переделать кадр"))
                ChipRow {
                    Chip(tr("Как есть"), frame.isEmpty(), { frame = "" }, Modifier.mark("add-frame:none"))
                    REFRAMES.forEach { (ratio, _) -> Chip(ratio, frame == ratio, { frame = ratio }, Modifier.mark("add-frame:$ratio")) }
                }
                if (needs != null && !many) Text(tr("Для формата «{0}» нужен кадр {1}.", formatLabel(format), needs), style = Type.caption, color = Kit.colors.mutedForeground)
                if (frame.isNotEmpty() && needs != null && frame != needs && !many) Text(
                    tr("Кадр {0} не подходит формату «{1}»: выберите {2}.", frame, formatLabel(format), needs), style = Type.caption, color = Kit.colors.destructive,
                )
            }
            Label(tr("Комментарий агенту (необязательно)"))
            Input(note, { note = it }, Modifier.fillMaxWidth().mark("add-note"), placeholder = tr("Например: используй региональные нюансы"), singleLine = false, minLines = 2)
            if (task) Text(tr("Агент получит задание и вернёт вариант на согласование."), style = Type.caption, color = Kit.colors.mutedForeground)
        }
    }
}

/** Variants that cannot be taken off any more: already out, or going out right now. */
internal val NOT_CANCELLABLE = setOf("published", "publishing", "cancelled")

/**
 * «Отменить площадку»: the variant is taken off the publication — its tasks stop and a scheduled post is
 * unscheduled — but the history stays and the platform can be added again with «+ Площадка».
 */
@Composable
fun CancelPlatformDialog(r: Route.Pub, p: Publication, v: Variant, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val store = LocalStore.current
    var busy by remember { mutableStateOf(false) }
    Dialog(
        onDismiss, tr("Отменить площадку?"), "${Nets.of(v.network).title} · ${p.name}", icon = Lucide.Plus, tone = Tone.Danger,
        footer = {
            DialogActions(tr("Отменить площадку"), destructive = true, enabled = !busy, loading = busy, onCancel = onDismiss, onConfirm = {
                busy = true
                store.scope.launch {
                    store.client.cancelVariant(r.conn, v.id).onSuccess {
                        store.changed()
                        val next = p.variants.firstOrNull { it.id != v.id }
                        app.go(r.copy(net = next?.id, view = null))
                        app.toast(tr("Площадка отменена"), tr("Её можно добавить заново: «+ Площадка»"))
                    }.onFailure { app.toasts.error(it); busy = false }
                }
            })
        },
    ) {
        Text(tr("Вариант не выйдет, задания агента по нему остановятся, а если он стоял в расписании, его снимут. История версий останется."), style = Type.caption, color = Kit.colors.mutedForeground)
    }
}
