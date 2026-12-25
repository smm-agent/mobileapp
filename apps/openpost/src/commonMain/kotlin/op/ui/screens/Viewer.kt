package op.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Scissors
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.Volume2
import com.composables.icons.lucide.VolumeX
import com.composables.icons.lucide.X
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonSize
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Spinner
import cx.m42.superizer.kit.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import op.FeedItem
import op.FeedStatus
import op.LocalApp
import op.LocalStore
import op.Route
import op.clock
import op.i18n.tr
import op.linkHolds
import op.loadFeed
import op.makeRun
import op.mark
import op.media.PlayerController
import op.media.VideoSurface
import op.media.drawsOverVideo
import op.media.rememberLinkSharer
import op.rememberLoad
import op.safeArea
import op.storyRunKey
import op.theme.Type
import op.ui.kit.Nets
import op.ui.kit.RemoteImage
import op.ui.kit.formatLabel
import op.ui.kit.tap
import op.ui.parts.NetBadge
import op.ui.parts.plainText
import openpost.data.PlayLink
import openpost.data.variant

/*
 * Posts on the whole screen, one at a time, as X and TikTok show videos: a tap on a story or on a video of the feed
 * lands here, the video plays at once, a swipe up brings the next one. The person watches and decides; the editor
 * of edits is a button of its own.
 */

private val Soft = Color.White.copy(alpha = 0.75f)
private val TopBar = 52.dp

/**
 * What is leafed through is what the shelf or the feed ([Route.Stories.src]) showed when it was tapped; a link opened
 * from outside makes its own. What is decided stays in its place — going back shows it with its new state.
 */
@Composable
fun StoriesScreen(r: Route.Stories) {
    val app = LocalApp.current
    val store = LocalStore.current
    val feed = r.src == "feed"
    val loadStatus = if (feed) FeedStatus.of(r.st).loadStatus else FeedStatus.Waiting
    val l = rememberLoad("stories", r.src, r.conn, r.project, loadStatus) {
        store.loadFeed(r.conn, r.project, loadStatus.statuses, if (feed) PAGE else 100)
    }
    val key = storyRunKey(r)
    val run = store.storyRuns[key]
        ?: makeRun(r, l.value?.items.orEmpty()).also { if (l.value != null) store.storyRuns[key] = it }
    val inRun = run.any { it.conn == r.vconn && it.v.id == r.variant }
    val fresh = remember(l.value) { l.value?.items.orEmpty().associateBy { it.key } }
    val currentKey = "${r.vconn}:${r.variant}"
    // A linked post can be outside the loaded page, including after it leaves the inbox on approval.
    var outsidePage by remember(currentKey) { mutableStateOf<FeedItem?>(null) }
    LaunchedEffect(r.vconn, r.variant, inRun, l.value) {
        if (l.value != null && (!inRun || (feed && currentKey !in fresh))) store.client.variant(r.vconn, r.variant).onSuccess { v ->
            outsidePage = FeedItem(r.vconn, v, store.project(r.vconn, v.publication?.projectId.orEmpty())?.name ?: v.publication?.name.orEmpty())
        }
    }
    val pages = if (inRun) run else listOfNotNull(outsidePage)
    val updates = remember(fresh, outsidePage) {
        outsidePage?.takeIf { feed && it.key !in fresh }?.let { fresh + (it.key to it) } ?: fresh
    }
    Box(Modifier.fillMaxSize().background(Color.Black).mark("stories:screen")) {
        if (pages.isEmpty()) {
            Text(
                l.error?.let { it.message ?: tr("Не удалось загрузить") } ?: if (l.value == null) tr("Загрузка…") else tr("Этой истории уже нет"),
                Modifier.align(Alignment.Center).padding(24.dp), color = Soft,
            )
            ViewerTop(null, sound = null, onSound = {}, onClose = { app.back() })
        } else key(inRun, if (inRun) "" else r.variant) {
            Pages(r, pages, updates, loaded = l.value != null)
        }
    }
}

