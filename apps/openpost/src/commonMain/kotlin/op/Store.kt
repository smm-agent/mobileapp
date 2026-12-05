package op

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import openpost.contract.OpConnection
import openpost.data.OpClient
import openpost.data.Project

/**
 * What the screens share: the connections, each one's projects with their counters, and a [version] every
 * screen's load reads — a mutation, a live event or a pull to refresh bumps it and whatever is on screen reloads.
 */
class OpStore(val client: OpClient, val scope: CoroutineScope) {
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

    fun connection(id: String): OpConnection? = session.connections.value.firstOrNull { it.id == id }

    fun project(conn: String, id: String): Project? = projects[conn]?.firstOrNull { it.id == id }

    /** Where a fresh start goes: the first project of the first connection that has one. */
    fun firstProject(): Pair<String, String>? =
        session.connections.value.firstNotNullOfOrNull { c -> projects[c.id]?.firstOrNull()?.let { c.id to it.id } }

    /** Something changed on a server: every screen on view reloads, the projects' counters too. */
    fun changed() {
        version++
        scope.launch { refreshProjects() }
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
        block().onSuccess { value = it; error = null }.onFailure { error = it }
        loading = false
    }
    return Loaded(value, error, loading) { nonce++ }
}
