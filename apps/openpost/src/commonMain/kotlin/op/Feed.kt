package op

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import op.ui.kit.parseIsoMs
import openpost.data.Publication
import openpost.data.Variant
import openpost.data.feedVariants

/**
 * «Лента»: every variant of one project, or of every project of every connection, drawn the way its platform
 * shows it. Here is what is not drawing: what is loaded, how it is filtered, and the order it comes in.
 */
data class FeedItem(val conn: String, val v: Variant, val project: String) {
    /** Unique across connections: two servers may hand out the same id. */
    val key: String get() = "$conn:${v.id}"
    val pubKey: String get() = "$conn:${v.publicationId}"
    val projectKey: String get() = "$conn:${v.publication?.projectId.orEmpty()}"

    /** What a platform's mockup needs of the publication: the variant names it, its project and its name. */
    val publication: Publication
        get() = Publication(id = v.publicationId, projectId = v.publication?.projectId.orEmpty(), name = v.publication?.name.orEmpty())
}

/**
 * The status filter of the feed, with the statuses it takes. [null] key — everything that is or will be a post:
 * rejected and cancelled variants never go out and are not shown.
 */
enum class FeedStatus(val key: String?, val statuses: List<String>) {
    All(null, listOf("pending_review", "changes_requested", "generating", "draft", "approved", "publishing", "scheduled", "published", "failed")),
    Waiting("wait", listOf("pending_review")),
    Work("work", listOf("changes_requested", "generating", "draft")),
    Planned("plan", listOf("approved", "publishing", "scheduled")),
    Out("out", listOf("published")),
    Failed("fail", listOf("failed"));

    companion object {
        fun of(key: String?): FeedStatus = entries.firstOrNull { it.key == key } ?: All
    }
}

fun Variant.isVideoLike(): Boolean = video != null || format == "short" || format == "video" || format == "video_note"

/** The format filter: null | post | video | story. */
fun feedFormatMatches(v: Variant, f: String?): Boolean = when (f) {
    "post" -> !v.isVideoLike() && v.format != "story"
    "video" -> v.isVideoLike()
    "story" -> v.format == "story"
    else -> true
}

/**
 * The feed as a person filtered it: status, format and platform. Each visit starts with none of them. [was] — the
 * status each post had when this visit first showed it: a post decided here stays under the filter it was found by
 * (with its new state), it does not vanish from under the finger.
 */
fun filterFeed(items: List<FeedItem>, st: String?, fmt: String?, net: String?, was: Map<String, String> = emptyMap()): List<FeedItem> {
    val statuses = FeedStatus.of(st).statuses.toSet()
    return items.filter { (it.v.status in statuses || was[it.key] in statuses) && feedFormatMatches(it.v, fmt) && (net == null || it.v.network == net) }
}

/**
 * The order of the feed. Four queues, each in its own sense of urgency:
 * - waits for the person (`pending_review`): what has waited longest first; a failed post goes along with them;
 * - goes out soon (approved, queued): the nearest time first;
 * - out (published): the latest first;
 * - with the agent (being made or remade): the newest first.
 * They are dealt in turns — three of what waits, two of what goes out soon, two of what is out, one of what is
 * with the agent — and then spread: the platforms of one publication do not stand side by side, and one project
 * does not fill the screen while another has something to show.
 */