@Composable
private fun Pages(r: Route.Stories, pages: List<FeedItem>, fresh: Map<String, FeedItem>, loaded: Boolean) {
    val app = LocalApp.current
    val store = LocalStore.current
    val scope = rememberCoroutineScope()
    val route by rememberUpdatedState(r)
    val at = pages.indexOfFirst { it.conn == r.vconn && it.v.id == r.variant }.coerceAtLeast(0)
    val pager = rememberPagerState(at) { pages.size }
    // The link names the story on screen: a swipe that came to rest moves it, a link that came from outside moves the pages.
    LaunchedEffect(pager, pages) {
        snapshotFlow { pager.settledPage }.collect { i ->
            val to = pages.getOrNull(i) ?: return@collect
            if (to.conn != route.vconn || to.v.id != route.variant) app.go(route.copy(vconn = to.conn, variant = to.v.id, sheet = null))
        }
    }
    LaunchedEffect(at) { if (at != pager.settledPage && !pager.isScrollInProgress) pager.scrollToPage(at) }

    // Links live an hour: going back a page doesn't ask for them again.
    val links = remember { mutableMapOf<String, PlayLink>() }
    val players = remember { mutableMapOf<String, PlayerController>() }
    val cur = pages[pager.currentPage.coerceIn(pages.indices)].let { fresh[it.key] ?: it }
    // The post stopped by the person, as against waiting for its turn; the next page starts anew.
    var stoppedAt by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pager.currentPage) { stoppedAt = null }
    val stopped = stoppedAt == cur.key

    fun move(by: Int) {
        val to = pager.currentPage + by
        if (to in pages.indices) scope.launch { pager.animateScrollToPage(to) }
        else if (by > 0 && r.src != "feed") {
            app.back()
            app.toast(tr("Вы посмотрели всё, что ждало"))
        }
    }
    // Asked of the pager at the moment of the tap: the pages keep this function while the run is leafed through.
    fun toggle() {
        val key = pages.getOrNull(pager.currentPage)?.key ?: return
        val player = players[key] ?: return
        // The system may have stopped it (a call, another app): then the first tap plays.
        if (player.playing.value) stoppedAt = key else { stoppedAt = null; player.play() }
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(r.sheet) { if (r.sheet == null) runCatching { focus.requestFocus() } }
    Box(
        Modifier.fillMaxSize().focusRequester(focus).onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
            when (e.key) {
                Key.DirectionDown, Key.PageDown -> move(1)
                Key.DirectionUp, Key.PageUp -> move(-1)
                Key.Spacebar -> toggle()
                Key.M -> store.muted = !store.muted
                Key.Escape -> app.back()
                else -> return@onKeyEvent false
            }
            true
        }.focusable(),
    ) {
        // One page either side is there already: its link is signed and its video loading while this one plays.
        // A short slow swipe is enough, as in the social apps: the usual half of the screen springs back too often.
        VerticalPager(
            pager, Modifier.fillMaxSize().mark("stories:pager"), beyondViewportPageCount = 1,
            flingBehavior = PagerDefaults.flingBehavior(pager, snapPositionalThreshold = 0.15f), key = { pages[it].key },
        ) { n ->
            val item = pages[n].let { fresh[it.key] ?: it }
            val current = n == pager.currentPage
            // The shelf's run holds only what waits: one that is no longer among them is decided.
            val decided = r.src != "feed" && (if (loaded) item.key !in fresh else item.v.status != "pending_review")
            StoryPage(
                item, current, play = current && !stopped && r.sheet == null, covered = !current || r.sheet != null, stopped = current && stopped, links = links,
                player = remember(item.key) { PlayerController() }.also { players[item.key] = it }, onToggle = ::toggle,
            ) {
                if (decided) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Решение уже принято"), Modifier.weight(1f), style = Type.caption, color = Soft)
                    Button(tr("Дальше"), onClick = { move(1) }, size = ButtonSize.Sm, modifier = Modifier.mark("stories:next"))
                    MagicKey(item.v.id) { app.go(r.copy(vconn = item.conn, variant = item.v.id, sheet = "magic")) }
                } else Decide(item, Modifier, dark = true, then = { move(1) }) { sheet -> app.go(r.copy(vconn = item.conn, variant = item.v.id, sheet = sheet)) }
            }
        }
        ViewerTop(
            if (pages.size > 1) "${pager.currentPage + 1} / ${pages.size}" else null,
            sound = if (cur.v.video != null) !store.muted else null, onSound = { store.muted = !store.muted }, onClose = { app.back() },
            shareUrl = shareLink(store, Route.Pub(cur.conn, cur.publication.projectId, cur.v.publicationId, cur.v.id)),
            shareTitle = cur.publication.name,
        )
    }

    val waits = cur.v.status == "pending_review" && (r.src == "feed" || !loaded || cur.key in fresh)
    val close = { app.go(r.copy(sheet = null)) }
    when (r.sheet) {
        "magic" -> MagicSheet(cur, onRevise = { app.go(r.copy(sheet = "revise")) }, onDecline = { app.go(r.copy(sheet = "decline")) }, onDismiss = close)
        "revise" -> if (waits) ReviseDialog(cur.conn, cur.publication, cur.v, close)
        "send" -> SendEdits(cur, close)
        "decline" -> if (waits) DeclineDialog(cur.conn, cur.publication, cur.v, close)
    }
}

