package op.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import kotlin.time.Duration.Companion.minutes
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import op.ui.parts.plainText
import op.ui.parts.richText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.CalendarClock
import com.composables.icons.lucide.Columns2
import com.composables.icons.lucide.Eye
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.History
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.X
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.MapPin
import com.composables.icons.lucide.MessageCircle
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Scissors
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.TriangleAlert
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonSize
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Input
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import op.LocalApp
import op.Route
import op.WebRoutes
import op.i18n.tr
import op.mark
import op.media.rememberLinkSharer
import op.path
import op.theme.Op
import op.theme.Type
import op.ui.kit.Chip
import op.ui.kit.Dialog
import op.ui.kit.DialogActions
import op.ui.kit.Panel
import op.ui.kit.RowLine
import op.ui.kit.Tone
import op.ui.kit.color
import op.ui.kit.compact
import op.ui.kit.tap
import op.ui.parts.Avatar
import op.ui.parts.Banner
import op.ui.parts.ChipRow
import op.ui.parts.Label
import op.ui.parts.Line
import op.ui.parts.NetBadge
import op.ui.parts.RoundKey
import op.ui.parts.Screen
import op.ui.parts.StatusPill
import op.ui.parts.Top
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.launch
import op.LocalStore
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import op.ui.kit.EmptyState
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.ClipboardCheck
import op.rememberLoad
import op.ui.kit.Dates
import op.ui.kit.Nets
import op.ui.kit.RemoteImage
import op.ui.kit.formatLabel
import op.ui.kit.whenText
import op.ui.parts.statusColor
import openpost.contract.OpLinks
import openpost.data.Publication
import openpost.data.videoNotes
import openpost.data.Media
import openpost.data.Revision
import openpost.data.Variant
import openpost.data.comment
import openpost.data.accounts
import openpost.data.publication
import openpost.data.retryPublish
import openpost.data.revokeApproval
import openpost.data.saveRevision
import openpost.data.setSchedule
import openpost.data.submit

private fun Variant.isVideo() = video != null || format == "short" || format == "video" || format == "video_note"
/** Вертикальный ролик на весь экран. Видео в «посте» Threads, Bluesky, Hacker News и dev.to — вложение ленты, а не ролик. */
internal fun Variant.tall() = format == "story" || format == "short" || format == "video" || format == "video_note" ||
    (video != null && format != "article" && network !in setOf("threads", "bluesky", "hackernews", "devto"))
private fun Variant.picture() = media.firstOrNull { it.isImage }

/**
 * Canonical HTTPS link for [r] on its connection's server (falls back to `openpost://` only if no server is known).
 * Pass [revId] when sharing a specific revision so the web URL carries `/revision/<uuid>`.
 */
fun shareLink(store: op.OpStore, r: Route, revId: String? = null, calendarDate: String? = null): String {
    val conn = when (r) {
        is Route.InProject -> r.conn
        is Route.Notifications -> r.f
        is Route.ServerSection -> r.conn
        else -> null
    }
    val server = conn?.let { store.connection(it)?.server }?.takeIf { it.isNotBlank() }
    if (server != null) return WebRoutes.url(server = server, route = r, revId = revId, calendarDate = calendarDate)
    return OpLinks.open(r.path())
}

/**
 * 07 — a publication: its variants by platform, each shown the way the platform shows it, with its text, its
 * time and the decision at the bottom. 08 (every platform side by side) and 09 (versions) are views of it.
 */
@Composable
fun PubScreen(r: Route.Pub) {
    val store = LocalStore.current
    val l = rememberLoad(r.conn, r.pub) { store.client.publication(r.conn, r.pub) }
    // A cancelled platform is off the publication (it can be added again with «+ Площадка»).
    val p = l.value?.let { pub -> pub.copy(variants = pub.variants.filter { it.status != "cancelled" }) }
    if (p == null) {
        Screen { Top(tr("Публикация")); Loads(l) {} }
        return
    }
    val v = p.variants.firstOrNull { it.id == r.net } ?: p.variants.firstOrNull()
    if (v == null) {
        Screen { Top(p.name); EmptyState(Lucide.Columns2, tr("В публикации нет вариантов"), tr("Агент ещё не подготовил ни одной площадки")) }
        return
    }
    when (r.view) {
        "picture" -> PubPicture(r, p, v)
        "preview" -> PreviewAll(r, p)
        "history" -> HistoryView(r, p, v)
        "tasks" -> VariantTasksView(r, p, v)
        "overview" -> PubOverview(r, p)
        else -> PubMain(r, p, v)
    }
}

/** The pictures of the variant on the whole screen; its edits and their editor while the post can still be changed. */
@Composable
private fun PubPicture(r: Route.Pub, p: Publication, v: Variant) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    val pictures = v.media.filter { it.isImage }
    // The same statuses the marks' editor lets a person write in.
    val editable = v.status in setOf("draft", "pending_review", "changes_requested", "approved")
    val notes = rememberLoad(r.conn, v.id, editable) { if (editable) store.client.videoNotes(r.conn, v.id) else Result.success(emptyList()) }.value
    // A link to a picture that is no longer there leads to the post.
    LaunchedEffect(pictures.isEmpty()) { if (pictures.isEmpty()) app.replace(r.copy(view = null, media = null)) }
    fun marks(m: Media) = Route.Marks(r.conn, r.project, p.id, v.id, media = m.id)
    PictureViewer(
        r.conn, pictures, r.media,
        onPage = { app.replace(r.copy(net = v.id, media = it.id)) },
        onClose = { app.back() },
        onShare = { share(shareLink(store, if (editable) marks(it) else r.copy(view = null, media = null)), p.name) },
        notes = if (editable) notes.orEmpty() else null,
        onEditor = { app.go(marks(it)) },
    )
}

