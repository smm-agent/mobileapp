package op.assistant

import cx.m42.superizer.app.AppConfigSpec
import cx.m42.superizer.app.AppIcon
import cx.m42.superizer.app.AppInstance
import cx.m42.superizer.app.AppManifest
import cx.m42.superizer.app.AppMetadata
import cx.m42.superizer.app.AppSetupContext
import cx.m42.superizer.app.SuperizerApp
import cx.m42.superizer.app.localized
import cx.m42.superizer.runtime.InstanceRuntime
import openpost.contract.AssistantConfig
import openpost.contract.OpApps
import openpost.contract.OpConfigs
import openpost.contract.OpLinks
import openpost.data.OpClient

/**
 * The assistant of OpenPost, in a chat drawn here: the same agent as the web's `/assistant` (adminizer's AI
 * assistant, model `openpost-assistant`), under one connection of the app.
 *
 * The app speaks the very routes the web chat speaks (`<routePrefix>/api/ai-assistant/agent/<model>` — status,
 * conversations, history, runs and their SSE stream), so the model, the tools, the rights and the conversations are
 * the server's, shared with the browser. What the server adds for the app is `POST /api/mobile/assistant/session`:
 * the device's token turned into a one-hour session of the same account, because adminizer knows a person only by
 * its cookie. The agent acts as that person through the same MCP tools an agent has, and cannot approve or reject.
 */
public class AssistantApp internal constructor(
    /** How a launched chat reaches its server; tests pass their own. */
    private val transports: AssistantTransports,
) : SuperizerApp<AssistantConfig>() {

    /** The registered app: the chat runs on the real transport. */
    public constructor() : this(AssistantTransports.Default)

    public companion object {
        /** Material Symbols "smart_toy": the icon the assistant has in the other clients of adminizer's panels. */
        private const val ICON: String =
            "M20 9V7c0-1.1-.9-2-2-2h-3c0-1.66-1.34-3-3-3S9 3.34 9 5H6c-1.1 0-2 .9-2 2v2c-1.66 0-3 1.34-3 3s1.34 3 3 3v4c0 1.1.9 2 2 2h12" +
                "c1.1 0 2-.9 2-2v-4c1.66 0 3-1.34 3-3s-1.34-3-3-3zM7.5 11.5c0-.83.67-1.5 1.5-1.5s1.5.67 1.5 1.5S9.83 13 9 13s-1.5-.67-1.5-1.5z" +
                "M16 17H8v-2h8v2zm-1-4c-.83 0-1.5-.67-1.5-1.5S14.17 10 15 10s1.5.67 1.5 1.5S15.83 13 15 13z"
    }

    override val manifest: AppManifest = AppManifest(
        id = OpApps.Assistant,
        version = "0.1.0",
        metadata = AppMetadata(
            title = localized("en" to "Assistant", "ru" to "Ассистент"),
            description = localized("en" to "Ask about posts, plans and tasks, and have things done", "ru" to "Спросить про посты, планы и задачи и поручить дело"),
            icon = AppIcon.Path(ICON),
            category = "OpenPost",
        ),
        deepLinks = setOf(OpLinks.CHAT),
        // The connections and the client of the servers, given by the shell.
        requires = setOf(OpClient.Key),
    )

    override val configSpec: AppConfigSpec<AssistantConfig> = OpConfigs.assistant

    override fun setup(ctx: AppSetupContext) {
        ctx.deepLink(OpLinks.CHAT) { q -> configSpec.encode(OpLinks.assistantConfig(q)) }
    }

    override fun launch(runtime: InstanceRuntime, config: AssistantConfig): AppInstance {
        val client = runtime.service(OpClient.Key) ?: error("the assistant needs the OpClient service of its shell")
        val lang = runtime.locale.langTag.value
        val opened = transports.open(lang)
        return AssistantInstance(
            runtime = runtime,
            config = config,
            client = client,
            transportOf = opened.factory,
            fallbackTitle = AssistantWords(lang).title,
            onDispose = opened.close,
        )
    }
}

/** How a launched assistant reaches its server: a factory of the transport and what to release after. */
internal fun interface AssistantTransports {
    class Opened(val factory: suspend (AssistantHost) -> AssistantTransport, val close: () -> Unit = {})

    fun open(lang: String): Opened

    companion object {
        /**
         * The agent routes of the connection's server (through the mobile API's door, with the device's token), over the app's own HTTP client: its engine, with the timeouts
         * overridden per request (a run's stream outlives the thirty seconds a call is given, and is read as it comes).
         */
        val Default: AssistantTransports = AssistantTransports { lang ->
            Opened(
                factory = { host: AssistantHost ->
                    AdminizerAgentTransport(
                        // Read at every request: the connection may be renamed or moved to another address.
                        address = { host.address() },
                        client = host.http,
                        token = { host.token() },
                        lang = lang,
                    )
                },
            )
        }
    }
}

