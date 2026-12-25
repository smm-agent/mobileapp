package op

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.serialization.Serializable

/**
 * Where the person is inside OpenPost: the route, the trail «back» returns along, the project the tabs lead to.
 * [onPath] hears every move (kept as the app's state and its last place); [openEditor] takes the routes that are
 * another app's — the video editor, the picture marks.
 */
class AppState(
    start: Route,
    val toasts: Toasts,
    private val onPath: (String) -> Unit,
    private val openEditor: (Route.InProject) -> Unit,
    /** The host's Settings — language, theme and, in the Android `github` build, «Обновления». */
    val openAppSettings: () -> Unit = {},
    /** The phone's notifications; null in a host that has none (a test). */
    val phonePush: openpost.contract.OpPhonePush? = null,
    /** Pending HTTPS universal link carried through sign-in / QR pairing; null in tests without a host. */
    val pendingLink: openpost.contract.OpPendingLink? = null,
    /** The assistant of a connection, in its own app. */
    val openAssistant: (conn: String) -> Unit = {},
) {
    var route by mutableStateOf(start)
        private set

    var conn by mutableStateOf((start as? Route.InProject)?.conn ?: "")
        private set
    var project by mutableStateOf((start as? Route.InProject)?.project ?: "")
        private set

    /** The sheet of connections and projects, opened from the header. */
    var switcher by mutableStateOf(false)

    /** Screens left behind, the nearest last: what «back» returns to. One entry per screen, whatever was chosen on it. */
    private val trail = mutableStateListOf<Route>()

    /** Something to go back to inside OpenPost — the platform's back is ours while this holds. */
    val canGoBack: Boolean get() = trail.isNotEmpty() || (route !is Route.Home && (hasProject || route.detail))

    private val hasProject: Boolean get() = conn.isNotEmpty() && project.isNotEmpty()

    fun go(to: Route) {
        if (to is Route.Edits || to is Route.Marks) {
            openEditor(to as Route.InProject)
            return
        }
        if (to.screen != route.screen) {
            val at = trail.indexOfLast { it.screen == to.screen }
            if (at >= 0) while (trail.size > at) trail.removeAt(trail.lastIndex) else trail += route
            if (trail.size > 30) trail.removeAt(0)
        }
        if (to is Route.InProject) {
            conn = to.conn
            project = to.project
        }
        switcher = false
        route = to
        onPath(to.path())
    }

    /** Replaces the current route without adding it to the back trail (used after async link resolution). */
    fun replace(to: Route) {
        if (to is Route.Edits || to is Route.Marks) {
            openEditor(to as Route.InProject)
            return
        }
        if (to is Route.InProject) {
            conn = to.conn
            project = to.project
        }
        switcher = false
        route = to
        onPath(to.path())
    }

    fun go(tab: Tab) = go(tab.route(conn, project))

    /** A new beginning — the first sign-in: nothing stands behind [to]. */
    fun reset(to: Route) {
        go(to)
        trail.clear()
    }

    /** The project the tabs lead to, when the one in force went away with its connection. */
    fun focus(c: String, p: String) {
        conn = c
        project = p
    }

    /** Back to where the person came from; a screen opened by a link returns to its parent. */
    fun back() {
        if (route is Route.Connect) pendingLink?.clear()
        val to = trail.removeLastOrNull()
            ?: (if (hasProject) route.parent(conn, project) else Route.Projects()).takeIf { it != route }
            ?: return
        if (to is Route.InProject) {
            conn = to.conn
            project = to.project
        }
        switcher = false
        route = to
        onPath(to.path())
    }

    fun toast(title: String, detail: String? = null, tone: String = "success", action: String? = null, run: (() -> Unit)? = null) =
        toasts.show(title, detail, tone, action, run)

    /** What survives a jump to an editor and back, and a restart: the route and the trail. */
    fun saved(): Saved = Saved(route.path(), trail.map { it.path() }, conn, project)

    fun restore(s: Saved, fallback: Route) {
        trail.clear()
        s.trail.mapTo(trail) { parseRoute(it, fallback) }
        conn = s.conn
        project = s.project
        route = parseRoute(s.route, fallback)
    }

    @Serializable
    data class Saved(val route: String, val trail: List<String> = emptyList(), val conn: String = "", val project: String = "")
}

val LocalApp = staticCompositionLocalOf<AppState> { error("no AppState") }