@Composable
private fun PubMain(r: Route.Pub, p: Publication, v: Variant) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    val phone = compact
    val density = LocalDensity.current
    // A swipe across the screen goes to the next platform (right to left) or the one before it (left to right).
    val swipe = Modifier.pointerInput(p.id, v.id) {
        val edge = with(density) { 24.dp.toPx() }
        val far = with(density) { 72.dp.toPx() }
        var dx = 0f
        var fromEdge = false
        detectHorizontalDragGestures(
            onDragStart = { dx = 0f; fromEdge = it.x < edge },
            onDragEnd = {
                val i = p.variants.indexOfFirst { it.id == v.id }
                val to = when {
                    fromEdge -> null
                    dx < -far -> p.variants.getOrNull(i + 1)
                    dx > far -> p.variants.getOrNull(i - 1)
                    else -> null
                }
                if (to != null) app.go(r.copy(net = to.id, view = null))
            },
        ) { _, d -> dx += d }
    }
    val openEditor = if (v.video != null) ({ app.go(Route.Edits(r.conn, r.project, p.id, v.id, v.currentRevisionNumber)) }) else null
    val openPicture: (Media) -> Unit = { app.go(r.copy(net = v.id, view = "picture", media = it.id)) }
    Screen(bottom = { Decision(r, p, v, { app.go(r.copy(net = v.id, view = "revise")) }, { app.go(r.copy(net = v.id, view = "decline")) }) }, modifier = swipe) {
        Top(p.name, listOfNotNull(p.topic?.name, whenText(v.effectiveScheduledAt ?: p.scheduledAt)).joinToString(" · ")) {
            RoundKey(Lucide.Share2, tr("Поделиться"), "link") { share(shareLink(store, r.copy(net = v.id, view = null)), p.name) }
        }
        // Whether some account of the project has no variant here yet: only then «+ Площадка» is offered.
        val accounts = rememberLoad(r.conn, p.projectId) { store.client.accounts(r.conn, p.projectId) }.value
        val canAdd = accounts == null || freeAccounts(accounts, p).isNotEmpty()
        // The chosen platform's pill rolls to the middle of the row, so the next ones are in sight.
        val pills = rememberScrollState()
        val spots = remember(p.id) { mutableMapOf<String, Pair<Int, Int>>() }
        var rowWidth by remember { mutableStateOf(0) }
        LaunchedEffect(v.id, rowWidth) {
            val (x, w) = spots[v.id] ?: return@LaunchedEffect
            pills.animateScrollTo((x + w / 2 - rowWidth / 2).coerceIn(0, pills.maxValue))
        }
        ChipRow(Modifier.onSizeChanged { rowWidth = it.width }, pills) {
            p.variants.forEach { x ->
                val on = x.id == v.id
                val net = Nets.of(x.network)
                Row(
                    Modifier.mark("net:${x.id}").onPlaced { spots[x.id] = it.positionInParent().x.toInt() to it.size.width }.clip(CircleShape).border(if (on) 2.dp else 1.dp, if (on) Op.colors.brand else Kit.colors.border, CircleShape).background(if (on) Op.colors.brandSoft else Kit.colors.card)
                        .tap { app.go(r.copy(net = x.id, view = null)) }.padding(start = 5.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    NetBadge(net, 24.dp)
                    Text(net.title, style = Type.bodyMedium.copy(fontWeight = FontWeight.Medium))
                    Box(Modifier.size(7.dp).clip(CircleShape).background(statusColor(x.status)))
                }
            }
            // «+ Площадка»: another platform for this publication, as on the site. Hidden when every account already has a variant.
            if (canAdd) Row(
                Modifier.mark("add-platform").clip(CircleShape).border(1.dp, Kit.colors.border, CircleShape).background(Kit.colors.card)
                    .tap { app.go(r.copy(view = "add")) }.padding(start = 10.dp, end = 14.dp, top = 9.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Lucide.Plus, null, Modifier.size(16.dp), tint = Kit.colors.mutedForeground)
                Text(tr("Площадка"), style = Type.bodyMedium.copy(fontWeight = FontWeight.Medium))
            }
        }
        val errorReason = v.errorReason
        if (v.status == "failed" && errorReason != null) Banner(errorReason, Tone.Danger, Lucide.TriangleAlert, action = tr("Открыть площадку")) {
            app.go(Route.Section(r.conn, r.project, "platforms", v.accountId))
        }
        if (phone) {
            if (v.tall()) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { NetPreview(r.conn, p, v, Modifier.width(210.dp), openEditor, openPicture) }
            else NetPreview(r.conn, p, v, Modifier.fillMaxWidth(), openEditor, openPicture)
            Side(r, p, v)
        } else Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) { NetPreview(r.conn, p, v, Modifier.width(if (v.tall()) 300.dp else 460.dp), openEditor, openPicture) }
            Column(Modifier.width(400.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { Side(r, p, v) }
        }
    }
    // Dialogs are views of the route: each has its own link.
    if (r.view == "revise" && v.status == "pending_review") ReviseDialog(r.conn, p, v) { app.go(r.copy(view = null)) }
    if (r.view == "decline" && v.status == "pending_review") DeclineDialog(r.conn, p, v) { app.go(r.copy(view = null)) }
    if (r.view == "time") TimeDialog(r.conn, p.projectId, v) { app.go(r.copy(view = null)) }
    if (r.view == "add") AddPlatformDialog(r, p, v) { app.go(r.copy(view = null)) }
    if (r.view == "cancel" && v.status !in NOT_CANCELLABLE) CancelPlatformDialog(r, p, v) { app.go(r.copy(view = null)) }
}