fun rankFeed(items: List<FeedItem>): List<FeedItem> {
    fun ms(iso: String?) = iso?.let(::parseIsoMs)
    val waiting = items.filter { it.v.status == "pending_review" || it.v.status == "failed" }
        .sortedWith(compareBy<FeedItem> { if (it.v.status == "failed") 0 else 1 }.thenBy { ms(it.v.waitingSince) ?: Long.MAX_VALUE }.thenByDescending { it.v.id })
    val soon = items.filter { it.v.status in setOf("approved", "publishing", "scheduled") }
        .sortedWith(compareBy<FeedItem> { ms(it.v.effectiveScheduledAt ?: it.v.platformScheduledAt ?: it.v.scheduledAt) ?: Long.MAX_VALUE }.thenBy { it.v.id })
    val out = items.filter { it.v.status == "published" }
        .sortedWith(compareByDescending<FeedItem> { ms(it.v.publishedAt) ?: 0L }.thenByDescending { it.v.id })
    val work = items.filter { it.v.status in setOf("changes_requested", "generating", "draft") }.sortedByDescending { it.v.id }
    val known = (waiting + soon + out + work).map { it.key }.toSet()
    val rest = items.filter { it.key !in known }.sortedByDescending { it.v.id }
    val queues = listOf(ArrayDeque(waiting), ArrayDeque(soon), ArrayDeque(out), ArrayDeque(work), ArrayDeque(rest))
    // One turn of the dealer: the index of a queue per place.
    val turn = intArrayOf(0, 1, 0, 2, 0, 1, 3, 2, 4)
    val dealt = ArrayList<FeedItem>(items.size)
    while (queues.any { it.isNotEmpty() }) for (q in turn) queues[q].removeFirstOrNull()?.let(dealt::add)
    return spread(dealt)
}

/**
 * Keeps the order, but takes a later item ahead when the next one would stand within [gap] places of another
 * platform of its publication, or right after an item of its own project while another project waits. Looks
 * [ahead] items forward and asks for less room ([gap] down to 1) before giving up. When one publication has more
 * platforms left than everything else, its next one goes as soon as it may — else they would end up side by side.
 */
fun spread(items: List<FeedItem>, gap: Int = 3, ahead: Int = 8): List<FeedItem> {
    val left = items.toMutableList()
    val out = ArrayList<FeedItem>(items.size)
    val count = items.groupingBy { it.pubKey }.eachCount().toMutableMap()
    fun fits(x: FeedItem, room: Int, project: Boolean): Boolean {
        if (out.takeLast(room).any { it.pubKey == x.pubKey }) return false
        if (project && out.isNotEmpty() && out.last().projectKey == x.projectKey) return false
        return true
    }
    while (left.isNotEmpty()) {
        val (big, n) = count.maxBy { it.value }
        val crowded = n > left.size - n && out.lastOrNull()?.pubKey != big
        val window = left.take(ahead)
        val many = left.asSequence().map { it.projectKey }.distinct().take(2).count() > 1
        val pick = (if (crowded) left.first { it.pubKey == big } else null)
            ?: (gap downTo 1).firstNotNullOfOrNull { room -> window.firstOrNull { fits(it, room, many) } ?: window.firstOrNull { fits(it, room, false) } }
            ?: window.first()
        left.remove(pick)
        out += pick
        count[pick.pubKey] = (count[pick.pubKey] ?: 1) - 1
        if (count[pick.pubKey] == 0) count.remove(pick.pubKey)
    }
    return out
}

/** The other platforms of the item's publication, in the feed's order, the item itself first. */
fun siblingsOf(item: FeedItem, all: List<FeedItem>): List<FeedItem> =
    listOf(item) + all.filter { it.pubKey == item.pubKey && it.key != item.key }

/** What waits for the person, as the stories show it: the longest-waiting first, projects in turns. */
fun storiesOrder(items: List<FeedItem>): List<FeedItem> =
    spread(items.filter { it.v.status == "pending_review" }.sortedWith(compareBy<FeedItem> { it.v.waitingSince?.let(::parseIsoMs) ?: Long.MAX_VALUE }.thenBy { it.v.id }), gap = 2)

/**
 * What came of loading: the items, the connections that did not answer (the feed shows the rest), and whether
 * some server gave as many as was asked — then there may be more.
 */
data class FeedLoad(val items: List<FeedItem>, val failed: Map<String, String> = emptyMap(), val more: Boolean = false)

/** The key of a feed's scope: one project of a connection, or every one. */
fun feedKey(conn: String?, project: String?): String = if (conn != null && project != null) "$conn/$project" else "all"

/** The key of the run of stories [r] leafs through in [OpStore.storyRuns]: whichever of them is on screen. */
fun storyRunKey(r: Route.Stories): String = listOf(r.src, feedKey(r.conn, r.project), r.st, r.fmt, r.net).joinToString("|") { it.orEmpty() }

