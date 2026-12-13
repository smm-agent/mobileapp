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
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plus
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
import op.ui.kit.formatLabel
import op.ui.kit.tap
import op.ui.parts.ChipRow
import op.ui.parts.Label
import op.ui.parts.NetBadge
import openpost.data.Account
import openpost.data.Publication
import openpost.data.Revision
import openpost.data.Variant
import openpost.data.accounts
import openpost.data.addVariant
import openpost.data.requestChanges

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

/**
 * The task for the agent when a platform is added with a change of language, of frame or with the person's
 * note: the same words as the site's «Добавить площадку». Null when nothing is to be changed — a plain copy.
 */
internal fun adaptTask(sourceName: String, language: String?, frame: String, note: String): String? {
    if (language == null && frame.isEmpty() && note.isBlank()) return null
    return buildList {
        add("Основа — вариант «$sourceName», его текст и медиа скопированы сюда.")
        if (language != null) add(
            "Адаптируй под аудиторию площадки, язык: ${languageName(language)} ($language). Адаптировать нужно всё: заголовок, текст, хэштеги, " +
                "а в видео и на картинках — речь (переозвучить), субтитры и надписи. Ничего на исходном языке остаться не должно. Это адаптация, а не дословный перевод.",
        )
        if (frame.isNotEmpty()) add(
            "Переделай видео и картинки в кадр $frame. Перекомпонуй кадр, субтитры и надписи под новые пропорции: не растягивай, не обрезай важное и не добавляй чёрные поля.",
        )
        if (language != null || frame.isNotEmpty()) add("Замени медиа на переделанные.")
        add("Если что-то сделать не получается, спроси, а не отправляй как есть.")
        if (note.isNotBlank()) add("\n\nПожелания человека (учесть обязательно):\n${note.trim()}")
    }.joinToString(" ")
}

/** The accounts of the project that have no variant in the publication yet. */
internal fun freeAccounts(all: List<Account>, p: Publication): List<Account> {
    val used = p.variants.mapNotNull { it.accountId }.toSet()
    return all.filter { it.id !in used }
}

/** The format a new platform starts with: the open one's when the platform has it, else the platform's first. */
internal fun startFormat(account: Account?, openFormat: String): String {
    val formats = account?.formats.orEmpty().ifEmpty { listOf("post") }
    return openFormat.takeIf { it in formats } ?: formats.first()
}

private val APPROVED = setOf("approved", "scheduled", "published")

/**
 * The variant a new platform is made from: the closest one that was already approved — same language and the same
 * format first (a reformat of a signed-off version carries its edits and chunks, a bare draft does not). Nothing
 * approved → the open variant.
 */
internal fun pickSource(variants: List<Variant>, open: Variant, language: String?, format: String): Variant {
    fun score(c: Variant): Int =
        (if (c.status in APPROVED) 4 else 0) +
            (if (language != null && c.account?.language == language) 2 else 0) +
            (if (c.format == format) 1 else 0)
    val all = (variants + open).distinctBy { it.id }
    val best = all.maxWithOrNull(compareBy<Variant>({ score(it) }, { if (it.id == open.id) 1 else 0 })) ?: open
    return if (best.status in APPROVED || best.id == open.id) best else open
}

/** The version of a variant that was signed off (else its current one): text, title, media. */
internal fun versionOf(v: Variant): Revision? =
    v.revisions.firstOrNull { it.id == v.approvedRevisionId }
        ?: v.revisions.firstOrNull { it.id == v.currentRevisionId }
        ?: v.revisions.maxByOrNull { it.number }

/**
 * «+ Площадка»: another platform for the publication — a new variant that is approved on its own. It can start as
 * a copy of the open one, be sent for review at once, and be given to the agent to translate, to remake into
 * another frame, or to follow the person's note. A view of the publication's route, so it has its own link.
 */