/** The status and the time, the text with its editing, the ways to the media's edits, to the other views, to the task. */
@Composable
private fun Side(r: Route.Pub, p: Publication, v: Variant) {
    val app = LocalApp.current
    val store = LocalStore.current
    val locked = v.status == "published" || v.status == "publishing"
    val net = Nets.of(v.network)
    Panel(gap = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusPill(v.status)
            Text("${formatLabel(v.format)} · ${net.title}" + (v.account?.name?.let { " · $it" } ?: ""), Modifier.weight(1f), style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val at = Dates.local(v.publishedAt ?: v.effectiveScheduledAt ?: p.scheduledAt)
        // Waiting for approval with a time already gone: the time is red and asks for a new one.
        val late = v.status == "pending_review" && pastDue(p, v)
        Row(Modifier.fillMaxWidth().mark("time").clip(RoundedCornerShape(10.dp)).border(1.dp, if (late) Kit.colors.destructive else Kit.colors.border, RoundedCornerShape(10.dp)).then(if (locked) Modifier else Modifier.tap { app.go(r.copy(view = "time")) }).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Lucide.CalendarClock, null, size = 18.dp, tint = Kit.colors.mutedForeground)
            Column(Modifier.weight(1f)) {
                Text(if (v.status == "published") tr("Вышло") else tr("Выйдет"), style = Type.caption, color = Kit.colors.mutedForeground)
                Text(if (at == null) tr("Время не назначено") else whenText(v.publishedAt ?: v.effectiveScheduledAt ?: p.scheduledAt) + " · " + Dates.weekdayFull(at.date), style = Type.bodyMedium.copy(fontWeight = FontWeight.Medium), color = if (late) Kit.colors.destructive else Color.Unspecified)
                if (late) Text(tr("Время уже прошло — выберите новое"), Modifier.mark("time-past"), style = Type.caption, color = Kit.colors.destructive)
            }
            if (!locked) Text(tr("Изменить"), style = Type.caption.copy(fontWeight = FontWeight.SemiBold), color = Op.colors.brandText)
        }
    }

    var draft by remember(v.id, v.currentRevisionId) { mutableStateOf(v.content) }
    var saving by remember { mutableStateOf(false) }
    val editing = r.view == "edit"
    Panel(title = tr("Текст"), action = {
        if (!editing && !locked) Text(tr("Изменить"), Modifier.mark("edit-text").tap(RoundedCornerShape(8.dp)) { draft = v.content; app.go(r.copy(view = "edit")) }.padding(4.dp), style = Type.caption.copy(fontWeight = FontWeight.SemiBold), color = Op.colors.brandText)
    }, gap = 12.dp) {
        if (editing) {
            Input(draft, { draft = it }, Modifier.fillMaxWidth().mark("text-input"), singleLine = false, minLines = 5)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("{0} знаков", draft.length), Modifier.weight(1f), style = Type.caption, color = Kit.colors.mutedForeground)
                Button(tr("Отмена"), onClick = { app.go(r.copy(view = null)) }, variant = ButtonVariant.Outline, size = ButtonSize.Sm)
                Button(tr("Сохранить"), enabled = draft.isNotBlank() && draft != v.content && !saving, loading = saving, size = ButtonSize.Sm, modifier = Modifier.mark("text-save"), onClick = {
                    saving = true
                    store.scope.launch {
                        store.client.saveRevision(r.conn, v.id, draft.trim(), v.mediaIds, v.revisions.firstOrNull { it.id == v.currentRevisionId }?.title, tr("Правка вручную")).onSuccess { res ->
                            store.changed()
                            app.go(r.copy(view = null))
                            app.toast(tr("Версия {0} сохранена", res.revision.number), tr("Прежняя осталась в истории"))
                        }.onFailure { app.toasts.error(it) }
                        saving = false
                    }
                })
            }
        } else {
            PostText(v, Modifier.mark("pub:text"), Type.bodyMedium, Kit.colors.foreground, Op.colors.brandText)
            Text(tr("{0} знаков", v.content.length) + (v.currentRevisionNumber?.let { " · " + tr("Версия {0}", it) } ?: ""), style = Type.caption, color = Kit.colors.mutedForeground)
        }
    }

    Panel(flush = true, gap = 0.dp) {
        if (v.video != null) {
            Line(tr("Правки видео"), Modifier.mark("open-edits"), sub = tr("Отметить моменты и области, которые агент переделает"), chevron = true, leading = { Icon(Lucide.Scissors, null, size = 20.dp, tint = Op.colors.brandText) }, onClick = { app.go(Route.Edits(r.conn, r.project, p.id, v.id, v.currentRevisionNumber)) })
            RowLine(inset = 16.dp)
        } else if (v.picture() != null) {
            Line(tr("Метки на картинке"), Modifier.mark("open-marks"), sub = tr("Показать место на картинке и написать, что изменить"), chevron = true, leading = { Icon(Lucide.MapPin, null, size = 20.dp, tint = Op.colors.brandText) }, onClick = { app.go(Route.Marks(r.conn, r.project, p.id, v.id)) })
            RowLine(inset = 16.dp)
        }
        if (p.variants.size > 1) {
            Line(tr("Все площадки рядом"), Modifier.mark("open-preview"), sub = p.variants.joinToString(" · ") { Nets.of(it.network).title }, chevron = true, leading = { Icon(Lucide.Columns2, null, size = 20.dp, tint = Op.colors.brandText) }, onClick = { app.go(r.copy(view = "preview")) })
            RowLine(inset = 16.dp)
        }
        if (v.status !in NOT_CANCELLABLE) {
            Line(tr("Отменить площадку"), Modifier.mark("open-cancel"), sub = tr("Снять этот вариант. Площадку можно добавить заново через «+ Площадка»."), chevron = true, leading = { Icon(Lucide.X, null, size = 20.dp, tint = Kit.colors.destructive) }, onClick = { app.go(r.copy(view = "cancel")) })
            RowLine(inset = 16.dp)
        }
        Line(tr("История версий"), Modifier.mark("open-history"), sub = tr("Версий: {0} · сообщений: {1}", v.revisions.size, v.events.count { !it.comment.isNullOrBlank() }), chevron = true, leading = { Icon(Lucide.History, null, size = 20.dp, tint = Op.colors.brandText) }, onClick = { app.go(r.copy(view = "history")) })
        RowLine(inset = 16.dp)
        Line(
            tr("Задания"), Modifier.mark("open-tasks"),
            sub = if (v.openTaskId != null) tr("Агент работает над этим вариантом · все задания") else tr("Все задания по этой площадке и их статусы"),
            chevron = true, leading = { Icon(Lucide.ClipboardCheck, null, size = 20.dp, tint = Op.colors.brandText) },
            onClick = { app.go(r.copy(view = "tasks")) },
        )
        v.externalUrl?.let { url ->
            RowLine(inset = 16.dp)
            val uri = androidx.compose.ui.platform.LocalUriHandler.current
            Line(tr("Открыть на площадке"), sub = url, chevron = true, leading = { Icon(Lucide.ExternalLink, null, size = 20.dp, tint = Op.colors.brandText) }, onClick = { runCatching { uri.openUri(url) } })
        }
    }
}