/**
 * The run made anew — for a link, or on the way back from an editor: the feed in its order under the link's filters,
 * or what waits. The post the link names has its place there even when the filter would not show it (decided since,
 * or another platform of a card that was turned).
 */
fun makeRun(r: Route.Stories, items: List<FeedItem>): List<FeedItem> {
    if (r.src != "feed") return storiesOrder(items)
    val ranked = rankFeed(items)
    val shown = filterFeed(ranked, r.st, r.fmt, r.net).map { it.key }.toSet()
    return ranked.filter { it.key in shown || (it.conn == r.vconn && it.v.id == r.variant) }
}

/**
 * What is leafed through on the whole screen after a tap in the feed: the feed as it is on screen. [card] is where
 * the person tapped, [picked] — the platform it was turned to: that one takes the card's place, and the two swap
 * when it has a place of its own further down.
 */
fun watchRun(shown: List<FeedItem>, card: FeedItem, picked: FeedItem): List<FeedItem> =
    shown.map { if (it.key == card.key) picked else if (it.key == picked.key) card else it }

/** A signed link that opens for another minute at least; one without a term is taken as it is. */
fun linkHolds(expiresAt: String?, now: Long): Boolean = (expiresAt?.let(::parseIsoMs) ?: return true) - now > 60_000

/** «0:07», «1:23», «1:02:03». */
fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    fun two(n: Long) = n.toString().padStart(2, '0')
    return if (s >= 3600) "${s / 3600}:${two(s / 60 % 60)}:${two(s % 60)}" else "${s / 60}:${two(s % 60)}"
}

/** What [OpStore.feeds] keeps of a feed between visits to its posts. */
class FeedMemory {
    var order: List<String> = emptyList()
    /** Each post's status when this visit first showed it. */
    val was: MutableMap<String, String> = mutableMapOf()
    var load: FeedLoad? = null
    var first: Int = 0
    var offset: Int = 0
}

/**
 * The feed keeps its order while the person is in it — a decision or a new version does not move a post from
 * under the finger: what was there stays where it was (with what is new about it), what came since goes on top.
 */
fun keepOrder(previous: List<String>, ranked: List<FeedItem>): List<FeedItem> {
    if (previous.isEmpty()) return ranked
    val byKey = ranked.associateBy { it.key }
    val old = previous.toSet()
    return ranked.filter { it.key !in old } + previous.mapNotNull { byKey[it] }
}

/**
 * Loads the feed: [conn] and [project] null — every signed-in connection, every project it may see (one query
 * per server); else that one project. Fails only when no connection answered.
 */
suspend fun OpStore.loadFeed(conn: String?, project: String?, statuses: List<String>, limit: Int): Result<FeedLoad> = coroutineScope {
    val conns = if (conn != null) listOf(conn) else session.connections.value.filter { it.signedIn }.map { it.id }
    val answers = conns.map { c -> async { c to client.feedVariants(c, project, statuses, limit) } }.awaitAll()
    val items = answers.flatMap { (c, r) ->
        r.getOrNull()?.items.orEmpty().map { v -> FeedItem(c, v, this@loadFeed.project(c, v.publication?.projectId.orEmpty())?.name ?: v.publication?.name.orEmpty()) }
    }
    val failed = answers.mapNotNull { (c, r) -> r.exceptionOrNull()?.let { c to (it.message ?: "error") } }.toMap()
    if (items.isEmpty() && failed.isNotEmpty() && failed.size == conns.size) Result.failure(answers.first { it.second.isFailure }.second.exceptionOrNull()!!)
    else Result.success(FeedLoad(items, failed, answers.any { (_, r) -> (r.getOrNull()?.items?.size ?: 0) >= limit }))
}

/**
 * The last place as a new start sees it: a feed, and a video opened from it, without its filters and sheets — every
 * new visit shows everything. A trip to an editor and back keeps them (that restore does not come through here).
 */
fun AppState.Saved.afresh(): AppState.Saved {
    val to = when (val r = parseRoute(route, Route.Projects())) {
        is Route.Feed -> Route.Feed(r.conn, r.project)
        is Route.Stories -> r.copy(sheet = null, st = null, fmt = null, net = null)
        else -> return this
    }
    return copy(route = to.path())
}