/** Over every page and still while they move: the way out, the place in the run, the sound ([sound] null — nothing to hear). */
@Composable
private fun ViewerTop(
    place: String?,
    sound: Boolean?,
    onSound: () -> Unit,
    onClose: () -> Unit,
    shareUrl: String? = null,
    shareTitle: String? = null,
) {
    val safe = safeArea()
    val app = LocalApp.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    Row(
        Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent))).padding(top = safe.top).height(TopBar).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).mark("stories:close").tap(CircleShape, hover = false, onClick = onClose), contentAlignment = Alignment.Center) { Icon(Lucide.X, tr("Закрыть"), size = 24.dp, tint = Color.White) }
        Spacer(Modifier.weight(1f))
        if (place != null) Text(place, Modifier.mark("stories:place").padding(horizontal = 6.dp), style = Type.caption.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
        if (shareUrl != null) Box(Modifier.size(44.dp).mark("stories:share").tap(CircleShape, hover = false) { share(shareUrl, shareTitle) }, contentAlignment = Alignment.Center) {
            Icon(Lucide.Share2, tr("Поделиться"), size = 20.dp, tint = Color.White)
        }
        if (sound != null) Box(Modifier.size(44.dp).mark("stories:sound").tap(CircleShape, hover = false, onClick = onSound), contentAlignment = Alignment.Center) {
            Icon(if (sound) Lucide.Volume2 else Lucide.VolumeX, if (sound) tr("Выключить звук") else tr("Включить звук"), size = 22.dp, tint = Color.White)
        }
    }
}

/**
 * One post. A video takes the whole page with everything else over it (where the platform lets the app draw over a
 * video; in a browser it stands between the bars); a text or a picture is shown as its platform shows it.
 */
