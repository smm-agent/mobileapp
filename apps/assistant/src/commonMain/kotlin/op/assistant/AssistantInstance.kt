package op.assistant

import androidx.compose.runtime.Composable
import cx.m42.superizer.kit.Kit
import op.theme.OpTheme
import cx.m42.superizer.app.AppChrome
import cx.m42.superizer.app.AppInstance
import cx.m42.superizer.app.AppLayout
import cx.m42.superizer.app.AppWidth
import cx.m42.superizer.runtime.InstanceRuntime
import openpost.contract.AppJump
import openpost.contract.AssistantConfig
import openpost.contract.OpApps
import openpost.contract.OpConfigs
import openpost.contract.OpenPostConfig
import openpost.contract.WebLinks
import openpost.contract.WebTarget
import openpost.data.OpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

internal data class AssistantState(
    val loading: Boolean = true,
    val status: AgentStatus? = null,
    /** The assistant's name: the panel's `schema.title`, else this app's own. */
    val title: String = "",
    val messages: List<ChatMessage> = emptyList(),
    /** The reply being written, while [running]. */
    val reply: ChatMessage? = null,
    val running: Boolean = false,
    val error: String? = null,
    val conversations: List<Conversation> = emptyList(),
    val activeId: String? = null,
    /** The list of conversations is open over the chat (the panel's «История»). */
    val listOpen: Boolean = false,
    val meta: AgentMeta? = null,
    val draft: String = "",
    /** A conversation is being created, picked or deleted: nothing is sent until it is done. */
    val busy: Boolean = false,
    /** The name of the server the chat is on, when the app holds more than one: only then it tells them apart. */
    val where: String? = null,
)

/**
 * One open assistant: the active conversation of the server, the reply as it streams, the list of conversations.
 *
 * The state is the server's: the conversations, the active one and their messages are kept by the server per
 * account, so the phone and the browser of one person are in the same dialog. Nothing is saved here but the draft.
 * It runs under one connection of the app: the one the config names, else the first that is signed in.
 */
