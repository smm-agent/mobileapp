package op.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.Columns2
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.GalleryVerticalEnd
import com.composables.icons.lucide.History
import com.composables.icons.lucide.Layers
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MapPin
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.RotateCcw
import com.composables.icons.lucide.Scissors
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.SlidersHorizontal
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.Undo2
import com.composables.icons.lucide.WandSparkles
import com.composables.icons.lucide.X
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonSize
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Input
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import cx.m42.superizer.kit.TextVariant
import kotlinx.coroutines.launch
import op.AppState
import op.FeedItem
import op.FeedMemory
import op.FeedStatus
import op.LocalApp
import op.LocalStore
import op.OpStore
import op.Route
import op.feedKey
import op.filterFeed
import op.i18n.tr
import op.isVideoLike
import op.keepOrder
import op.loadFeed
import op.mark
import op.rankFeed
import op.rememberLoad
import op.safeArea
import op.siblingsOf
import op.storiesOrder
import op.theme.Op
import op.theme.Type
import op.ui.kit.Chip
import op.ui.kit.Dialog
import op.ui.kit.EmptyState
import op.ui.kit.Menu
import op.ui.kit.MenuItem
import op.ui.kit.Nets
import op.ui.kit.Panel
import op.ui.kit.PullToRefresh
import op.ui.kit.RemoteImage
import op.ui.kit.RowLine
import op.ui.kit.Tone
import op.ui.kit.ago
import op.ui.kit.color
import op.ui.kit.compact
import op.ui.kit.formatLabel
import op.ui.kit.tap
import op.ui.kit.whenText
import op.ui.parts.Avatar
import op.ui.parts.ChipRow
import op.ui.parts.CountBadge
import op.ui.parts.Label
import op.ui.parts.Line
import op.ui.parts.NetBadge
import op.ui.parts.StatusPill
import op.ui.parts.plainText
import openpost.data.noteCounts
import openpost.data.retryPublish
import openpost.data.revokeApproval
import openpost.data.requestChanges
import openpost.data.variant

/*
 * «Лента» — what the agents made, the way the platforms will show it, one post after another as in a social
 * network: of one project or of every project of every connection. Over it — the stories: what waits for the
 * person, one at a time on the whole screen. Both take the whole screen; the app's header and tabs are not there.
 */

/** How many variants each server is asked for at a time; «Показать ещё» asks for more, up to the server's 500. */
private const val PAGE = 150

private val Night = Color(0xFF0B0C0E)

