package openpost.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import cx.m42.superizer.HostSection
import cx.m42.superizer.LanguageOption
import cx.m42.superizer.Superizer
import cx.m42.superizer.SuperizerContract
import cx.m42.superizer.host.build
import cx.m42.superizer.host.platform.currentPlatform
import cx.m42.superizer.host.push.PlatformPushControl
import cx.m42.superizer.kit.KitAccent
import cx.m42.superizer.kit.kitTypography
import cx.m42.superizer.runtime.HostInfo
import cx.m42.superizer.ui.shell.HostTheme
import cx.m42.superizer.ui.shell.SuperizerShell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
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
    /** Sections of Settings only this platform's build has — Android's `github` build: «Обновления». */
    platformSections: List<HostSection> = emptyList(),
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
        platformSections.forEach { hostSection(it) }
    }

    /** (connection, token) pairs a server already has, so a token is sent once per start and not on every change of the list. */
    private val pushRegistered = mutableSetOf<String>()

    init {
        // The host wakes FCM when the person first opens OpenPost (PushUse.Alerts) and publishes the token here.
        // Each server only knows its own sign-in of this device, so every signed-in connection is told the token —
        // now, when a connection is added, and when FCM rotates it. `collectLatest`: a newer token or list supersedes
        // an attempt still waiting to retry, and the set is only touched from here.
        scope.launch {
            combine(PlatformPushControl.token, session.connections) { push, connections -> push?.token to connections }
                .collectLatest { (pushToken, connections) ->
                    if (pushToken == null) return@collectLatest
                    for (connection in connections) {
                        if (!connection.signedIn) continue
                        val key = "${connection.id}|$pushToken"
                        if (key in pushRegistered) continue
                        if (registerPush(connection.id, pushToken)) pushRegistered.add(key)
                    }
                }
        }
    }

    /** Retried a few times while the server cannot be reached; given up on when the sign-in is gone (the connection then asks to sign in again). */
    private suspend fun registerPush(connId: String, pushToken: String): Boolean {
        for (wait in listOf(0L, 5_000L, 30_000L, 300_000L)) {
            delay(wait)
            val result = session.registerPush(connId, pushToken)
            if (result.isSuccess) return true
            if ((result.exceptionOrNull() as? openpost.data.OpError)?.retryable != true) return false
        }
        return false
    }

    /** A link from outside — `openpost://app/…` or the web's QR `openpost://connect?…` — by whatever door it came. */
    fun deliver(link: String) {
        if (!link.startsWith("$OP_SCHEME://")) return
        val connect = "$OP_SCHEME://connect"
        // The QR is OpenPost's «Подключить» screen with what it says; its parameters keep their encoding.
        superizer.route.deliver(if (link.startsWith("$connect?")) OpLinks.open("connect/manual?" + link.substringAfter('?')) else link)
    }
}

/**
 * The shell, and the platform's [overlay] above every screen (Android's «Вышла сборка N»): drawn in the
 * shell's theme, without which the kit's dialog has no colours.
 */
@Composable
fun OpenPostShell(host: OpenPostHost, overlay: (@Composable (langTag: String) -> Unit)? = null) {
    if (overlay == null) return SuperizerShell(host.superizer)
    Box(Modifier.fillMaxSize()) {
        SuperizerShell(host.superizer)
        val settings = host.superizer.settings
        val langTag by settings.langTag.collectAsState()
        val theme by settings.theme.collectAsState()
        val accent by settings.accent.collectAsState()
        HostTheme(theme, KitAccent.byId(accent) ?: KitAccent.Graphite, kitTypography()) { overlay(langTag) }
    }
}
