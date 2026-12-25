package op

import androidx.compose.runtime.Composable
import cx.m42.superizer.app.AppChrome
import cx.m42.superizer.app.AppConfigSpec
import cx.m42.superizer.app.AppIcon
import cx.m42.superizer.app.AppInstance
import cx.m42.superizer.app.AppManifest
import cx.m42.superizer.app.AppMetadata
import cx.m42.superizer.app.AppSetupContext
import cx.m42.superizer.app.PushUse
import cx.m42.superizer.app.SuperizerApp
import cx.m42.superizer.app.localized
import cx.m42.superizer.runtime.InstanceRuntime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import openpost.contract.AssistantConfig
import openpost.contract.OpApps
import openpost.contract.OpConfigs
import openpost.contract.OpLinks
import openpost.contract.OpenPostConfig
import openpost.contract.PhotoEditorConfig
import openpost.contract.VideoEditorConfig
import openpost.data.OpClient
import openpost.data.OpJson
import kotlinx.serialization.builtins.serializer
import openpost.data.connectionFor

/** OpenPost: projects, review, content, tasks, media and settings of every connected server. */
public class OpenPostApp : SuperizerApp<OpenPostConfig>() {

    override val manifest: AppManifest = AppManifest(
        id = OpApps.OpenPost,
        version = "0.1.0",
        metadata = AppMetadata(
            title = localized("en" to "OpenPost", "ru" to "OpenPost"),
            description = localized("en" to "Publications agents prepare and you approve", "ru" to "Публикации, которые готовят агенты, а согласуете вы"),
            icon = AppIcon.Letter('P'),
            category = "OpenPost",
        ),
        deepLinks = setOf(OpLinks.OPEN, OpLinks.NOTICE),
        // «Ждёт согласования» arrives as a visible notification: the host asks the system's question when the person
        // first opens OpenPost, and wakes FCM then. The shell gives each server this device's token (OpenPostHost).
        push = PushUse.Alerts,
        minHostContract = 5,
        // The connections and the client of the servers, given by the shell.
        requires = setOf(openpost.data.OpClient.Key),
    )

    override val configSpec: AppConfigSpec<OpenPostConfig> = OpConfigs.openPost

    override fun setup(ctx: AppSetupContext) {
        ctx.deepLink(OpLinks.OPEN) { q -> configSpec.encode(OpLinks.openPostConfig(q)) }
        // A tap on a push: the publication it is about, on the connection the server and person name.
        ctx.deepLink(OpLinks.NOTICE) { q -> configSpec.encode(OpenPostConfig(at = OpLinks.noticeAt(q))) }
    }

    override fun launch(runtime: InstanceRuntime, config: OpenPostConfig): AppInstance = OpenPostInstance(runtime, config)
}