private fun now(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()

/** Into the feed from anywhere: the filters off, the order and the place made anew. */
fun AppState.openFeed(store: OpStore, conn: String?, project: String?) {
    store.feeds.remove(feedKey(conn, project))
    go(Route.Feed(conn, project))
}

private fun pubRoute(i: FeedItem, view: String? = null) = Route.Pub(i.conn, i.publication.projectId, i.v.publicationId, i.v.id, view)

private fun editsRoute(i: FeedItem) = Route.Edits(i.conn, i.publication.projectId, i.v.publicationId, i.v.id, i.v.currentRevisionNumber)

/** «ждёт 3 ч», «выйдет …», «вышло …»: the time that matters for the variant in its state. */
private fun timeOf(v: openpost.data.Variant, now: Long): String = when (v.status) {
    "pending_review" -> v.waitingSince?.let { tr("ждёт {0}", ago(it, now)) } ?: whenText(v.effectiveScheduledAt)
    "published" -> whenText(v.publishedAt)
    else -> whenText(v.effectiveScheduledAt ?: v.platformScheduledAt ?: v.scheduledAt)
}

// ───────────────────────────── the feed ─────────────────────────────

@Composable
fun FeedScreen(r: Route.Feed) {
    val app = LocalApp.current
    val store = LocalStore.current
    val safe = safeArea()
    val key = feedKey(r.conn, r.project)
    val memory = remember(key) { store.feeds.getOrPut(key) { FeedMemory() } }
    var limit by remember(key) { mutableStateOf(PAGE) }
    val l = rememberLoad("feed", r.conn, r.project) { store.loadFeed(r.conn, r.project, FeedStatus.All.statuses, limit) }
    // What was on screen before stays there while it reloads, and on the way back from a post.
    val load = l.value ?: memory.load
    val ordered = remember(load) {
        val list = keepOrder(memory.order, rankFeed(load?.items.orEmpty()))
        if (load != null) {
            memory.load = load
            memory.order = list.map { it.key }
            list.forEach { memory.was.getOrPut(it.key) { it.v.status } }
        }
        list
    }
    val shown = remember(ordered, r.st, r.fmt, r.net) { filterFeed(ordered, r.st, r.fmt, r.net, memory.was) }
    val list = rememberLazyListState(memory.first, memory.offset)
    DisposableEffect(list) {
        onDispose {
            memory.first = list.firstVisibleItemIndex
            memory.offset = list.firstVisibleItemScrollOffset
        }
    }
    val now = remember(load) { now() }
    BoxWithConstraints(Modifier.fillMaxSize().background(Op.colors.canvas)) {
        val column = min(maxWidth, 620.dp)
        val screen = maxHeight
        PullToRefresh(store.pulling, store::pull, Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize().mark("feed"),
                state = list,
                contentPadding = PaddingValues(top = safe.top + 64.dp, bottom = safe.bottom + 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp),
            ) {
                item("head") { FeedHead(r, ordered, Modifier.width(column)) }
                load?.failed?.forEach { (conn, why) ->
                    item("failed:$conn") {
                        op.ui.parts.Banner(tr("{0}: не удалось загрузить — {1}", store.connection(conn)?.title ?: conn, why), Tone.Warn, Lucide.RefreshCw, Modifier.width(column).padding(horizontal = 12.dp), action = tr("Повторить"), onAction = l.reload)
                    }
                }
                when {
                    load == null && l.error != null -> item("error") {
                        EmptyState(Lucide.RefreshCw, tr("Не удалось загрузить"), l.error.message ?: "", Modifier.width(column)) {
                            Button(tr("Повторить"), onClick = l.reload, variant = ButtonVariant.Outline)
                        }
                    }
                    load == null -> item("loading") { Text(tr("Загрузка…"), Modifier.padding(vertical = 40.dp), variant = TextVariant.Muted) }
                    shown.isEmpty() -> item("empty") {
                        EmptyState(
                            Lucide.GalleryVerticalEnd,
                            if (ordered.isEmpty()) tr("Лента пуста") else tr("Здесь пусто"),
                            if (ordered.isEmpty()) tr("Посты появятся, когда агенты их подготовят.") else tr("Под этот фильтр ничего не подходит."),
                            Modifier.width(column),
                        ) { if (ordered.isNotEmpty()) Button(tr("Показать всё"), onClick = { app.go(Route.Feed(r.conn, r.project)) }, variant = ButtonVariant.Outline) }
                    }
                }
                items(shown, key = { it.key }) { item ->
                    FeedCard(item, siblingsOf(item, ordered), screen, now, Modifier.width(column)) { on, sheet -> app.go(r.copy(item = on.v.id, sheet = sheet)) }
                }
                if (load != null && shown.isNotEmpty()) item("tail") {
                    if (load.more && limit < 500) Button(tr("Показать ещё"), onClick = { limit = (limit + PAGE * 2).coerceAtMost(500); l.reload() }, Modifier.mark("feed:more").padding(vertical = 12.dp), variant = ButtonVariant.Outline)
                    else Text(tr("Это всё"), Modifier.padding(vertical = 16.dp), style = Type.caption, color = Kit.colors.mutedForeground)
                }
            }
        }
        FeedTop(r)
    }
    val open = ordered.firstOrNull { it.v.id == r.item }
    val close = { app.go(r.copy(item = null, sheet = null)) }
    when (r.sheet) {
        "filter" -> FilterSheet(r, ordered, close)
        "magic" -> open?.let { MagicSheet(it, onRevise = { app.go(r.copy(sheet = "revise")) }, onDecline = { app.go(r.copy(sheet = "decline")) }, onDismiss = close) }
        "revise" -> open?.takeIf { it.v.status == "pending_review" }?.let { ReviseDialog(it.conn, it.publication, it.v, close) }
        "decline" -> open?.takeIf { it.v.status == "pending_review" }?.let { DeclineDialog(it.conn, it.publication, it.v, close) }
        "send" -> open?.let { SendEdits(it, close) }
    }
}

/** «Отправить правки» of a variant: the count is asked of the server, then the same dialog as everywhere. */
@Composable
private fun SendEdits(i: FeedItem, onDismiss: () -> Unit) {
    val store = LocalStore.current
    val unsent = rememberLoad(i.conn, i.v.id, "feed-notes") { store.client.noteCounts(i.conn, i.v.id) }.value?.unsent ?: return
    SendEditsDialog(i.conn, i.v, unsent, onDismiss)
}

