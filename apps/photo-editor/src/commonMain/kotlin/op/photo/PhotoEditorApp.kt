package op.photo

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
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import op.Toasts
import openpost.contract.OpApps
import openpost.contract.OpConfigs
import openpost.contract.OpLinks
import openpost.contract.OpenPostConfig
import openpost.contract.PhotoEditorConfig
import openpost.data.OpClient

/** Marks on a picture of a variant: points and areas with what to redo. */
public class PhotoEditorApp : SuperizerApp<PhotoEditorConfig>() {
    override val manifest: AppManifest = AppManifest(
        id = OpApps.PhotoEditor,
        version = "0.1.0",
        metadata = AppMetadata(
            title = localized("en" to "Picture marks", "ru" to "Метки на картинке"),
            icon = AppIcon.Letter('M'),
            category = "OpenPost",
        ),
        deepLinks = setOf(OpLinks.MARKS),
        // The connections and the client of the servers, given by the shell.
        requires = setOf(OpClient.Key),
    )

    override val configSpec: AppConfigSpec<PhotoEditorConfig> = OpConfigs.photoEditor

    override fun setup(ctx: AppSetupContext) {
        ctx.deepLink(OpLinks.MARKS) { q -> configSpec.encode(OpLinks.photoEditorConfig(q)) }
    }

    override fun launch(runtime: InstanceRuntime, config: PhotoEditorConfig): AppInstance = PhotoEditorInstance(runtime, config)
}

internal class PhotoEditorInstance(val runtime: InstanceRuntime, val config: PhotoEditorConfig) : AppInstance() {
    override val chrome: StateFlow<AppChrome> = MutableStateFlow(AppChrome(fullscreen = true))

    val client: OpClient = runtime.service(OpClient.Key) ?: error("the picture editor needs the OpClient service of its shell")
    val toasts = Toasts(runtime.scope)
    val state = MarksState(client, runtime.scope, config, toasts)

    /** «×»: back to whoever opened the editor; opened by a link, to the publication in OpenPost. */
    fun done(conn: String) {
        runtime.scope.launch {
            if (!config.linked) runtime.navigation.close()
            else runtime.navigation.openApp(OpApps.OpenPost, OpConfigs.openPost(OpenPostConfig(OpLinks.pubPath(conn, config.project, config.pub, config.net))))
        }
    }

    override fun saveState(): JsonObject = buildJsonObject {
        state.selected?.let { put("mark", JsonPrimitive(it)) }
        state.mediaId?.let { put("media", JsonPrimitive(it)) }
    }

    override fun restore(state: JsonObject) {
        state["mark"]?.jsonPrimitive?.content?.let { this.state.selected = it }
        state["media"]?.jsonPrimitive?.content?.let { this.state.mediaId = it }
    }

    @Composable
    override fun Content() = MarksScreen(this)
}