internal class OpenPostInstance(
    val runtime: InstanceRuntime,
    private val config: OpenPostConfig,
) : AppInstance() {

    override val chrome: StateFlow<AppChrome> = MutableStateFlow(AppChrome(fullscreen = true))

    /** The shell gives it; a host without one (a test) gets a client over an empty session. */
    val client: OpClient = runtime.service(OpClient.Key) ?: error("OpenPost needs the OpClient service of its shell")

    val store = OpStore(client, runtime.scope, runtime.host.debug)
    val toasts = Toasts(runtime.scope)

    private val fallback: Route get() = store.firstProject()?.let { Route.Home(it.first, it.second) } ?: Route.Projects()

    val app = AppState(
        start = config.at?.let { parseRoute(it, Route.Projects()) } ?: Route.Projects(),
        toasts = toasts,
        onPath = { remember() },
        openEditor = ::openEditor,
        openAppSettings = { runtime.navigation.openSettings() },
        phonePush = runtime.service(openpost.contract.OpPhonePush.Key),
        pendingLink = runtime.service(openpost.contract.OpPendingLink.Key),
        openAssistant = ::openAssistant,
    )

    /** Whether the start came from a link (the config) — then the last place does not override it. */
    private val linked = config.at != null

    override suspend fun onLaunch() {
        runtime.storage.get(SEEN)?.let { raw ->
            runCatching { OpJson.decodeFromString(seenSerializer, raw) }.getOrNull()?.let { store.seenAt.putAll(it) }
        }
        store.onSeen = { seen -> runtime.scope.launch { runtime.storage.set(SEEN, OpJson.encodeToString(seenSerializer, seen)) } }
        if (!linked) {
            runtime.storage.get(PLACE)?.let { raw ->
                runCatching { OpJson.decodeFromString(AppState.Saved.serializer(), raw) }.getOrNull()?.let { app.restore(it.afresh(), Route.Projects()) }
            }
        }
        runtime.scope.launch {
            // A link made on another device or an unresolved universal link names `~` (or an unknown conn).
            (app.route as? Route.InProject)?.let { r ->
                val who = noticeWho(config.at)
                val server = who?.first ?: unresolvedServer(config.at)
                val conn = client.connectionFor(r.conn, r.project, server, who?.second)
                if (conn != null && conn != r.conn) {
                    app.replace(parseRoute(r.path().replaceFirst("c/${r.conn}/", "c/$conn/"), Route.Projects()))
                } else if (conn == null && r.conn == OpLinks.UNRESOLVED && server != null) {
                    app.replace(Route.NoAccess(server = server, url = WebRoutes.fallbackUrl(r, server)))
                }
            }
            store.refreshProjects()
            // `/agents` and `/profile` need a project context for Route.Section.
            (app.route as? Route.ServerSection)?.let { s ->
                val chosenConn = s.conn.takeIf { it.isNotEmpty() && store.projects[it]?.isNotEmpty() == true }
                    ?: store.firstProject()?.first
                val firstProj = chosenConn?.let { store.projects[it]?.firstOrNull()?.id }
                if (chosenConn != null && firstProj != null) {
                    app.replace(Route.Section(chosenConn, firstProj, s.name))
                }
            }
            // A fresh start with nothing chosen: the first project's home rather than the list of one.
            if (app.route is Route.Projects && app.conn.isEmpty() && !linked) {
                val first = store.firstProject()
                if (first != null && store.projects.values.sumOf { it.size } == 1) app.go(Route.Home(first.first, first.second))
            }
        }
    }

    private fun remember() {
        val saved = OpJson.encodeToString(AppState.Saved.serializer(), app.saved())
        runtime.scope.launch { runtime.storage.set(PLACE, saved) }
    }

    override fun saveState(): JsonObject {
        left = store.visit()
        return OpJson.encodeToJsonElement(AppState.Saved.serializer(), app.saved()).jsonObject
    }

    /** Only the way back from another app comes here; a new start shows the feed from its beginning. */
    override fun restore(state: JsonObject) {
        left?.let(store::resume)
        runCatching { OpJson.decodeFromJsonElement(AppState.Saved.serializer(), state) }.getOrNull()?.let { app.restore(it, Route.Projects()) }
    }

    private fun openAssistant(conn: String) {
        runtime.scope.launch {
            runtime.navigation.openApp(OpApps.Assistant, OpConfigs.assistant(AssistantConfig(conn = conn))).onFailure { toasts.error(it) }
        }
    }

    private fun openEditor(to: Route.InProject) {
        val target = when (to) {
            is Route.Edits -> OpApps.VideoEditor to OpConfigs.videoEditor(
                VideoEditorConfig(to.conn, to.project, to.pub, to.net, to.version, to.revId, to.t, to.note, to.view),
            )
            is Route.Marks -> OpApps.PhotoEditor to OpConfigs.photoEditor(
                PhotoEditorConfig(to.conn, to.project, to.pub, to.net, media = to.media, mark = to.mark, view = to.view),
            )
            else -> return
        }
        runtime.scope.launch {
            runtime.navigation.openApp(target.first, target.second).onFailure { toasts.error(it) }
        }
    }

    @Composable
    override fun Content() = OpRoot(this)

    private companion object {
        const val PLACE = "place"
        const val SEEN = "seen"
        val seenSerializer = kotlinx.serialization.builtins.MapSerializer(String.serializer(), String.serializer())

        /** The visit the last instance was left in, for the one that comes back from an editor. */
        var left: OpStore.Visit? = null
    }
}