@Composable
private fun StoryPage(
    i: FeedItem,
    current: Boolean,
    play: Boolean,
    covered: Boolean,
    stopped: Boolean,
    links: MutableMap<String, PlayLink>,
    player: PlayerController,
    onToggle: () -> Unit,
    decide: @Composable () -> Unit,
) {
    val safe = safeArea()
    val video = i.v.video
    Box(Modifier.fillMaxSize().background(if (video != null) Color.Black else Night), contentAlignment = Alignment.BottomCenter) {
        @Composable
        fun panel(modifier: Modifier) = Column(
            modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = safe.bottom + 10.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                About(i)
                if (video != null) Transport(player, onToggle)
                decide()
            }
        }
        when {
            video != null && drawsOverVideo -> {
                StoryVideo(i, current, play, covered, stopped, links, player, onToggle, Modifier.fillMaxSize())
                panel(Modifier.background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.8f)))).padding(top = 48.dp))
            }
            else -> Column(Modifier.fillMaxSize().padding(top = safe.top + TopBar)) {
                if (video != null) StoryVideo(i, current, play, covered, stopped, links, player, onToggle, Modifier.weight(1f).fillMaxWidth())
                else BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val wide = maxWidth - 24.dp
                    if (i.v.tall()) NetPreview(i.conn, i.publication, i.v, Modifier.width(min(wide, maxHeight * (9f / 16f))).mark("stories:post:${i.v.id}"))
                    // A long text scrolls in itself; at its end the swipe goes on to the next post.
                    else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        NetPreview(i.conn, i.publication, i.v, Modifier.width(min(wide, 520.dp)).mark("stories:post:${i.v.id}"))
                    }
                }
                panel(Modifier.padding(top = 10.dp))
            }
        }
    }
}

/** Whose post it is and where it goes; for a video — its words, two lines until tapped, and the way to mark edits. */
@Composable
private fun About(i: FeedItem) {
    val app = LocalApp.current
    var open by remember(i.key) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        NetBadge(i.v.network, 34.dp)
        Column(Modifier.weight(1f)) {
            Text(i.project, style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(i.v.account?.name?.substringBefore(" (") ?: Nets.of(i.v.network).title, formatLabel(i.v.format), timeOf(i.v, now())).filter { it.isNotBlank() }.joinToString(" · "),
                style = Type.caption, color = Soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (i.v.video != null) Row(
            Modifier.mark("stories:edits").clip(CircleShape).background(Color.White.copy(alpha = 0.18f)).tap(CircleShape, hover = false) { app.go(editsRoute(i)) }.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Lucide.Scissors, null, size = 15.dp, tint = Color.White)
            Text(tr("Правки"), style = Type.caption.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
        }
    }
    val words = remember(i.v) { listOfNotNull(i.v.currentRevision?.title, plainText(i.v.content)).filter { it.isNotBlank() }.distinct().joinToString("\n") }
    if (i.v.video != null && words.isNotEmpty()) Text(
        words, Modifier.fillMaxWidth().mark("stories:text").pointerInput(i.key) { detectTapGestures { open = !open } },
        style = Type.bodyMedium, color = Color.White, maxLines = if (open) 12 else 2, overflow = TextOverflow.Ellipsis,
    )
}

/** Play or pause, the line of the video — a tap or a drag along it seeks — and the time. */
@Composable
private fun Transport(player: PlayerController, onToggle: () -> Unit) {
    val playing by player.playing.collectAsState()
    val position by player.positionMs.collectAsState()
    val duration by player.durationMs.collectAsState()
    var drag by remember { mutableStateOf<Float?>(null) }
    fun seek(to: Float) = player.seekTo((to.coerceIn(0f, 1f) * player.durationMs.value).toLong())
    val done = drag ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(32.dp).mark("stories:play").tap(CircleShape, hover = false, onClick = onToggle), contentAlignment = Alignment.Center) {
            Icon(if (playing) Lucide.Pause else Lucide.Play, if (playing) tr("Пауза") else tr("Играть"), size = 20.dp, tint = Color.White)
        }
        Box(
            Modifier.weight(1f).height(32.dp).mark("stories:seek")
                .pointerInput(player) { detectTapGestures { seek(it.x / size.width) } }
                .pointerInput(player) {
                    detectHorizontalDragGestures(
                        onDragStart = { drag = (it.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = { drag?.let(::seek); drag = null },
                        onDragCancel = { drag = null },
                    ) { change, _ -> change.consume(); drag = (change.position.x / size.width).coerceIn(0f, 1f) }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val line = if (drag != null) 6.dp else 3.dp
            Box(Modifier.fillMaxWidth().height(line).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)))
            Box(Modifier.fillMaxWidth(done).height(line).clip(CircleShape).background(Color.White))
        }
        Text("${clock(drag?.let { (it * duration).toLong() } ?: position)} / ${clock(duration)}", Modifier.mark("stories:time"), style = Type.caption, color = Color.White)
    }
}

