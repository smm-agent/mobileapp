package op.editor

import androidx.compose.runtime.Composable
import cx.m42.superizer.app.AppChrome
import cx.m42.superizer.app.AppConfigSpec
import cx.m42.superizer.app.AppIcon
import cx.m42.superizer.app.AppInstance
import cx.m42.superizer.app.AppManifest
import cx.m42.superizer.app.AppMetadata
import cx.m42.superizer.app.AppSetupContext
import cx.m42.superizer.app.SuperizerApp
import cx.m42.superizer.app.localized
import cx.m42.superizer.runtime.InstanceRuntime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import op.Toasts
import op.media.PlayerController
import openpost.contract.OpApps
import openpost.contract.OpConfigs
import openpost.contract.OpLinks
import openpost.contract.OpenPostConfig
import kotlinx.coroutines.launch
import kotlin.math.roundToLong
import openpost.contract.VideoEditorConfig
import openpost.data.OpClient

/** The edits of a variant's video: marks at moments and areas that the agent will redo. */
public class VideoEditorApp : SuperizerApp<VideoEditorConfig>() {
    override val manifest: AppManifest = AppManifest(
        id = OpApps.VideoEditor,
        version = "0.1.0",
        metadata = AppMetadata(
            title = localized("en" to "Video edits", "ru" to "Правки видео"),
            description = localized("en" to "Marks on a video for the agent to redo", "ru" to "Пометки по видео, которые переделает агент"),
            icon = AppIcon.Letter('V'),
            category = "OpenPost",
        ),
        deepLinks = setOf(OpLinks.EDITS),
        // The connections and the client of the servers, given by the shell.
        requires = setOf(openpost.data.OpClient.Key),
    )

    override val configSpec: AppConfigSpec<VideoEditorConfig> = OpConfigs.videoEditor

    override fun setup(ctx: AppSetupContext) {
        ctx.deepLink(OpLinks.EDITS) { q -> configSpec.encode(OpLinks.videoEditorConfig(q)) }
    }

    override fun launch(runtime: InstanceRuntime, config: VideoEditorConfig): AppInstance = VideoEditorInstance(runtime, config)
}

internal class VideoEditorInstance(val runtime: InstanceRuntime, val config: VideoEditorConfig) : AppInstance() {
    override val chrome: StateFlow<AppChrome> = MutableStateFlow(AppChrome(fullscreen = true))

    val client: OpClient = runtime.service(OpClient.Key) ?: error("the video editor needs the OpClient service of its shell")
    val toasts = Toasts(runtime.scope)
    val player = PlayerController().also { p -> config.t?.let { p.seekTo((it * 1000.0).roundToLong()) } }
    val state = EditorState(client, runtime.scope, config, player, toasts)

    /**
     * «×»: back to whoever opened the editor, as it was. Opened by a link nobody did, so it opens OpenPost on
     * the publication.
     */
    fun done(conn: String) {
        runtime.scope.launch {
            if (!config.linked) runtime.navigation.close()
            else runtime.navigation.openApp(OpApps.OpenPost, OpConfigs.openPost(OpenPostConfig(OpLinks.pubPath(conn, config.project, config.pub, config.net))))
        }
    }

    override fun saveState(): JsonObject = buildJsonObject {
        put("at", JsonPrimitive(player.positionMs.value))
        state.selected?.let { put("note", JsonPrimitive(it)) }
        state.view?.let { put("view", JsonPrimitive(it)) }
    }

    override fun restore(saved: JsonObject) {
        saved["at"]?.jsonPrimitive?.longOrNull?.let { player.seekTo(it) }
        saved["note"]?.jsonPrimitive?.content?.let { state.selected = it }
        // A half-written edit is not kept, so its sheet does not come back either.
        saved["view"]?.jsonPrimitive?.content?.takeIf { it != "new" && it != "area" }?.let { state.view = it }
    }

    @Composable
    override fun Content() = EditorContent(this)
}

/** The editor's screen on this platform: EditorScreen (Compose), or on iOS a UIKit one when iosApp gives it. */
@Composable
internal expect fun EditorContent(e: VideoEditorInstance)