/** The bottom bar: what the person can decide about this variant in the state it is in. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.Decision(r: Route.Pub, p: Publication, v: Variant, onRevise: () -> Unit, onDecline: () -> Unit) {
    val app = LocalApp.current
    val store = LocalStore.current
    val clipboard = LocalClipboardManager.current
    @Composable
    fun note(text: String) = Text(text, Modifier.weight(1f), style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 2)
    fun act(block: suspend () -> Result<*>, done: String) {
        store.scope.launch { block().onSuccess { store.changed(); app.toast(done) }.onFailure { app.toasts.error(it) } }
    }
    when (v.status) {
        "pending_review" -> {
            Button(tr("Отклонить"), onClick = onDecline, variant = ButtonVariant.Ghost, modifier = Modifier.mark("decline"))
            Button(tr("На доработку"), onClick = onRevise, variant = ButtonVariant.Outline, modifier = Modifier.mark("revise"))
            ApproveButton(r.conn, v, Modifier.weight(1f).mark("approve")) { force ->
                approve(app, store, r.conn, p, v, { app.go(r.copy(net = v.id, view = "time")) }, force) {
                    // The next variant of the same publication that still waits opens by itself.
                    p.variants.firstOrNull { it.id != v.id && it.status == "pending_review" }?.let { app.go(r.copy(net = it.id, view = null)) }
                }
            }
        }
        "approved", "scheduled" -> {
            note(tr("Выйдет {0}", whenText(v.effectiveScheduledAt ?: p.scheduledAt)))
            Button(tr("Вернуть на согласование"), onClick = { act({ store.client.revokeApproval(r.conn, v.id) }, tr("Снова на согласовании")) }, variant = ButtonVariant.Outline, modifier = Modifier.mark("unapprove"))
        }
        "changes_requested" -> note(tr("У агента на доработке. Новая версия придёт на согласование."))
        "generating" -> note(tr("Агент готовит вариант"))
        "publishing" -> note(tr("Публикуется…"))
        "rejected", "cancelled" -> note(tr("Отклонено — не выйдет"))
        "draft" -> {
            note(tr("Черновик агента"))
            Button(tr("Взять на согласование"), modifier = Modifier.mark("submit"), onClick = { act({ store.client.submit(r.conn, v.id) }, tr("Вариант в очереди согласования")) })
        }
        "published" -> {
            note(tr("Опубликовано {0}", whenText(v.publishedAt)))
            v.externalUrl?.let { url -> Button(tr("Скопировать ссылку"), onClick = { clipboard.setText(AnnotatedString(url)); app.toast(tr("Ссылка скопирована"), url) }, variant = ButtonVariant.Outline) }
        }
        "failed" -> {
            note(tr("Не вышло: {0}", v.errorReason ?: ""))
            Button(tr("Повторить публикацию"), modifier = Modifier.mark("retry"), onClick = { act({ store.client.retryPublish(r.conn, v.id) }, tr("Публикация поставлена снова")) })
        }
        else -> note(v.status)
    }
}

/** The day and the hour this variant goes out. */
@Composable
private fun TimeDialog(conn: String, project: String, v: Variant, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val store = LocalStore.current
    val today = Dates.today()
    val was = Dates.local(v.effectiveScheduledAt)
    var day by remember { mutableStateOf(was?.date?.let { (it.toEpochDays() - today.toEpochDays()).toInt().coerceIn(0, 13) } ?: 1) }
    var typed by remember { mutableStateOf(was?.let { Dates.clock(it) } ?: "10:30") }
    var soon by remember { mutableStateOf(false) }
    val time = parseClock(typed)
    val now = kotlin.time.Clock.System.now()
    val nowClock = Dates.clock(now.toLocalDateTime(Dates.zone))
    val past = !soon && time != null && day == 0 && time <= nowClock
    val instant = when {
        soon -> now + 5.minutes
        time == null -> null
        else -> {
            val date = kotlinx.datetime.LocalDate.fromEpochDays(today.toEpochDays() + day)
            val (h, m) = time.split(':').map { it.toInt() }
            kotlinx.datetime.LocalDateTime(date.year, date.month, date.day, h, m).toInstant(Dates.zone)
        }
    }
    val readers = remember(project, v.account?.language) { readerZones(store.project(conn, project)?.timezone, v.account?.language) }
    Dialog(onDismiss, tr("Когда опубликовать"), Nets.of(v.network).title, icon = Lucide.CalendarClock, footer = {
        DialogActions(tr("Сохранить"), onCancel = onDismiss, enabled = instant != null && !past, onConfirm = {
            val instant = (if (soon) kotlin.time.Clock.System.now() + 5.minutes else instant) ?: return@DialogActions
            store.scope.launch {
                store.client.setSchedule(conn, v.id, instant.toString()).onSuccess {
                    store.changed()
                    app.toast(tr("Время изменено"), whenText(instant.toString()))
                }.onFailure { app.toasts.error(it) }
            }
            onDismiss()
        })
    }) {
        Label(tr("День"))
        ChipRow {
            (0..6).forEach { d ->
                val date = kotlinx.datetime.LocalDate.fromEpochDays(today.toEpochDays() + d)
                Chip(Dates.dayName(date), !soon && day == d, { day = d; soon = false }, Modifier.mark("day:$d"))
            }
        }
        Label(tr("Время"))
        ChipRow {
            Chip(tr("Как можно скорее"), soon, { soon = true }, Modifier.mark("at:soon"))
            listOf("09:00", "10:30", "12:00", "16:00", "18:00", "20:00").forEach { t -> Chip(t, !soon && time == t, { typed = t; soon = false }, Modifier.mark("at:$t")) }
        }
        Input(
            if (soon) "" else typed, { typed = it; soon = false }, Modifier.fillMaxWidth().mark("at:custom"),
            placeholder = tr("Своё время, например 14:45"), isInvalid = !soon && time == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        when {
            soon -> Text(tr("Выйдет через 5 минут — до этого публикацию можно отменить"), style = Type.caption, color = Kit.colors.mutedForeground)
            time == null -> Text(tr("Введите время в виде ЧЧ:ММ"), style = Type.caption, color = Kit.colors.destructive)
            past -> Text(tr("Это время сегодня уже прошло"), style = Type.caption, color = Kit.colors.destructive)
        }
        if (readers.isNotEmpty() && instant != null) {
            Label(tr("Время у читателей"))
            readers.forEach { z ->
                val t = instant.toLocalDateTime(z.zone)
                Row(Modifier.fillMaxWidth().mark("reader-time:${z.id}"), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(tr(z.name), style = Type.caption, color = Kit.colors.mutedForeground)
                    Text(Dates.weekdayShort(t.date) + ", " + Dates.short(t.date) + ", " + Dates.clock(t), style = Type.caption)
                }
            }
        }
    }
}

/** "14:45", "14.45", "1445" or "9" typed by hand → "HH:MM"; null when it is not a time of day. */
private fun parseClock(s: String): String? {
    val parts = s.trim().split(':', '.', ',', ' ', '-').filter { it.isNotEmpty() }
    val (h, m) = when {
        parts.size == 2 -> parts[0].toIntOrNull() to parts[1].takeIf { it.length == 2 }?.toIntOrNull()
        parts.size == 1 && parts[0].all { it.isDigit() } && parts[0].length in 1..4 ->
            parts[0].let { d -> if (d.length <= 2) d.toIntOrNull() to 0 else d.dropLast(2).toIntOrNull() to d.takeLast(2).toIntOrNull() }
        else -> return null
    }
    if (h == null || m == null || h !in 0..23 || m !in 0..59) return null
    return h.toString().padStart(2, '0') + ":" + m.toString().padStart(2, '0')
}

/** A place where readers live: its IANA zone, a name to show, and the standard UTC offset used where the zone database is missing (the web). */
private class ReaderZone(val id: String, val name: String, val offsetHours: Int) {
    val zone: TimeZone by lazy { runCatching { TimeZone.of(id) }.getOrElse { UtcOffset(hours = offsetHours).asTimeZone() } }
}

/** Where readers of a language mostly live (the account's language is a lowercase code). */
private val languageZones = mapOf(
    "ru" to listOf(ReaderZone("Europe/Moscow", "Москва", 3)),
    "en" to listOf(ReaderZone("America/New_York", "Нью-Йорк", -5), ReaderZone("Europe/London", "Лондон", 0)),
    "es" to listOf(ReaderZone("Europe/Madrid", "Испания", 1), ReaderZone("America/Mexico_City", "Мексика", -6), ReaderZone("America/Argentina/Buenos_Aires", "Аргентина", -3)),
    "pt" to listOf(ReaderZone("America/Sao_Paulo", "Бразилия", -3), ReaderZone("Europe/Lisbon", "Португалия", 0)),
    "de" to listOf(ReaderZone("Europe/Berlin", "Германия", 1)),
    "fr" to listOf(ReaderZone("Europe/Paris", "Франция", 1)),
    "it" to listOf(ReaderZone("Europe/Rome", "Италия", 1)),
    "tr" to listOf(ReaderZone("Europe/Istanbul", "Турция", 3)),
    "uk" to listOf(ReaderZone("Europe/Kyiv", "Украина", 2)),
    "kk" to listOf(ReaderZone("Asia/Almaty", "Казахстан", 5)),
    "vi" to listOf(ReaderZone("Asia/Ho_Chi_Minh", "Вьетнам", 7)),
    "id" to listOf(ReaderZone("Asia/Jakarta", "Индонезия", 7)),
)

/** The zones to show the time in: the project's own zone, then where readers of the platform's language live; not the one the phone is in. */
private fun readerZones(projectZone: String?, language: String?): List<ReaderZone> {
    val byLanguage = languageZones[language?.trim()?.lowercase()?.take(2)].orEmpty()
    val known = languageZones.values.flatten()
    val own = projectZone?.trim()?.takeIf { it.isNotEmpty() }?.let { id ->
        known.firstOrNull { it.id == id } ?: runCatching { TimeZone.of(id) }.getOrNull()?.let { ReaderZone(id, id.substringAfterLast('/').replace('_', ' '), 0) }
    }
    return (listOfNotNull(own) + byLanguage).distinctBy { it.id }.filter { it.id != Dates.zone.id }
}

// ───────────────────────────── as the platform shows it ─────────────────────────────

/** A variant's text with its formatting (`<b>`, `<i>`, …) and links that open on tap — see [richText]. */
@Composable
internal fun PostText(v: Variant, modifier: Modifier = Modifier, style: TextStyle, color: Color, link: Color, maxLines: Int = Int.MAX_VALUE) {
    val text = remember(v.content, v.network, link) { richText(v.content, v.network, link) }
    BasicText(text, modifier, style.copy(color = color), overflow = TextOverflow.Ellipsis, maxLines = maxLines)
}

/** A variant drawn the way its platform shows it: a channel's message, a wall post, an article card, a vertical video. */
@Composable
fun NetPreview(conn: String, p: Publication, v: Variant, modifier: Modifier = Modifier, onPlay: (() -> Unit)? = null, onPicture: ((Media) -> Unit)? = null) {
    val shape = RoundedCornerShape(16.dp)
    val net = Nets.of(v.network)
    val project = LocalStore.current.project(conn, p.projectId)?.name ?: ""
    val pic = v.picture()
    val poster = v.video?.previewUrl ?: pic?.url
    // What a tap on the picture does: a video plays, a picture opens on the whole screen. Where neither is offered
    // (the feed, the stories) the tap is the surrounding card's.
    val open: Modifier = when {
        v.video != null && onPlay != null -> Modifier.mark("play").tap(hover = false, onClick = onPlay)
        v.video == null && pic != null && onPicture != null -> Modifier.mark("picture").tap(hover = false) { onPicture(pic) }
        else -> Modifier
    }
    when {
        v.tall() -> Box(modifier.aspectRatio(9f / 16f).clip(shape).background(Color(0xFF101114)).then(open)) {
            if (poster != null) RemoteImage(conn, poster, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.7f)))))
            if (v.format == "story") Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(3) { i -> Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i == 0) 0.95f else 0.4f))) }
            }
            Row(Modifier.padding(start = 12.dp, top = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NetBadge(net, 26.dp)
                Text(project, style = Type.caption.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
            }
            if (v.isVideo()) Box(Modifier.align(Alignment.Center).size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) { Icon(Lucide.Play, null, size = 26.dp, tint = Color.White) }
            Column(Modifier.align(Alignment.BottomStart).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PostText(v, style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White, link = Color(0xFF9FD4FF), maxLines = 3)
                val d = v.video?.av?.durationSec
                if (d != null) Text("${d.toInt() / 60}:${(d.toInt() % 60).toString().padStart(2, '0')} · " + formatLabel(v.format), style = Type.caption, color = Color.White.copy(alpha = 0.8f))
            }
        }
        v.format == "article" -> ArticlePreview(conn, v, project, net, modifier, open)
        net.id == "threads" -> ThreadsPreview(conn, v, project, whenText(v.effectiveScheduledAt ?: p.scheduledAt), modifier, open)
        net.id == "bluesky" -> BlueskyPreview(conn, v, project, whenText(v.effectiveScheduledAt ?: p.scheduledAt), modifier, open)
        net.id == "instagram" -> InstagramPreview(conn, v, project, modifier, open)
        net.id == "facebook" -> FacebookPreview(conn, v, project, whenText(v.effectiveScheduledAt ?: p.scheduledAt), modifier, open)
        net.id == "hackernews" -> HackerNewsPreview(v, project, modifier)
        net.id == "devto" -> ArticlePreview(conn, v, project, net, modifier, open)
        net.id == "telegram" -> Box(modifier.clip(shape).background(Brush.verticalGradient(listOf(Color(0xFFCFE3F1), Color(0xFFB9D7C4)))).padding(12.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White)) {
                if (pic != null) RemoteImage(conn, pic.url, Modifier.fillMaxWidth().height(170.dp).then(open))
                Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(v.account?.name ?: project, style = Type.caption.copy(fontWeight = FontWeight.SemiBold), color = net.color)
                    PostText(v, style = Type.bodyMedium, color = Color(0xFF16181C), link = Color(0xFF168ACD))
                    Dates.local(v.effectiveScheduledAt)?.let { Text(Dates.clock(it), Modifier.align(Alignment.End), style = Type.caption, color = Color(0xFF8A96A3)) }
                }
            }
        }
        net.id == "dzen" -> Column(modifier.clip(shape).background(Kit.colors.card).border(1.dp, Kit.colors.border, shape)) {
            if (pic != null) RemoteImage(conn, pic.url, Modifier.fillMaxWidth().height(180.dp).then(open))
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(v.currentRevision?.title ?: plainText(v.content).substringBefore(". "), style = Kit.typography.h4.copy(fontWeight = FontWeight.Bold))
                Text(plainText(v.content).substringAfter(". ", ""), style = Type.bodyMedium, color = Kit.colors.mutedForeground, maxLines = 6, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NetBadge(net, 20.dp)
                    Text(v.account?.name ?: project, style = Type.caption, color = Kit.colors.mutedForeground)
                }
            }
        }
        net.id == "twogis" || net.id == "yandex_maps" || net.id == "google_business" -> Column(modifier.clip(shape).background(Kit.colors.card).border(1.dp, Kit.colors.border, shape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NetBadge(net, 34.dp)
                Column {
                    Text(v.account?.name ?: project, style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                    Text(tr("Новость организации"), style = Type.caption, color = Kit.colors.mutedForeground)
                }
            }
            PostText(v, style = Type.bodyMedium, color = Kit.colors.foreground, link = Op.colors.brandText)
            if (pic != null) RemoteImage(conn, pic.url, Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(10.dp)).then(open))
        }
        else -> Column(modifier.clip(shape).background(Kit.colors.card).border(1.dp, Kit.colors.border, shape)) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Avatar(v.account?.name ?: project, 36.dp)
                Column {
                    Text(v.account?.name ?: project, style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = net.color)
                    Text(whenText(v.effectiveScheduledAt ?: p.scheduledAt), style = Type.caption, color = Kit.colors.mutedForeground)
                }
            }
            PostText(v, Modifier.padding(horizontal = 14.dp), Type.bodyMedium, Kit.colors.foreground, Op.colors.brandText)
            if (pic != null) RemoteImage(conn, pic.url, Modifier.padding(14.dp).fillMaxWidth().height(170.dp).clip(RoundedCornerShape(10.dp)).then(open))
            Row(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp, top = if (pic == null) 14.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                listOf(Lucide.Heart, Lucide.MessageCircle, Lucide.Share2).forEach { Icon(it, null, size = 20.dp, tint = Kit.colors.mutedForeground) }
            }
        }
    }
}