@Composable
fun AddPlatformDialog(r: Route.Pub, p: Publication, open: Variant, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val store = LocalStore.current
    val l = rememberLoad(r.conn, p.projectId) { store.client.accounts(r.conn, p.projectId) }
    val free = l.value?.let { freeAccounts(it, p) }.orEmpty()
    var chosen by remember { mutableStateOf<String?>(null) }
    val account = free.firstOrNull { it.id == chosen } ?: free.firstOrNull()
    val formats = account?.formats.orEmpty().ifEmpty { listOf("post") }
    var pickedFormat by remember(account?.id) { mutableStateOf<String?>(null) }
    val format = pickedFormat?.takeIf { it in formats } ?: startFormat(account, open.format)
    val language = account?.language?.takeIf { it.isNotBlank() }
    // The base is the closest approved variant (language, format), not just the open one.
    val v = pickSource(p.variants, open, language, format)
    var copy by remember { mutableStateOf(true) }
    var submit by remember { mutableStateOf(false) }
    // On by default when the platform speaks another language than the open one.
    var adapt by remember(account?.id) { mutableStateOf(language != null && language != v.account?.language) }
    var frame by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    // What the new variant starts from: the base variant's signed-off version.
    val rev = versionOf(v)
    val text = rev?.content ?: v.content
    val title = rev?.title?.takeIf { it.isNotBlank() }
    val mediaIds = rev?.mediaIds ?: v.mediaIds
    val hasMedia = mediaIds.isNotEmpty()
    val sourceName = Nets.of(v.network).title
    val task = adaptTask(sourceName, if (adapt) language else null, if (hasMedia) frame else "", note)
    val needs = FORMAT_ASPECT[format]

    Dialog(
        onDismiss, tr("Добавить площадку"), tr("Новый вариант публикации для другой площадки. Его согласуют отдельно."), icon = Lucide.Plus,
        footer = {
            DialogActions(tr("Добавить"), enabled = account != null && !busy, loading = busy, onCancel = onDismiss, onConfirm = {
                val a = account ?: return@DialogActions
                busy = true
                val copied = copy || task != null
                store.scope.launch {
                    store.client.addVariant(r.conn, p.id, a.id, if (copied) text else "", if (copied) title else null, if (copied) mediaIds else emptyList(), submit || task != null, format).onSuccess { added ->
                        // The variant exists from here on: a failed task must not keep the dialog open for a retry.
                        if (task != null) store.client.requestChanges(r.conn, added.id, task).onFailure {
                            app.toasts.error(it)
                        }
                        store.changed()
                        app.go(r.copy(net = added.id, view = null))
                        app.toast(tr("Площадка добавлена"), if (task != null) tr("Агент получил задание и вернёт вариант на согласование") else null)
                    }.onFailure { app.toasts.error(it); busy = false }
                }
            })
        },
    ) {
        Loads(l) {
            if (free.isEmpty()) {
                Text(tr("Все площадки проекта уже есть в публикации."), style = Type.caption, color = Kit.colors.mutedForeground)
                return@Loads
            }
            Label(tr("Площадка"))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                free.forEach { a ->
                    val on = a.id == account?.id
                    val shape = RoundedCornerShape(12.dp)
                    Row(
                        Modifier.fillMaxWidth().mark("add-net:${a.id}").clip(shape)
                            .border(if (on) 2.dp else 1.dp, if (on) Op.colors.brand else Kit.colors.border, shape)
                            .background(if (on) Op.colors.brandSoft else Kit.colors.card)
                            .tap { chosen = a.id }.padding(horizontal = 10.dp, vertical = 8.dp),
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
                    }
                }
            }
            if (formats.size > 1) {
                Label(tr("Формат"))
                ChipRow { formats.forEach { f -> Chip(formatLabel(f), f == format, { pickedFormat = f }, Modifier.mark("add-format:$f")) } }
            }
            Label(tr("Как начать"))
            // A column, not a scrolling row: «Адаптировать» is on by default and must not hide off the edge.
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.Start) {
                Chip(tr("Скопировать текст и медиа"), copy || task != null, { copy = !copy }, Modifier.mark("add-copy"))
                Chip(tr("Сразу на согласование"), submit || task != null, { submit = !submit }, Modifier.mark("add-submit"))
                if (language != null) Chip(tr("Адаптировать на язык: {0}", tr(languageName(language))), adapt, { adapt = !adapt }, Modifier.mark("add-adapt"))
            }
            Text(
                tr("Основа: вариант «{0}»{1}.", sourceName, if (v.status in APPROVED) tr(", утверждённая версия") else ""),
                style = Type.caption, color = Kit.colors.mutedForeground, modifier = Modifier.mark("add-source"),
            )
            if (language == null) Text(tr("У площадки не указан язык — задайте его на странице «Площадки»."), style = Type.caption, color = Kit.colors.mutedForeground)
            if (hasMedia) {
                Label(tr("Переделать кадр"))
                ChipRow {
                    Chip(tr("Как есть"), frame.isEmpty(), { frame = "" }, Modifier.mark("add-frame:none"))
                    REFRAMES.forEach { (ratio, _) -> Chip(ratio, frame == ratio, { frame = ratio }, Modifier.mark("add-frame:$ratio")) }
                }
                if (needs != null) Text(tr("Для формата «{0}» нужен кадр {1}.", formatLabel(format), needs), style = Type.caption, color = Kit.colors.mutedForeground)
                if (frame.isNotEmpty() && needs != null && frame != needs) Text(
                    tr("Кадр {0} не подходит формату «{1}»: выберите {2}.", frame, formatLabel(format), needs), style = Type.caption, color = Kit.colors.destructive,
                )
            }
            Label(tr("Комментарий агенту (необязательно)"))
            Input(note, { note = it }, Modifier.fillMaxWidth().mark("add-note"), placeholder = tr("Например: используй региональные нюансы"), singleLine = false, minLines = 2)
            if (task != null) Text(tr("Агент получит задание и вернёт вариант на согласование."), style = Type.caption, color = Kit.colors.mutedForeground)
        }
    }
}