internal class AssistantInstance(
    private val runtime: InstanceRuntime,
    private val config: AssistantConfig,
    private val client: OpClient,
    private val transportOf: suspend (AssistantHost) -> AssistantTransport,
    private val fallbackTitle: String,
    private val onDispose: () -> Unit = {},
) : AppInstance() {

    /** The connection the chat runs under; null when the app has none to offer. */
    private val host: AssistantHost? = run {
        val all = client.session.connections.value
        (all.firstOrNull { it.id == config.conn && config.conn.isNotEmpty() } ?: all.firstOrNull { it.signedIn })?.let { OpConnectionHost(client, it.id) }
    }

    private val _state = MutableStateFlow(AssistantState(title = fallbackTitle))
    val state: StateFlow<AssistantState> get() = _state.asStateFlow()

    /** The chat draws its own header (title, back, history), as OpenPost does: the shell's bar would say it twice. */
    override val chrome: StateFlow<AppChrome> = MutableStateFlow(AppChrome(fullscreen = true))

    /** As wide as the window: the conversations sit beside the chat on a desktop, and the chat keeps its own width. */
    override val layout: StateFlow<AppLayout> = MutableStateFlow(AppLayout(width = AppWidth.Adaptive)).asStateFlow()

    private var transport: AssistantTransport? = null
    private var started = false
    private var runJob: Job? = null
    /** Bumped by every send: a load that began before it must not put the older history over the new message. */
    private var sends = 0

    override suspend fun onLaunch() {
        // Which server the chat is on matters only when the app holds more than one.
        val where = host?.takeIf { it.connections() > 1 }?.label()?.takeIf { it.isNotBlank() }
        _state.update { it.copy(where = where) }
        runtime.analytics.screen("assistant")
    }

    /** «‹»: back to whoever opened the chat, as it was (Superizer reopens the opener there). */
    fun close() {
        runtime.scope.launch { runtime.navigation.close() }
    }

    /** From the first frame: the session, the status of the assistant, the active conversation. */
    fun start() {
        if (started) return
        started = true
        reload()
    }

    fun reload() {
        runtime.scope.launch { load() }
    }

    private suspend fun ensureTransport(): AssistantTransport =
        transport ?: transportOf(host ?: throw AssistantException(0, "no connection")).also { transport = it }

    /** A link names a conversation: it becomes the active one before the history is read, once. */
    private var linkedConversation = config.c

    private suspend fun load() {
        val since = sends
        _state.update { it.copy(loading = true, error = null) }
        if (host == null) {
            val words = AssistantWords(runtime.locale.langTag.value)
            _state.update { it.copy(loading = false, error = words.noConnection + ". " + words.noConnectionHint) }
            return
        }
        try {
            val t = ensureTransport()
            // A server that predates the door answers its catch-all: it has to catch up.
            val status = try {
                t.status()
            } catch (e: AssistantException) {
                if (e.status == 404) throw AssistantTooOld() else throw e
            }
            _state.update { it.copy(status = status, title = status.title ?: it.title) }
            if (!status.ready) {
                _state.update { it.copy(loading = false) }
                return
            }
            // Only a conversation the server knows is taken; a stale link leaves the active one.
            linkedConversation?.also { linkedConversation = null }?.let { id ->
                if (t.conversations().items.any { it.id == id }) t.select(id)
            }
            val list = t.conversations()
            val messages = t.history()
            val meta = t.meta()
            _state.update {
                // A message sent meanwhile is newer than this history: keep what is on screen.
                val fresh = since == sends && !it.running
                it.copy(loading = false, messages = if (fresh) messages else it.messages, conversations = list.items, activeId = list.activeId, meta = meta)
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Throwable) {
            _state.update { it.copy(loading = false, error = describe(e)) }
        }
    }

    fun edit(text: String) {
        _state.update { it.copy(draft = text) }
    }

    /** Sends the draft (or [text]: a suggestion) as the panel's composer does, and streams the reply. */
    fun send(text: String = _state.value.draft) {
        val message = text.trim()
        if (message.isEmpty() || _state.value.running || _state.value.busy) return
        sends++
        val user = ChatMessage("local-${_state.value.messages.size}", Role.User, listOf(Part.Text(message)))
        _state.update {
            it.copy(messages = it.messages + user, draft = "", running = true, error = null,
                reply = ChatMessage("reply", Role.Assistant, emptyList()))
        }
        runJob = runtime.scope.launch {
            try {
                ensureTransport().run(message).collect { event -> onEvent(event) }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Throwable) {
                _state.update { it.copy(error = describe(e)) }
            } finally {
                finishReply()
            }
        }
    }

    private fun onEvent(event: AgentEvent) {
        when (event) {
            is AgentEvent.Navigate -> open(event.href)
            is AgentEvent.Failed -> _state.update { it.copy(error = event.error) }
            else -> _state.update { s -> s.copy(reply = s.reply?.let { r -> r.copy(parts = r.parts.apply(event)) }) }
        }
    }

    /** The reply joins the conversation; the server's own copy is read again with the next history. */
    private fun finishReply() {
        _state.update { s ->
            val reply = s.reply?.takeIf { it.parts.isNotEmpty() }
            s.copy(running = false, reply = null, messages = if (reply != null) s.messages + reply.copy(id = "reply-${s.messages.size}") else s.messages)
        }
        runJob = null
        runtime.scope.launch {
            val t = transport ?: return@launch
            runCatching { t.meta() }.getOrNull()?.let { meta -> _state.update { it.copy(meta = meta) } }
            runCatching { t.conversations() }.getOrNull()?.let { list -> _state.update { it.copy(conversations = list.items, activeId = list.activeId) } }
        }
    }

    /** The panel's Stop: the reading stops; the server finishes the run on its own (it has no abort). */
    fun stop() {
        runJob?.cancel()
    }

    fun openList(open: Boolean = true) {
        _state.update { it.copy(listOpen = open) }
        if (open) runtime.scope.launch {
            runCatching { ensureTransport().conversations() }
                .onSuccess { list -> _state.update { it.copy(conversations = list.items, activeId = list.activeId) } }
                .onFailure { e -> _state.update { it.copy(error = describe(e)) } }
        }
    }

    fun newConversation() = act {
        it.newConversation()
        _state.update { s -> s.copy(messages = emptyList(), listOpen = false) }
    }

    fun select(id: String) = act {
        it.select(id)
        _state.update { s -> s.copy(listOpen = false) }
    }

    fun delete(id: String) = act { it.delete(id) }

    private fun act(block: suspend (AssistantTransport) -> Unit) {
        if (_state.value.running || _state.value.busy) return
        _state.update { it.copy(busy = true) }
        runtime.scope.launch {
            try {
                val t = ensureTransport()
                block(t)
                load()
            } catch (c: CancellationException) {
                throw c
            } catch (e: Throwable) {
                _state.update { it.copy(error = describe(e)) }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    /** Canonical HTTPS link to the active conversation (or `/assistant`). */
    fun shareUrl(): String? {
        val address = host?.address()?.takeIf { it.isNotBlank() } ?: return null
        return WebLinks.url(address, WebTarget.Assistant(address, _state.value.activeId))
    }

    /**
     * A link of the assistant — one in its reply, or the `navigate` action of a tool. A page of a project of this
     * server opens as the same screen of OpenPost (or its video / photo editor; back returns here, as it was);
     * any other link opens in the browser: an absolute one as it is, a path of the server on the address the person
     * is signed in to. Anything else (`javascript:`, a bare word) is not a place and is dropped.
     */
    fun open(href: String) {
        val address = host?.address().orEmpty()
        val jump = host?.let { appJumpOf(href, it.conn, address) }
        if (jump != null) {
            runtime.scope.launch {
                when (jump) {
                    is AppJump.OpenPost -> runtime.navigation.openApp(OpApps.OpenPost, OpConfigs.openPost(jump.config))
                    is AppJump.VideoEditor -> runtime.navigation.openApp(OpApps.VideoEditor, OpConfigs.videoEditor(jump.config))
                    is AppJump.PhotoEditor -> runtime.navigation.openApp(OpApps.PhotoEditor, OpConfigs.photoEditor(jump.config))
                    is AppJump.Assistant -> jump.config.c?.let(::select)
                }
            }
            return
        }
        val url = when {
            href.startsWith("http://") || href.startsWith("https://") -> href
            href.startsWith("/") && !href.startsWith("//") && address.isNotBlank() -> address.trimEnd('/') + href
            else -> return
        }
        runtime.navigation.openUrl(url)
    }

    /** The server answers 404 to the assistant's door: it is older than the app. */
    private class AssistantTooOld : Exception()

    private fun describe(e: Throwable): String {
        val words = AssistantWords(runtime.locale.langTag.value)
        return when (e) {
            is AssistantTooOld -> words.serverTooOld
            is AssistantException -> {
                // The server words its refusals in the person's language; ours are for when it said nothing.
                val said = e.message?.takeIf { it.isNotBlank() }
                when (e.status) {
                    // The device's token is refused: only signing in again helps, and that screen is the app's.
                    401 -> words.signedOut.also { host?.unauthorized() }
                    403 -> said ?: words.notAvailable
                    503 -> said ?: words.off
                    else -> said ?: "HTTP ${e.status}"
                }
            }
            else -> e.message ?: e.toString()
        }
    }

    override fun onForeground() {
        if (started && !_state.value.running) reload()
    }

    override fun saveState(): JsonObject = buildJsonObject {
        _state.value.draft.takeIf { it.isNotBlank() }?.let { put("draft", JsonPrimitive(it)) }
    }

    override fun restore(state: JsonObject) {
        val draft = runCatching { state["draft"]?.jsonPrimitive?.contentOrNull }.getOrNull() ?: return
        _state.update { it.copy(draft = draft) }
    }

    override fun dispose() {
        runJob?.cancel()
        onDispose()
    }

    /** In OpenPost's theme, like its other apps; light or dark as the host is. */
    @Composable
    override fun Content() {
        OpTheme(Kit.colors.isDark) { AssistantScreen(this) }
    }
}