/** Over the feed: back, the scope (a project or every one) with the way to another, the filter. */
@Composable
private fun FeedTop(r: Route.Feed) {
    val app = LocalApp.current
    val store = LocalStore.current
    val safe = safeArea()
    var choosing by remember { mutableStateOf(false) }
    val connections by store.session.connections.collectAsState()
    val scope = if (r.conn != null && r.project != null) store.project(r.conn, r.project)?.name ?: "" else tr("Все аккаунты")
    val active = listOfNotNull(r.st, r.fmt, r.net).size
    Column(Modifier.fillMaxWidth().background(Op.colors.canvas.copy(alpha = 0.97f)).padding(top = safe.top)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(44.dp).mark("back").clip(CircleShape).tap { app.back() }, contentAlignment = Alignment.Center) {
                Icon(Lucide.ArrowLeft, tr("Назад"), size = 22.dp, tint = Kit.colors.foreground)
            }
            Box {
                Row(
                    Modifier.mark("feed:scope").clip(RoundedCornerShape(10.dp)).tap { choosing = true }.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column {
                        Text(tr("Лента"), style = Type.bodyMedium.copy(fontWeight = FontWeight.Bold))
                        Text(scope, style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Lucide.ChevronDown, null, size = 16.dp, tint = Kit.colors.mutedForeground)
                }
                Menu(choosing, onDismiss = { choosing = false }, alignEnd = false, width = 300.dp, maxHeight = 520.dp) {
                    MenuItem(tr("Все аккаунты"), onClick = { choosing = false; app.openFeed(store, null, null) }, icon = Lucide.Layers, selected = r.project == null)
                    connections.forEach { c ->
                        store.projects[c.id].orEmpty().forEach { p ->
                            MenuItem(
                                p.name, onClick = { choosing = false; app.openFeed(store, c.id, p.id) }, selected = r.conn == c.id && r.project == p.id,
                                hint = if (connections.size > 1) c.title else p.counters.pendingReview.takeIf { it > 0 }?.let { tr("ждут: {0}", it) },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(44.dp).mark("feed:filter").clip(CircleShape).tap { app.go(r.copy(item = null, sheet = "filter")) }, contentAlignment = Alignment.Center) {
                Icon(Lucide.SlidersHorizontal, tr("Фильтр"), size = 21.dp, tint = Kit.colors.foreground)
                if (active > 0) CountBadge(active, Modifier.align(Alignment.TopEnd).offset(x = (-2).dp, y = 4.dp), color = Op.colors.brand, ring = Op.colors.canvas)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.colors.border))
    }
}

private val statusLabels: List<Pair<FeedStatus, String>>
    @Composable get() = listOf(
        FeedStatus.All to tr("Все"),
        FeedStatus.Waiting to tr("Ждут решения"),
        FeedStatus.Planned to tr("Запланировано"),
        FeedStatus.Out to tr("Опубликовано"),
        FeedStatus.Work to tr("У агента"),
        FeedStatus.Failed to tr("Ошибки"),
    )

/** At the head of the feed: the statuses with their counts and the platforms present — a tap filters. */
@Composable
private fun FeedHead(r: Route.Feed, all: List<FeedItem>, modifier: Modifier) {
    val app = LocalApp.current
    Column(modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ChipRow {
            statusLabels.forEach { (s, label) ->
                val count = filterFeed(all, s.key, r.fmt, r.net).size
                if (s == FeedStatus.All || count > 0 || r.st == s.key) Chip(label, r.st == s.key, { app.go(r.copy(st = s.key)) }, Modifier.mark("feed:st:${s.key ?: "all"}"), count = count)
            }
        }
        val nets = all.map { it.v.network }.distinct()
        if (nets.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            nets.forEach { n ->
                val on = r.net == n
                Box(
                    Modifier.mark("feed:net:$n").clip(CircleShape).border(if (on) 2.5.dp else 1.dp, if (on) Op.colors.brand else Kit.colors.border, CircleShape)
                        .tap(CircleShape) { app.go(r.copy(net = if (on) null else n)) }.padding(4.dp),
                ) { NetBadge(n, 30.dp) }
            }
        }
    }
}

/**
 * One variant as its platform shows it, with OpenPost's strip over it (the project, the platform, the state) and
 * the decision under it. The other platforms of its publication are leafed through sideways; each of them also has
 * its own place further down the feed, for those who only scroll down.
 */
@Composable
private fun FeedCard(item: FeedItem, siblings: List<FeedItem>, screen: Dp, now: Long, modifier: Modifier, onSheet: (FeedItem, String) -> Unit) {
    val pager = rememberPagerState { siblings.size }
    val scope = rememberCoroutineScope()
    val cur = siblings.getOrElse(pager.currentPage) { item }
    val phone = compact
    val shape = if (phone) RoundedCornerShape(0.dp) else RoundedCornerShape(16.dp)
    Column(
        modifier.mark("feed:${item.v.id}").clip(shape).background(Kit.colors.card).then(if (phone) Modifier else Modifier.border(1.dp, Kit.colors.border, shape)),
    ) {
        Strip(cur, now)
        if (siblings.size > 1) {
            HorizontalPager(pager, pageSpacing = 12.dp, verticalAlignment = Alignment.Top) { i -> Body(siblings[i], screen) }
            Siblings(siblings, pager.currentPage) { i -> scope.launch { pager.animateScrollToPage(i) } }
        } else Body(item, screen)
        // What is decided is the platform on screen, not necessarily the one the card stands for in the feed.
        Decide(cur, Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)) { sheet -> onSheet(cur, sheet) }
    }
}

/** OpenPost's line over a post: whose it is, where it goes, in what form, when, and in what state. */
@Composable
private fun Strip(i: FeedItem, now: Long) {
    val net = Nets.of(i.v.network)
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box {
            Avatar(i.project, 38.dp)
            Box(Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp).clip(CircleShape).background(Kit.colors.card).padding(1.5.dp)) { NetBadge(net, 18.dp) }
        }
        Column(Modifier.weight(1f)) {
            Text(i.project, style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(i.v.account?.name?.substringBefore(" (") ?: net.title, formatLabel(i.v.format), timeOf(i.v, now)).filter { it.isNotBlank() }.joinToString(" · "),
                style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        StatusPill(i.v.status)
    }
}

/**
 * The post itself. A vertical video or a story takes the middle of the screen on a dark field; a wall post, a
 * channel message, an article — the platform's own card across the width. A tap opens the post; on a video — the
 * editor of edits, which plays it.
 */
@Composable
private fun Body(i: FeedItem, screen: Dp) {
    val app = LocalApp.current
    val p = i.publication
    if (i.v.tall()) BoxWithConstraints(Modifier.fillMaxWidth().background(Night).padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        val w = min(maxWidth - 24.dp, screen * 0.66f * (9f / 16f))
        NetPreview(i.conn, p, i.v, Modifier.width(w).mark("feed:play:${i.v.id}"), onPlay = { app.go(if (i.v.video != null) editsRoute(i) else pubRoute(i)) })
    } else Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        NetPreview(i.conn, p, i.v, Modifier.fillMaxWidth().mark("feed:open:${i.v.id}").tap(RoundedCornerShape(16.dp), hover = false) { app.go(if (i.v.video != null) editsRoute(i) else pubRoute(i)) })
    }
}

/** The platforms of the publication: which one is on screen, and a tap to another. */
@Composable
private fun Siblings(siblings: List<FeedItem>, current: Int, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        siblings.forEachIndexed { i, s ->
            Box(
                Modifier.mark("feed:sibling:${s.v.id}").clip(CircleShape).border(if (i == current) 2.dp else 0.dp, if (i == current) Op.colors.brand else Color.Transparent, CircleShape)
                    .tap(CircleShape) { onPick(i) }.padding(2.dp),
            ) { NetBadge(s.v.network, 20.dp) }
        }
        Text(tr("{0} из {1} · листайте вбок", current + 1, siblings.size), Modifier.weight(1f), style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** What the person can do with the post on screen now: decide when it waits, else a word on its state; and ✦. */
@Composable
private fun Decide(i: FeedItem, modifier: Modifier, dark: Boolean = false, then: () -> Unit = {}, onSheet: (String) -> Unit) {
    val app = LocalApp.current
    val store = LocalStore.current
    val uri = LocalUriHandler.current
    val v = i.v
    val noteColor = if (dark) Color.White.copy(alpha = 0.75f) else Kit.colors.mutedForeground
    @Composable
    fun note(text: String, m: Modifier) = Text(text, m, style = Type.caption, color = noteColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when (v.status) {
            "pending_review" -> {
                // Edits placed and not sent yet: sending them is the way to the agent, so they stand where «На доработку» does.
                val unsent = rememberLoad(i.conn, v.id, "feed-notes") { store.client.noteCounts(i.conn, v.id) }.value?.unsent ?: 0
                if (unsent > 0) Button(tr("Отправить правки ({0})", unsent), onClick = { onSheet("send") }, variant = ButtonVariant.Outline, size = ButtonSize.Sm, leadingIcon = Lucide.Send, modifier = Modifier.mark("feed:send:${v.id}"))
                else Button(tr("На доработку"), onClick = { onSheet("revise") }, variant = ButtonVariant.Outline, size = ButtonSize.Sm, leadingIcon = Lucide.RotateCcw, modifier = Modifier.mark("feed:revise:${v.id}"))
                Box(Modifier.weight(1f)) {
                    ApproveButton(i.conn, v, Modifier.fillMaxWidth().mark("feed:approve:${v.id}"), ButtonSize.Sm, sendEdits = false) { force ->
                        approve(app, store, i.conn, i.publication, v, { app.go(pubRoute(i, "time")) }, force, then)
                    }
                }
            }
            "published" -> {
                note(tr("Опубликовано {0}", whenText(v.publishedAt)), Modifier.weight(1f))
                v.externalUrl?.let { url -> Button(tr("Открыть"), onClick = { runCatching { uri.openUri(url) } }, variant = ButtonVariant.Outline, size = ButtonSize.Sm, leadingIcon = Lucide.ExternalLink) }
            }
            "failed" -> {
                note(tr("Не вышло: {0}", v.errorReason ?: ""), Modifier.weight(1f))
                Button(tr("Повторить"), onClick = { store.scope.launch { store.client.retryPublish(i.conn, v.id).onSuccess { store.changed(); app.toast(tr("Публикация поставлена снова")) }.onFailure { app.toasts.error(it) } } }, size = ButtonSize.Sm, leadingIcon = Lucide.RefreshCw)
            }
            "approved", "scheduled" -> note(tr("Выйдет {0}", whenText(v.effectiveScheduledAt ?: v.platformScheduledAt)), Modifier.weight(1f))
            "publishing" -> note(tr("Публикуется…"), Modifier.weight(1f))
            "changes_requested" -> note(tr("У агента на доработке. Новая версия придёт на согласование."), Modifier.weight(1f))
            "generating" -> note(tr("Агент готовит вариант"), Modifier.weight(1f))
            "draft" -> note(tr("Черновик агента"), Modifier.weight(1f))
            else -> note(v.status, Modifier.weight(1f))
        }
        MagicKey(v.id) { onSheet("magic") }
    }
}

/** ✦ — the one way to everything else that can be done with this post. */
@Composable
private fun MagicKey(id: String, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).mark("feed:magic:$id").clip(CircleShape).background(Op.colors.brandSoft).tap(CircleShape, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(Lucide.WandSparkles, tr("Что сделать"), size = 19.dp, tint = Op.colors.brandText)
    }
}

/** The filter: what is chosen holds while the person is in the feed; the next way in shows everything again. */
@Composable
private fun FilterSheet(r: Route.Feed, all: List<FeedItem>, onDismiss: () -> Unit) {
    val app = LocalApp.current
    Dialog(onDismiss, tr("Фильтр ленты"), tr("Сбрасывается, когда вы снова открываете ленту"), icon = Lucide.SlidersHorizontal, footer = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(tr("Сбросить"), onClick = { app.go(Route.Feed(r.conn, r.project)) }, variant = ButtonVariant.Outline, modifier = Modifier.weight(1f).mark("filter:reset"))
            Button(tr("Показать: {0}", filterFeed(all, r.st, r.fmt, r.net).size), onClick = onDismiss, modifier = Modifier.weight(1f).mark("filter:done"))
        }
    }) {
        Label(tr("Состояние"))
        ChipRow { statusLabels.forEach { (s, label) -> Chip(label, r.st == s.key, { app.go(r.copy(st = s.key)) }, Modifier.mark("filter:st:${s.key ?: "all"}"), count = filterFeed(all, s.key, r.fmt, r.net).size) } }
        Label(tr("Формат"))
        ChipRow {
            listOf(null to tr("Все"), "post" to tr("Посты"), "video" to tr("Видео"), "story" to tr("Сторис")).forEach { (f, label) ->
                Chip(label, r.fmt == f, { app.go(r.copy(fmt = f)) }, Modifier.mark("filter:fmt:${f ?: "all"}"), count = filterFeed(all, r.st, f, r.net).size)
            }
        }
        val nets = all.map { it.v.network }.distinct()
        if (nets.isNotEmpty()) {
            Label(tr("Площадка"))
            ChipRow {
                Chip(tr("Все"), r.net == null, { app.go(r.copy(net = null)) }, Modifier.mark("filter:net:all"))
                nets.forEach { n -> Chip(Nets.of(n).title, r.net == n, { app.go(r.copy(net = n)) }, Modifier.mark("filter:net:$n"), count = filterFeed(all, r.st, r.fmt, n).size) }
            }
        }
    }
}

