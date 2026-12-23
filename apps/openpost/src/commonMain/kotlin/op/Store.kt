package op

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import openpost.contract.OpConnection
import openpost.data.OpClient
import openpost.data.Notification
import openpost.data.Project
import openpost.data.live
import openpost.data.notifications
import openpost.data.openQuestions

/**
 * What the screens share: the connections, each one's projects with their counters, and a [version] every
 * screen's load reads — a mutation, a live event or a pull to refresh bumps it and whatever is on screen reloads.
 */
class OpStore(
    val client: OpClient,
    val scope: CoroutineScope,
    /** A debug build: the connect screen offers the local dev server. */
    val debug: Boolean = false,
) {
    val session get() = client.session

    /** conn → its projects, as last loaded. */
    val projects = mutableStateMapOf<String, List<Project>>()

    /** conn → why its projects could not be loaded. */
    val errors = mutableStateMapOf<String, String>()

    /** Unread notifications of every connection: the bell's count. */
    var unread by mutableIntStateOf(0)

    /** Open questions of the agents across every connection. */
    var questions by mutableIntStateOf(0)

    var version by mutableIntStateOf(0)
        private set

    var loadedOnce by mutableStateOf(false)
        private set

    /** A pull to refresh is in flight: the indicator stays until what was asked for has arrived. */
    var pulling by mutableStateOf(false)
        private set

    /** The screens' loads running right now ([rememberLoad]). */
    var loads by mutableIntStateOf(0)

    fun connection(id: String): OpConnection? = session.connections.value.firstOrNull { it.id == id }

    fun project(conn: String, id: String): Project? = projects[conn]?.firstOrNull { it.id == id }

    /** Where a fresh start goes: the first project of the first connection that has one. */
    fun firstProject(): Pair<String, String>? =
        session.connections.value.firstNotNullOfOrNull { c -> projects[c.id]?.firstOrNull()?.let { c.id to it.id } }

    /** conn → the server has the assistant on (its `/about`); absent until asked, and then the entry points show. */
    val assistant = mutableStateMapOf<String, Boolean>()

    /** Asks [conn]'s server whether it has the assistant. An unreachable server is not an answer: nothing changes. */
    fun refreshAssistant(conn: String) {
        val server = client.serverOf(conn) ?: return
        scope.launch { session.about(server).onSuccess { assistant[conn] = it.assistant } }
    }

    /**
     * «Лента» of a scope ([feedKey]) as the person left it: the order, what was loaded, where it was scrolled. It
     * outlives a trip into a post and back; a new way into the feed ([openFeed]) starts it afresh.
     */
    val feeds = mutableMapOf<String, FeedMemory>()

    /** The stories as the shelf or the feed showed them when one was tapped ([storyRunKey]): leafing goes through the same ones, in that order. */
    val storyRuns = mutableMapOf<String, List<FeedItem>>()

    /** The videos on the whole screen play without sound: chosen on one, it holds for the next until the app is closed. */
    var muted by mutableStateOf(false)

    /** This visit, to be taken up by the store of the next instance ([resume]). */
    fun visit() = Visit(feeds, storyRuns, muted)

    fun resume(visit: Visit) {
        feeds.putAll(visit.feeds)
        storyRuns.putAll(visit.storyRuns)
        muted = visit.muted
    }

    /**
     * What the feed and the stories remember of a visit. An editor is an app of its own, and coming back from it makes
     * this one anew: the place in the feed and the run of videos must be the ones the person left.
     */
    class Visit(val feeds: Map<String, FeedMemory>, val storyRuns: Map<String, List<FeedItem>>, val muted: Boolean)

    /** variant id → what the person has typed for «На доработку» and not sent yet: closing the sheet keeps it. */
    val reviseDrafts = mutableStateMapOf<String, String>()

    /** conn → its notifications, newest first. «Read» is this device's own: what is newer than [seenAt] is unread. */
    val notices = mutableStateMapOf<String, List<Notification>>()

    /** conn → the instant up to which the person has seen the feed. */
    val seenAt = mutableStateMapOf<String, String>()

    private var pending: kotlinx.coroutines.Job? = null

    /** The counters of the bell and the summary: notifications and open questions of every connection. */
    suspend fun refreshInbox() = coroutineScope {
        var asking = 0
        session.connections.value.map { c ->
            async {
                client.notifications(c.id).onSuccess { notices[c.id] = it }
                client.openQuestions(c.id).onSuccess { asking += it.size }
            }
        }.awaitAll()
        questions = asking
        count()
    }

    private fun count() {
        unread = notices.entries.sumOf { (conn, list) -> list.count { it.createdAt > (seenAt[conn] ?: "") } }
    }

    /** The feed was looked at: everything in it is read. */
    fun markSeen() {
        notices.forEach { (conn, list) -> list.maxOfOrNull { it.createdAt }?.let { seenAt[conn] = it } }
        count()
        onSeen(seenAt.toMap())
    }

    var onSeen: (Map<String, String>) -> Unit = {}

    /**
     * Listens to every connection's live stream while the app is on screen; a burst of events is one reload.
     * Call again when the connections change: the previous listeners are cancelled.
     */
    suspend fun listen() = coroutineScope {
        session.connections.value.filter { it.signedIn }.forEach { c ->
            launch {
                client.live(c.id).collect {
                    pending?.cancel()
                    pending = scope.launch {
                        kotlinx.coroutines.delay(400)
                        changed()
                    }
                }
            }
        }
    }

    /** Something changed on a server: every screen on view reloads, the projects' counters too. */
    fun changed() {
        version++
        scope.launch { refreshProjects() }
        scope.launch { refreshInbox() }
    }

    /** A pull to refresh: the same reload as [changed], watched to its end. */
    fun pull() {
        if (pulling) return
        pulling = true
        version++
        scope.launch {
            try {
                coroutineScope {
                    launch { refreshProjects() }
                    launch { refreshInbox() }
                }
                snapshotFlow { loads }.first { it == 0 }
            } finally {
                pulling = false
            }
        }
    }

    suspend fun refreshProjects() = coroutineScope {
        session.connections.value.map { c -> async { loadProjects(c.id) } }.awaitAll()
        loadedOnce = true
    }

    suspend fun loadProjects(conn: String) {
        client.query(conn, PROJECTS, "projects", ListSerializer(Project.serializer()))
            .onSuccess { projects[conn] = it; errors.remove(conn) }
            .onFailure { errors[conn] = it.message ?: "error" }
    }

    private companion object {
        const val PROJECTS = """query { projects { id name description timezone networks nextPlanRunAt counters { tasksOpen pendingReview needsHelp publishedLast7d } } }"""
    }
}

val LocalStore = staticCompositionLocalOf<OpStore> { error("no OpStore") }

/** What a screen loaded: the value (kept while it reloads), the error, and how to try again. */
class Loaded<T>(val value: T?, val error: Throwable?, val loading: Boolean, val reload: () -> Unit)

/**
 * Loads with [block] when [keys] change and whenever the store's version moves. The last value stays on screen
 * while a new one loads, so a live update does not blink the page.
 */
@Composable
fun <T> rememberLoad(vararg keys: Any?, block: suspend () -> Result<T>): Loaded<T> {
    val store = LocalStore.current
    var value by remember(*keys) { mutableStateOf<T?>(null) }
    var error by remember(*keys) { mutableStateOf<Throwable?>(null) }
    var loading by remember(*keys) { mutableStateOf(true) }
    var nonce by remember(*keys) { mutableIntStateOf(0) }
    LaunchedEffect(*keys, store.version, nonce) {
        loading = true
        store.loads++
        try {
            block().onSuccess { value = it; error = null }.onFailure { error = it }
        } finally {
            store.loads--
        }
        loading = false
    }
    return Loaded(value, error, loading) { nonce++ }
}