/** 08 — one publication on every platform: side by side on a tablet, leafed through on a phone. */
@Composable
private fun PreviewAll(r: Route.Pub, p: Publication) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    @Composable
    fun head(v: Variant) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NetBadge(Nets.of(v.network), 24.dp)
        Text(Nets.of(v.network).title, Modifier.weight(1f), style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
        StatusPill(v.status)
    }
    Screen {
        Top(tr("Все площадки рядом"), p.name) {
            RoundKey(Lucide.Share2, tr("Поделиться"), "link") { share(shareLink(store, r.copy(view = null)), p.name) }
        }
        if (compact) {
            val start = p.variants.indexOfFirst { it.id == r.net }.coerceAtLeast(0)
            val pager = rememberPagerState(start) { p.variants.size }
            LaunchedEffect(pager.currentPage) { p.variants.getOrNull(pager.currentPage)?.let { if (it.id != r.net) app.go(r.copy(net = it.id)) } }
            HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 20.dp), pageSpacing = 12.dp) { i ->
                val v = p.variants[i]
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    head(v)
                    NetPreview(r.conn, p, v, Modifier.fillMaxWidth(), onPicture = { app.go(r.copy(net = v.id, view = "picture", media = it.id)) })
                    Button(tr("Открыть вариант"), onClick = { app.go(r.copy(net = v.id, view = null)) }, variant = ButtonVariant.Outline, modifier = Modifier.fillMaxWidth())
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                p.variants.forEachIndexed { i, _ -> Box(Modifier.size(if (i == pager.currentPage) 18.dp else 7.dp, 7.dp).clip(CircleShape).background(if (i == pager.currentPage) Op.colors.brand else Kit.colors.border)) }
            }
        } else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            p.variants.forEach { v ->
                Column(Modifier.width(if (v.tall()) 250.dp else 340.dp).mark("col:${v.id}").tap(RoundedCornerShape(16.dp), hover = false) { app.go(r.copy(net = v.id, view = null)) }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    head(v)
                    NetPreview(r.conn, p, v, Modifier.fillMaxWidth(), onPicture = { app.go(r.copy(net = v.id, view = "picture", media = it.id)) })
                }
            }
        }
    }
}