/**
 * The video of a page: the poster until there is a moving picture, never a black screen; the link asked for as soon
 * as the page is one swipe away, and asked for again when its time is over.
 */
@Composable
private fun StoryVideo(
    i: FeedItem,
    current: Boolean,
    play: Boolean,
    covered: Boolean,
    stopped: Boolean,
    links: MutableMap<String, PlayLink>,
    player: PlayerController,
    onToggle: () -> Unit,
    modifier: Modifier,
) {
    val store = LocalStore.current
    val media = i.v.video ?: return
    val name = "${i.conn}:${media.id}"
    var link by remember(name) { mutableStateOf(links[name]?.takeIf { linkHolds(it.expiresAt, now()) }) }
    var refused by remember(name) { mutableStateOf(false) }
    var attempt by remember(name) { mutableIntStateOf(0) }
    val ready by player.ready.collectAsState()
    val playing by player.playing.collectAsState()
    val position by player.positionMs.collectAsState()
    val error by player.error.collectAsState()

    LaunchedEffect(name, attempt, current) {
        if (link?.let { linkHolds(it.expiresAt, now()) } == true) return@LaunchedEffect
        store.client.playUrl(i.conn, media.id).onSuccess { links[name] = it; link = it; refused = false }.onFailure { refused = true }
    }
    // The player stumbled: most often the link has run out while the page was open. Once by itself, then by hand.
    var again by remember(name) { mutableStateOf(true) }
    LaunchedEffect(error) {
        if (error == null || !again) return@LaunchedEffect
        again = false
        links.remove(name)
        link = null
        attempt++
    }
    LaunchedEffect(playing) { if (playing) again = true }

    LaunchedEffect(play, link?.url, ready) { if (play && link != null) player.play() else player.pause() }
    // Left behind: the next time it starts from the beginning.
    LaunchedEffect(current) {
        if (!current && player.positionMs.value > 0) {
            delay(400)
            player.seekTo(0)
        }
    }
    LaunchedEffect(store.muted) { player.setMuted(store.muted) }
    // A browser may refuse the sound: the switch shows it.
    LaunchedEffect(player, current) { if (current) player.muted.collect { if (it && !store.muted) store.muted = true } }

    val moving = ready && (playing || position > 0)
    val broken = refused || (error != null && !again && link != null)
    val tapped by rememberUpdatedState(onToggle)
    Box(modifier.mark("stories:video:${i.v.id}").pointerInput(Unit) { detectTapGestures { tapped() } }, contentAlignment = Alignment.Center) {
        // In a browser the element lies over the canvas: it is put on the page only when it has a picture to show.
        VideoSurface(link?.url, player, Modifier.fillMaxSize(), covered = covered || (!drawsOverVideo && (!ready || broken)), story = true)
        if (!moving) RemoteImage(i.conn, media.previewUrl, Modifier.fillMaxSize(), ContentScale.Fit)
        if (broken) Column(Modifier.clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("Не получилось открыть видео"), color = Color.White)
            Button(tr("Повторить"), onClick = { again = true; refused = false; links.remove(name); link = null; attempt++ }, variant = ButtonVariant.Outline, size = ButtonSize.Sm, modifier = Modifier.mark("stories:retry"))
        }
        else if (stopped && ready) Box(Modifier.size(72.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) { Icon(Lucide.Play, null, size = 34.dp, tint = Color.White) }
        else if (current && !moving && !stopped) Waiting()
    }
}

/** Only when it takes a while: a video that starts at once shows no wheel. */
@Composable
private fun Waiting() {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(700)
        slow = true
    }
    if (slow) Box(Modifier.mark("stories:waiting").size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) { Spinner(size = 26.dp, color = Color.White) }
}
