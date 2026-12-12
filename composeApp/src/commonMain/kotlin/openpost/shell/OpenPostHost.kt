package openpost.shell

import androidx.compose.runtime.Composable
import cx.m42.superizer.LanguageOption
import cx.m42.superizer.Superizer
import cx.m42.superizer.SuperizerContract
import cx.m42.superizer.host.build
import cx.m42.superizer.host.platform.currentPlatform
import cx.m42.superizer.runtime.HostInfo
import cx.m42.superizer.ui.shell.SuperizerShell
import kotlinx.coroutines.CoroutineScope
import op.OpenPostApp
import op.assistant.AssistantApp
import op.editor.VideoEditorApp
import op.photo.PhotoEditorApp
import openpost.contract.OP_SCHEME
import openpost.contract.OpApps
import openpost.contract.OpLinks
import openpost.contract.OpSession
import openpost.data.MobileApi
import openpost.data.OpClient
import openpost.data.Session
import openpost.data.SessionStore
import openpost.data.opHttpClient

/**
 * The shell: one host with OpenPost, its editors and the assistant, the connections every app shares, and nothing else.
 * OpenPost opens at the start; the editors and the assistant are public apps that are not put on Home.
 */
class OpenPostHost(
    scope: CoroutineScope,
    store: SessionStore,
    deviceName: String,
    platform: String,
    debug: Boolean,
    http: io.ktor.client.HttpClient = opHttpClient(),
) {
    val session: Session = Session(store, MobileApi(http), deviceName, platform)
    val client: OpClient = OpClient(session, http)

    val superizer: Superizer = Superizer.build(scope) {
        host(HostInfo("OpenPost", "0.1.0", "dev", currentPlatform(), SuperizerContract.VERSION, debug = debug))
        scheme(OP_SCHEME)
        languages(LanguageOption("ru", "Русский"), LanguageOption("en", "English"), fallback = "ru")
        register(OpenPostApp())
        register(VideoEditorApp())
        register(PhotoEditorApp())
        register(AssistantApp())
        home(OpApps.OpenPost.value)
        startApp(OpApps.OpenPost.value)
        reopenLastApp()
        service(OpSession.Key, session as OpSession)
        service(OpClient.Key, client)
    }

    /** A link from outside — `openpost://app/…` or the web's QR `openpost://connect?…` — by whatever door it came. */
    fun deliver(link: String) {
        if (!link.startsWith("$OP_SCHEME://")) return
        val connect = "$OP_SCHEME://connect"
        // The QR is OpenPost's «Подключить» screen with what it says; its parameters keep their encoding.
        superizer.route.deliver(if (link.startsWith("$connect?")) OpLinks.open("connect/manual?" + link.substringAfter('?')) else link)
    }
}

@Composable
fun OpenPostShell(host: OpenPostHost) = SuperizerShell(host.superizer)