/**
 * ✦ «Что сделать с постом»: for a post that waits — the words for the agent right on top, then every action the
 * post has in its state, each leading where it is done.
 */
@Composable
private fun MagicSheet(i: FeedItem, onRevise: () -> Unit, onDecline: () -> Unit, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val store = LocalStore.current
    val clipboard = LocalClipboardManager.current
    val uri = LocalUriHandler.current
    val v = i.v
    val net = Nets.of(v.network)
    val waits = v.status == "pending_review"
    var text by remember(v.id) { mutableStateOf(store.reviseDrafts[v.id].orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    fun leave(to: Route) { onDismiss(); app.go(to) }
    Dialog(onDismiss, tr("Что сделать с постом?"), listOf(net.title, i.project, i.publication.name).filter { it.isNotBlank() }.joinToString(" · "), icon = Lucide.WandSparkles) {
        if (waits) {
            Input(text, { text = it; store.reviseDrafts[v.id] = it }, Modifier.fillMaxWidth().mark("magic:text"), placeholder = tr("Скажите агенту, что изменить"), singleLine = false, minLines = 2)
            ChipRow {
                listOf(tr("Короче"), tr("Другой заголовок"), tr("Меньше рекламы"), tr("Добавить цифры"), tr("Заменить картинку")).forEach { ph ->
                    Chip(ph, false, { text = (if (text.isBlank()) ph else text.trimEnd('.', ' ') + ". " + ph).also { store.reviseDrafts[v.id] = it } })
                }
            }
            Button(tr("Отправить на доработку"), enabled = text.isNotBlank() && !busy, leadingIcon = Lucide.RotateCcw, modifier = Modifier.fillMaxWidth().mark("magic:send"), onClick = {
                busy = true
                store.scope.launch {
                    store.client.requestChanges(i.conn, v.id, text.trim()).onSuccess {
                        store.reviseDrafts.remove(v.id)
                        store.changed()
                        onDismiss()
                        app.toast(tr("Отправлено на доработку"), tr("Агент ответит новой версией"))
                    }.onFailure { app.toasts.error(it); busy = false }
                }
            })
        }
        Panel(flush = true, gap = 0.dp) {
            @Composable
            fun act(key: String, title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, sub: String? = null, run: () -> Unit) {
                Line(title, Modifier.mark("magic:$key"), sub = sub, chevron = true, leading = { Icon(icon, null, size = 20.dp, tint = Op.colors.brandText) }, onClick = run)
                RowLine(inset = 48.dp)
            }
            if (waits) {
                act("approve", tr("Утвердить"), Lucide.Check) { onDismiss(); approve(app, store, i.conn, i.publication, v, { app.go(pubRoute(i, "time")) }) }
                act("revise", tr("На доработку"), Lucide.RotateCcw, tr("С готовыми фразами")) { onRevise() }
                act("decline", tr("Отклонить"), Lucide.X) { onDecline() }
            }
            if (v.video != null) act("edits", tr("Правки по видео"), Lucide.Scissors, tr("Отметить моменты и области")) { leave(editsRoute(i)) }
            else if (v.media.any { it.isImage }) act("marks", tr("Метки на картинке"), Lucide.MapPin, tr("Показать место и написать, что изменить")) { leave(Route.Marks(i.conn, i.publication.projectId, v.publicationId, v.id)) }
            if (v.status in setOf("approved", "scheduled")) act("unapprove", tr("Вернуть на согласование"), Lucide.Undo2) {
                onDismiss()
                store.scope.launch { store.client.revokeApproval(i.conn, v.id).onSuccess { store.changed(); app.toast(tr("Снова на согласовании")) }.onFailure { app.toasts.error(it) } }
            }
            if (v.status !in setOf("published", "publishing", "rejected", "cancelled")) act("time", tr("Время публикации"), Lucide.Clock, timeOf(v, now())) { leave(pubRoute(i, "time")) }
            v.externalUrl?.let { url -> act("external", tr("Открыть на площадке"), Lucide.ExternalLink, url) { onDismiss(); runCatching { uri.openUri(url) } } }
            act("all", tr("Все площадки рядом"), Lucide.Columns2) { leave(pubRoute(i, "preview")) }
            act("add", tr("Добавить площадку"), Lucide.Plus) { leave(pubRoute(i, "add")) }
            act("history", tr("Версии и история"), Lucide.History) { leave(pubRoute(i, "history")) }
            act("open", tr("Открыть публикацию"), Lucide.ChevronRight) { leave(pubRoute(i)) }
            if (store.assistant[i.conn] == true) act("assistant", tr("Спросить ассистента"), Lucide.Sparkles, tr("Ссылка на пост уже скопирована")) {
                clipboard.setText(AnnotatedString(shareLink(pubRoute(i))))
                onDismiss()
                app.openAssistant(i.conn)
            }
            Line(tr("Скопировать ссылку"), Modifier.mark("magic:link"), leading = { Icon(Lucide.Link, null, size = 20.dp, tint = Op.colors.brandText) }, onClick = {
                clipboard.setText(AnnotatedString(shareLink(pubRoute(i))))
                onDismiss()
                app.toast(tr("Ссылка скопирована"))
            })
        }
    }
}

// ───────────────────────────── the stories ─────────────────────────────

/**
 * At the top of a home: what waits for the person, as tall cards one beside another (as Facebook and YouTube show
 * stories). The first card opens the whole feed; a tap on another opens the stories from it.
 */
@Composable
fun StoriesShelf(conn: String?, project: String?) {
    val app = LocalApp.current
    val store = LocalStore.current
    val l = rememberLoad("stories", conn, project) { store.loadFeed(conn, project, listOf("pending_review"), 100) }
    val items = remember(l.value) { storiesOrder(l.value?.items.orEmpty()) }
    val now = remember(l.value) { now() }
    val all = conn == null
    Column(Modifier.fillMaxWidth().mark("stories"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Ждут отсмотра"), style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
            if (items.isNotEmpty()) CountBadge(items.size, color = Op.colors.brand)
            Spacer(Modifier.weight(1f))
            Row(Modifier.mark("stories:feed-link").clip(RoundedCornerShape(8.dp)).tap { app.openFeed(store, conn, project) }.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Лента"), style = Type.caption.copy(fontWeight = FontWeight.SemiBold), color = Op.colors.brandText)
                Icon(Lucide.ChevronRight, null, size = 14.dp, tint = Op.colors.brandText)
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item("feed") { FeedTile { app.openFeed(store, conn, project) } }
            if (l.value != null && items.isEmpty()) item("done") { DoneTile() }
            items(items, key = { it.key }) { i ->
                StoryTile(i, all, now) {
                    store.storyRuns[feedKey(conn, project)] = items
                    app.go(Route.Stories(conn, project, i.conn, i.v.id))
                }
            }
        }
    }
}

private val TileW = 108.dp
private val TileH = 184.dp
private val TileShape = RoundedCornerShape(14.dp)

@Composable
private fun FeedTile(onClick: () -> Unit) {
    Box(
        Modifier.size(TileW, TileH).mark("stories:feed").clip(TileShape).background(Brush.verticalGradient(listOf(Op.colors.brand, Op.colors.brandText))).tap(TileShape, onClick = onClick).padding(10.dp),
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
            Icon(Lucide.GalleryVerticalEnd, null, size = 20.dp, tint = Color.White)
        }
        Column(Modifier.align(Alignment.BottomStart), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(tr("Вся лента"), style = Type.bodyMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
            Text(tr("Как в соцсети"), style = Type.caption, color = Color.White.copy(alpha = 0.85f))
        }
    }
}

@Composable
private fun DoneTile() {
    Box(Modifier.size(TileW, TileH).clip(TileShape).border(1.dp, Kit.colors.border, TileShape).background(Kit.colors.card).padding(10.dp)) {
        Icon(Lucide.Check, null, size = 22.dp, tint = Tone.Success.color())
        Text(tr("Всё отсмотрено"), Modifier.align(Alignment.BottomStart), style = Type.caption.copy(fontWeight = FontWeight.SemiBold), color = Kit.colors.mutedForeground)
    }
}

/** A story's card: its picture or the first words of the text on the platform's colour, the platform, whose, how long it waits. */
@Composable
private fun StoryTile(i: FeedItem, all: Boolean, now: Long, onClick: () -> Unit) {
    val net = Nets.of(i.v.network)
    val poster = i.v.video?.previewUrl ?: i.v.media.firstOrNull { it.isImage }?.url
    Box(Modifier.size(TileW, TileH).mark("story:${i.v.id}").clip(TileShape).background(Brush.verticalGradient(listOf(net.color, net.color.copy(alpha = 0.7f)))).tap(TileShape, onClick = onClick)) {
        if (poster != null) RemoteImage(i.conn, poster, Modifier.fillMaxSize())
        else Text(plainText(i.v.content), Modifier.padding(start = 10.dp, end = 10.dp, top = 48.dp), style = Type.caption.copy(fontWeight = FontWeight.Medium), color = Color.White, maxLines = 6, overflow = TextOverflow.Ellipsis)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent, Color.Black.copy(alpha = 0.72f)))))
        Box(Modifier.padding(8.dp).clip(CircleShape).border(2.dp, Color.White, CircleShape).padding(2.dp)) { NetBadge(net, 26.dp) }
        if (i.v.isVideoLike()) Icon(Lucide.Play, null, Modifier.align(Alignment.TopEnd).padding(10.dp), size = 16.dp, tint = Color.White)
        Column(Modifier.align(Alignment.BottomStart).padding(8.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(if (all) i.project else (i.v.account?.name?.substringBefore(" (") ?: net.title), style = Type.caption.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(formatLabel(i.v.format), timeOf(i.v, now)).filter { it.isNotBlank() }.joinToString(" · "), style = Type.caption, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * The stories on the whole screen: one post that waits at a time, as its platform shows it. A tap on the right
 * part or a swipe to the left — the next one, on the left part or to the right — the one before; the decision is
 * at the bottom, and after it the next story opens by itself.
 */
@Composable
fun StoriesScreen(r: Route.Stories) {
    val app = LocalApp.current
    val store = LocalStore.current
    val safe = safeArea()
    val key = feedKey(r.conn, r.project)
    val l = rememberLoad("stories", r.conn, r.project) { store.loadFeed(r.conn, r.project, listOf("pending_review"), 100) }
    // The run is the shelf's as it was tapped; a link opened from outside makes its own. What is decided stays in
    // its place in the run — leafing back shows it with its new state.
    val fresh = l.value?.items.orEmpty().associateBy { it.key }
    val run = store.storyRuns[key] ?: storiesOrder(l.value?.items.orEmpty()).also { if (l.value != null) store.storyRuns[key] = it }
    var lone by remember(r.vconn, r.variant) { mutableStateOf<FeedItem?>(null) }
    val at = run.indexOfFirst { it.conn == r.vconn && it.v.id == r.variant }
    // A link to a story that is not in the run (decided, or of another scope): it is shown alone.
    LaunchedEffect(r.vconn, r.variant, at, l.value) {
        if (at < 0 && l.value != null && lone == null) store.client.variant(r.vconn, r.variant).onSuccess { v ->
            lone = FeedItem(r.vconn, v, store.project(r.vconn, v.publication?.projectId.orEmpty())?.name ?: v.publication?.name.orEmpty())
        }
    }
    val cur = (run.getOrNull(at) ?: lone)?.let { fresh[it.key] ?: it }
    val stillWaits = cur != null && (fresh[cur.key]?.v?.status ?: if (l.value == null) cur.v.status else "decided") == "pending_review"
    fun go(i: Int) {
        val to = run.getOrNull(i)
        if (to != null) app.go(r.copy(vconn = to.conn, variant = to.v.id, sheet = null))
        else if (i >= run.size) {
            app.back()
            app.toast(tr("Вы посмотрели всё, что ждало"))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Night).mark("stories:screen")) {
        val width = maxWidth
        Column(Modifier.fillMaxSize().padding(top = safe.top + 8.dp, bottom = safe.bottom + 10.dp)) {
            // The run: one bar per story, the ones seen bright.
            if (run.size in 2..40) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                run.forEachIndexed { i, _ -> Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i <= at) 0.95f else 0.3f))) }
            }
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (cur != null) {
                    NetBadge(cur.v.network, 30.dp)
                    Column(Modifier.weight(1f)) {
                        Text(cur.project, style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOf(cur.v.account?.name?.substringBefore(" (") ?: Nets.of(cur.v.network).title, formatLabel(cur.v.format), timeOf(cur.v, now())).filter { it.isNotBlank() }.joinToString(" · "),
                            style = Type.caption, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (at >= 0) Text("${at + 1} / ${run.size}", style = Type.caption, color = Color.White.copy(alpha = 0.75f))
                } else Spacer(Modifier.weight(1f))
                Box(Modifier.size(44.dp).mark("stories:close").clip(CircleShape).tap(CircleShape) { app.back() }, contentAlignment = Alignment.Center) {
                    Icon(Lucide.X, tr("Закрыть"), size = 24.dp, tint = Color.White)
                }
            }
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth().padding(vertical = 10.dp)
                    .pointerInput(at, run.size) {
                        var dx = 0f
                        detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = { if (dx < -72.dp.toPx()) go(at + 1) else if (dx > 72.dp.toPx() && at > 0) go(at - 1) }) { _, d -> dx += d }
                    }
                    .pointerInput(at, run.size, cur?.key) {
                        detectTapGestures { o ->
                            when {
                                o.x < size.width * 0.3f -> if (at > 0) go(at - 1)
                                o.x > size.width * 0.7f -> go(at + 1)
                                cur != null -> app.go(if (cur.v.video != null) editsRoute(cur) else pubRoute(cur))
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                when {
                    cur == null && l.error != null -> Text(l.error.message ?: tr("Не удалось загрузить"), color = Color.White)
                    cur == null -> Text(if (l.value == null) tr("Загрузка…") else tr("Этой истории уже нет"), color = Color.White.copy(alpha = 0.75f))
                    cur.v.tall() -> NetPreview(cur.conn, cur.publication, cur.v, Modifier.width(min(width - 24.dp, maxHeight * (9f / 16f))).mark("stories:post:${cur.v.id}"))
                    else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        NetPreview(cur.conn, cur.publication, cur.v, Modifier.width(min(width - 24.dp, 520.dp)).mark("stories:post:${cur.v.id}"))
                    }
                }
            }
            if (cur != null) {
                if (stillWaits) Decide(cur, Modifier.padding(horizontal = 12.dp), dark = true, then = { go(at + 1) }) { sheet -> app.go(r.copy(sheet = sheet)) }
                else Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Решение уже принято"), Modifier.weight(1f), style = Type.caption, color = Color.White.copy(alpha = 0.75f))
                    Button(tr("Дальше"), onClick = { go(at + 1) }, size = ButtonSize.Sm, modifier = Modifier.mark("stories:next"))
                    MagicKey(cur.v.id) { app.go(r.copy(sheet = "magic")) }
                }
            }
        }
    }
    if (cur != null) {
        val close = { app.go(r.copy(sheet = null)) }
        when (r.sheet) {
            "magic" -> MagicSheet(cur, onRevise = { app.go(r.copy(sheet = "revise")) }, onDecline = { app.go(r.copy(sheet = "decline")) }, onDismiss = close)
            "revise" -> if (stillWaits) ReviseDialog(cur.conn, cur.publication, cur.v, close)
            "send" -> SendEdits(cur, close)
            "decline" -> if (stillWaits) DeclineDialog(cur.conn, cur.publication, cur.v, close)
        }
    }
}
