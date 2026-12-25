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
import cx.m42.superizer.host.platform.PlatformLifecycle
import cx.m42.superizer.host.platform.currentPlatform
import cx.m42.superizer.host.push.PlatformPushControl
import cx.m42.superizer.host.storage.SafePrefs
import cx.m42.superizer.kit.KitAccent
import cx.m42.superizer.kit.kitTypography
import cx.m42.superizer.push.PushPermission
import cx.m42.superizer.runtime.HostInfo
import cx.m42.superizer.runtime.HostLifecycle
import cx.m42.superizer.ui.shell.HostTheme
import cx.m42.superizer.ui.shell.SuperizerShell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import op.OpenPostApp
import op.assistant.AssistantApp
import op.editor.VideoEditorApp
import op.photo.PhotoEditorApp
import openpost.contract.AppJump
import openpost.contract.OP_SCHEME
import openpost.contract.OpApps
import openpost.contract.OpLinks
import openpost.contract.OpPendingLink
import openpost.contract.OpPhonePush
import openpost.contract.OpSession
import openpost.contract.WebLinks
import openpost.contract.WebTarget
import openpost.contract.projectIdOrNull
import openpost.contract.serverOrNull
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

    /** Asked by OpenPost's screens, which open after [superizer] is made. */
    private val phonePush = object : OpPhonePush {
        override val permission: StateFlow<PushPermission> get() = superizer.push.permission
        override suspend fun enable() {
            // The host does nothing once it is granted; the button still leads somewhere: sound, banners, off.
            if (superizer.push.permission.value == PushPermission.Granted) PlatformPushControl.openSettings()
            else superizer.push.enable()
        }
    }

    /** Carries an incoming HTTPS universal link across sign-in or QR pairing. */
    val pendingLink: OpPendingLink = object : OpPendingLink {
        private var url: String? = null
        override fun peek(): String? = url
        override fun save(url: String) {
            this.url = url
        }
        override fun consume(): String? = url.also { url = null }
        override fun clear() {
            url = null
        }
        override fun deliver(url: String) = this@OpenPostHost.deliver(url)
    }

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
        service(OpPhonePush.Key, phonePush)
        service(OpPendingLink.Key, pendingLink)
        platformSections.forEach { hostSection(it) }
    }

    /** (connection, token) pairs a server already has, so a token is sent once per start and not on every change of the list. */
    private val pushRegistered = mutableSetOf<String>()

    init {
        // The host asks the system's question only when OpenPost is opened for the first time ever. An install that was
        // opened before its build had push has that moment behind it and was never asked: ask at this start. A first
        // opening is left to the host, or a refusal there would be followed by a second question from here.
        if (OpApps.OpenPost in superizer.push.used.value) scope.launch {
            PlatformLifecycle.state.first { it == HostLifecycle.Foreground }
            val neverAsked = PlatformPushControl.permission() == PushPermission.Off && SafePrefs.get(PUSH_ASKED) == null
            if (neverAsked) superizer.push.enable()
        }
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

    private companion object {
        /**
         * Superizer's own mark (`NotificationPermission.android.kt`) that Android's question was shown: there `Off` also
         * means «refused once». iOS needs no mark — `Off` is only «never asked».
         */
        const val PUSH_ASKED = "host.push.asked"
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

    /**
     * A link from outside — `openpost://app/…`, the web's QR `openpost://connect?…`, or an HTTPS universal/app link.
     * Strictly synchronous (never awaits the network before calling `superizer.route.deliver`), so cold start never
     * races with `SuperizerShell.restoreLastSession()`.
     */
    fun deliver(link: String) {
        if (link.startsWith("$OP_SCHEME://")) {
            val connect = "$OP_SCHEME://connect"
            // The QR is OpenPost's «Подключить» screen with what it says; keep pendingLink so QR login finishes the jump.
            superizer.route.deliver(if (link.startsWith("$connect?")) OpLinks.open("connect/manual?" + link.substringAfter('?')) else link)
            return
        }
        val target = WebLinks.parse(link) ?: return
        if (target is WebTarget.WebOnly) {
            op.media.openInExternalBrowser(target.url)
            return
        }
        val origin = target.serverOrNull ?: return
        val matching = session.connections.value.filter { WebLinks.originOf(it.server) == origin }
        if (matching.isEmpty()) {
            pendingLink.save(link)
            superizer.route.deliver(OpLinks.open("connect/password?server=${OpLinks.encode(origin)}"))
            return
        }
        val active = matching.filter { it.signedIn }
        if (active.isEmpty()) {
            pendingLink.save(link)
            superizer.route.deliver(OpLinks.open("connections?item=${OpLinks.encode(matching.first().id)}"))
            return
        }
        val conn = when {
            active.size == 1 -> active.single().id
            target.projectIdOrNull != null -> OpLinks.UNRESOLVED
            else -> active.first().id
        }
        val jump = WebLinks.toAppJump(target, conn, origin) ?: return
        when (jump) {
            is AppJump.OpenPost -> superizer.route.deliver(OpLinks.open(jump.config.at.orEmpty()))
            is AppJump.VideoEditor -> superizer.route.deliver(OpLinks.edits(jump.config))
            is AppJump.PhotoEditor -> superizer.route.deliver(OpLinks.marks(jump.config))
            is AppJump.Assistant -> superizer.route.deliver(OpLinks.chat(jump.config))
        }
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
