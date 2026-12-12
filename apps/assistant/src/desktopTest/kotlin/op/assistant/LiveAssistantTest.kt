package op.assistant

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import openpost.data.MemorySessionStore
import openpost.data.MobileApi
import openpost.data.OpClient
import openpost.data.Session
import openpost.data.opHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Against a LOCAL OpenPost with the assistant on and a fake LLM behind it (the stand: server `OPENPOST_AI_*`, the
 * fake at `tools/fake-llm`). `OPENPOST_LIVE_ASSISTANT=<server url>` turns it on, with the demo accounts the server
 * seeds (`admin@openpost.io` / `password`, `viewer@openpost.io` / `viewer`); without it every test returns at once.
 *
 * What it proves that the canned tests cannot: the device's token alone reaches the server's agent through the mobile
 * API's door, the very transport the app ships reads it, a run streams over SSE as it is produced, and a person
 * outside the group is refused with the server's words.
 */
class LiveAssistantTest {
    private val server: String? = System.getenv("OPENPOST_LIVE_ASSISTANT")?.trimEnd('/')
    private val http = opHttpClient()
    private val session = Session(MemorySessionStore(), MobileApi(http), "Live test", "desktop")
    private val client = OpClient(session, http)

    private fun live(block: suspend (String) -> Unit) {
        val url = server ?: return println("skipped: set OPENPOST_LIVE_ASSISTANT=<server url> with the stand running")
        runBlocking { block(url) }
    }

    private fun transportOf(conn: String, lang: String = "ru"): AdminizerAgentTransport {
        val host = OpConnectionHost(client, conn)
        return AdminizerAgentTransport(address = { host.address() }, client = host.http, token = { host.token() }, lang = lang)
    }

    @Test
    fun theServerSaysItHasTheAssistant() = live { url ->
        assertTrue(session.about(url).getOrThrow().assistant)
    }

    @Test
    fun anAdministratorChatsOverTheRealTransport() = live { url ->
        val c = session.login(url, "admin@openpost.io", "password").getOrThrow()
        val t = transportOf(c.id)

        val status = t.status()
        assertTrue(status.ready, "the agent is ready: $status")
        assertEquals("OpenPost Assistant", status.title)
        assertTrue(status.suggestions.isNotEmpty())

        t.newConversation()
        val events = t.run("какие у тебя инструменты?").toList()
        assertTrue(events.any { it is AgentEvent.ToolStart && it.name == "list_tools" }, "a tool call streamed: $events")
        assertTrue(events.any { it is AgentEvent.ToolDone }, "and finished: $events")
        assertTrue(events.any { it is AgentEvent.TextDelta }, "the reply streamed as deltas")
        assertTrue(events.last() is AgentEvent.RunDone, "the run ended: ${events.last()}")

        val history = t.history()
        assertEquals(listOf(Role.User, Role.Assistant), history.map { it.role })
        assertEquals("какие у тебя инструменты?", history.first().text)
        assertTrue(t.conversations().items.isNotEmpty())
        assertTrue((t.meta()?.turns ?: 0) >= 1)

        // A second turn in the same conversation, in Markdown.
        val echo = t.run("привет").toList()
        assertTrue(echo.any { it is AgentEvent.TextDelta })
        assertEquals(4, t.history().size)
        session.remove(c.id)
    }

    @Test
    fun aPersonOutsideTheGroupIsRefusedInTheServersWords() = live { url ->
        val c = session.login(url, "viewer@openpost.io", "viewer").getOrThrow()
        val refused = assertFailsWith<AssistantException> { transportOf(c.id, "ru").status() }
        assertEquals(403, refused.status)
        assertTrue("OpenPost users" in refused.message.orEmpty(), refused.message)
        val en = assertFailsWith<AssistantException> { transportOf(c.id, "en").status() }
        assertTrue("ask an administrator" in en.message.orEmpty(), en.message)
        session.remove(c.id)
    }

    @Test
    fun aGoneDeviceTokenIsRefusedAsSignedOut() = live { url ->
        val c = session.login(url, "admin@openpost.io", "password").getOrThrow()
        val t = transportOf(c.id)
        assertTrue(t.status().ready)
        // The server forgets the device behind the app's back (the web's «Отключить»).
        val token = session.token(c.id)!!
        http.post("$url/api/mobile/auth/logout") { header("Authorization", "Bearer $token") }
        val gone = assertFailsWith<AssistantException> { t.status() }
        assertEquals(401, gone.status)
        assertTrue(gone.signedOut)
    }

    @Test
    fun theChatReachesTheAgentWithNoCookieAtAll() = live { url ->
        // What a browser build does: the device's token in a header, and nothing else.
        val c = session.login(url, "admin@openpost.io", "password").getOrThrow()
        val token = session.token(c.id)!!
        val bare = opHttpClient()
        val status = bare.get("$url/api/mobile/assistant/agent/status") { header("Authorization", "Bearer $token") }
        assertEquals(200, status.status.value)
        assertEquals(401, bare.get("$url/api/mobile/assistant/agent/status").status.value)
        session.remove(c.id)
    }
}