// ───────────────────────────── versions ─────────────────────────────

/** Words of [b] against [a]: 0 — kept, 1 — added, -1 — removed (a longest-common-subsequence walk). */
internal fun diff(a: String, b: String): List<Pair<Int, String>> {
    val x = a.split(' ')
    val y = b.split(' ')
    val t = Array(x.size + 1) { IntArray(y.size + 1) }
    for (i in x.indices.reversed()) for (j in y.indices.reversed()) t[i][j] = if (x[i] == y[j]) t[i + 1][j + 1] + 1 else maxOf(t[i + 1][j], t[i][j + 1])
    val out = mutableListOf<Pair<Int, String>>()
    var i = 0
    var j = 0
    while (i < x.size && j < y.size) {
        if (x[i] == y[j]) { out += 0 to x[i]; i++; j++ } else if (t[i + 1][j] >= t[i][j + 1]) { out += -1 to x[i]; i++ } else { out += 1 to y[j]; j++ }
    }
    while (i < x.size) out += -1 to x[i++]
    while (j < y.size) out += 1 to y[j++]
    return out
}

private fun author(rev: Revision): String = if (rev.authorType == "agent") tr("Агент") else tr("Человек")

/**
 * 09 — the versions of a variant's text. A version is shown against the one before it: what came in green, what
 * went red and struck through. An older version can be brought back — as a new one, nothing is lost.
 */
