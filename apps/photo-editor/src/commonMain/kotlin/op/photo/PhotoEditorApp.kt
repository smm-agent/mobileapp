package op.photo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cx.m42.superizer.app.AppChrome
import cx.m42.superizer.app.AppConfigSpec
import cx.m42.superizer.app.AppIcon
import cx.m42.superizer.app.AppInstance
import cx.m42.superizer.app.AppManifest
import cx.m42.superizer.app.AppMetadata
import cx.m42.superizer.app.AppSetupContext
import cx.m42.superizer.app.SuperizerApp
import cx.m42.superizer.app.localized
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.Text
import cx.m42.superizer.runtime.InstanceRuntime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import op.i18n.tr
import openpost.contract.OpApps
import openpost.contract.OpConfigs
import openpost.contract.OpLinks
import openpost.contract.PhotoEditorConfig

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
        requires = setOf(openpost.data.OpClient.Key),
    )

    override val configSpec: AppConfigSpec<PhotoEditorConfig> = OpConfigs.photoEditor

    override fun setup(ctx: AppSetupContext) {
        ctx.deepLink(OpLinks.MARKS) { q -> configSpec.encode(OpLinks.photoEditorConfig(q)) }
    }

    override fun launch(runtime: InstanceRuntime, config: PhotoEditorConfig): AppInstance = object : AppInstance() {
        override val chrome: StateFlow<AppChrome> = MutableStateFlow(AppChrome(fullscreen = true))

        @Composable
        override fun Content() {
            val scope = rememberCoroutineScope()
            Column(Modifier.fillMaxSize().background(Color(0xFF0B0B0D)).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Метки на картинке"), color = Color.White)
                Text("conn=${config.conn} pub=${config.pub} net=${config.net} media=${config.media}", Modifier.testTag("photo-editor:config"), color = Color(0xFF8A8A93))
                Button(tr("Готово"), onClick = { scope.launch { runtime.navigation.close() } }, modifier = Modifier.fillMaxWidth().testTag("photo-editor:done"))
            }
        }
    }
}