@Composable
private fun HistoryView(r: Route.Pub, p: Publication, v: Variant) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    val revs = v.revisions.sortedBy { it.number }
    if (revs.isEmpty()) {
        Screen { Top(tr("История версий"), p.name); EmptyState(Lucide.History, tr("Версий нет"), tr("У варианта ещё нет сохранённых версий")) }
        return
    }
    val sel = revs.firstOrNull { r.v != null && it.number == r.v }
        ?: revs.firstOrNull { r.revId != null && it.id == r.revId }
        ?: revs.last()
    val prev = revs.getOrNull(revs.indexOf(sel) - 1)
    var plain by remember { mutableStateOf(false) }
    val versions: @Composable () -> Unit = {
        Panel(title = tr("Версии"), flush = true) {
            revs.reversed().forEachIndexed { i, rev ->
                if (i > 0) RowLine(inset = 16.dp)
                Line(
                    tr("Версия {0}", rev.number) + if (rev === revs.last()) " · " + tr("последняя") else "",
                    Modifier.mark("rev:${rev.number}"), sub = author(rev) + " · " + whenText(rev.createdAt) + (rev.note?.let { "\n$it" } ?: ""), selected = rev === sel,
                    leading = { if (rev.authorType == "agent") Box(Modifier.size(32.dp).clip(CircleShape).background(Op.colors.brandSoft), contentAlignment = Alignment.Center) { Icon(Lucide.Pencil, null, size = 15.dp, tint = Op.colors.brandText) } else Avatar(author(rev), 32.dp) },
                    onClick = { app.go(r.copy(v = rev.number)) },
                )
            }
        }
    }
    val text: @Composable () -> Unit = {
        Panel(title = tr("Версия {0}", sel.number), description = if (prev != null && !plain) tr("Изменения к версии {0}", prev.number) else null, action = {
            if (prev != null) Text(if (plain) tr("Показать изменения") else tr("Только текст"), Modifier.mark("diff-toggle").tap(RoundedCornerShape(8.dp)) { plain = !plain }.padding(4.dp), style = Type.caption.copy(fontWeight = FontWeight.SemiBold), color = Op.colors.brandText)
        }, gap = 12.dp) {
            val add = Tone.Success.color()
            val del = Tone.Danger.color()
            val body = Type.bodyMedium.copy(color = Kit.colors.foreground, lineHeight = Type.bodyMedium.lineHeight * 1.15f)
            if (prev == null || plain) Text(sel.content, style = body) else BasicText(
                buildAnnotatedString {
                    diff(prev.content, sel.content).forEach { (kind, word) ->
                        when (kind) {
                            1 -> withStyle(SpanStyle(background = add.copy(alpha = 0.2f))) { append(word) }
                            -1 -> withStyle(SpanStyle(background = del.copy(alpha = 0.14f), color = del, textDecoration = TextDecoration.LineThrough)) { append(word) }
                            else -> append(word)
                        }
                        append(" ")
                    }
                },
                style = body,
            )
            if (sel !== revs.last() && v.status != "published") Button(tr("Вернуть эту версию"), variant = ButtonVariant.Outline, modifier = Modifier.mark("restore"), onClick = {
                store.scope.launch {
                    store.client.saveRevision(r.conn, v.id, sel.content, sel.mediaIds, sel.title, tr("Возврат к версии {0}", sel.number)).onSuccess { res ->
                        store.changed()
                        app.go(r.copy(v = null))
                        app.toast(tr("Версия {0} сохранена", res.revision.number), tr("Текст как в версии {0}", sel.number))
                    }.onFailure { app.toasts.error(it) }
                }
            })
        }
    }
    val talk: @Composable () -> Unit = {
        var msg by remember { mutableStateOf("") }
        val said = v.events.filter { !it.comment.isNullOrBlank() }.sortedBy { it.createdAt }
        Panel(title = tr("Обсуждение"), gap = 12.dp) {
            if (said.isEmpty()) Text(tr("Сообщений пока нет"), style = Type.caption, color = Kit.colors.mutedForeground)
            said.forEach { m ->
                val agent = m.actorType == "agent"
                val who = when (m.actorType) { "agent" -> tr("Агент"); "system" -> tr("Система"); else -> tr("Человек") }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (agent) Box(Modifier.size(28.dp).clip(CircleShape).background(Op.colors.brandSoft), contentAlignment = Alignment.Center) { Icon(Lucide.Pencil, null, size = 13.dp, tint = Op.colors.brandText) } else Avatar(who, 28.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(who + " · " + whenText(m.createdAt), style = Type.caption, color = Kit.colors.mutedForeground)
                        Text(m.comment.orEmpty(), style = Type.bodyMedium)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Input(msg, { msg = it }, Modifier.weight(1f).mark("talk-text"), placeholder = tr("Написать агенту"))
                RoundKey(Lucide.Send, tr("Отправить"), "talk-send", tint = if (msg.isBlank()) Kit.colors.mutedForeground else Op.colors.brandText) {
                    val text = msg.trim()
                    if (text.isNotEmpty()) store.scope.launch {
                        store.client.comment(r.conn, v.id, text).onSuccess { msg = ""; store.changed() }.onFailure { app.toasts.error(it) }
                    }
                }
            }
        }
    }
    Screen {
        Top(tr("История версий"), "${p.name} · ${Nets.of(v.network).title}") {
            RoundKey(Lucide.Share2, tr("Поделиться"), "link") {
                share(shareLink(store, r.copy(net = v.id, view = "history", v = sel.number, revId = sel.id), revId = sel.id), p.name)
            }
        }
        if (compact) { text(); versions(); talk() }
        else Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.width(360.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { versions() }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) { text(); talk() }
        }
    }
}
