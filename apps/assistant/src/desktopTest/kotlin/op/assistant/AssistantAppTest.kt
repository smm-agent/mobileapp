@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package op.assistant

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import cx.m42.superizer.app.AppId
import openpost.contract.AssistantConfig
import openpost.contract.OpApps
import openpost.contract.OpConfigs
import openpost.contract.OpLinks
import openpost.data.OpClient
import cx.m42.superizer.testing.FakeAppRuntime
import cx.m42.superizer.testing.runAppTest
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The chat on a canned transport that streams the events a panel streams: suggestions, a tool call folded under
 * its name, the reply in Markdown, the conversations — and what the app says when the server will not open a
 * session of the panel at all.
 */
class AssistantAppTest {

    @Test
    fun `the manifest names the client service and the link, and speaks two languages`() {
        val manifest = AssistantApp().manifest
        assertEquals("assistant", manifest.id.value)
        assertEquals(OpApps.Assistant, manifest.id)
        assertEquals(setOf<Any>(OpClient.Key), manifest.requires.toSet<Any>())
        assertEquals(setOf(OpLinks.CHAT), manifest.deepLinks)
        assertEquals("OpenPost", manifest.metadata.category)
    }

    @Test
    fun `a message streams a reply with a tool call, and the conversation shows in the list`() {
        val transports = CannedTransports()
        runAppTest(app = AssistantApp(transports), prepare = { it.provide(OpClient.Key, testClient()) }) {
            ui.waitUntil(timeoutMillis = 5_000) { ui.onAllNodesWithTag("assistant:welcome").fetchSemanticsNodes().isNotEmpty() }
            assertShown("assistant:suggestion-0")

            type("assistant:input", "Какие у тебя инструменты?")
            click("assistant:send")
            ui.waitUntil(timeoutMillis = 5_000) { ui.onAllNodesWithTag("assistant:tool-list_tools").fetchSemanticsNodes().isNotEmpty() }
            ui.waitUntil(timeoutMillis = 5_000) { ui.onAllNodes(hasText("Демо:", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            assertShown("assistant:user")
            assertShown("assistant:send")

            click("assistant:tool-list_tools")
            ui.waitUntil(timeoutMillis = 2_000) { ui.onAllNodes(hasText(AssistantWords("ru").input)).fetchSemanticsNodes().isNotEmpty() }

            click("assistant:conversations")
            ui.waitUntil(timeoutMillis = 2_000) { ui.onAllNodesWithTag("assistant:conversation-demo-1").fetchSemanticsNodes().isNotEmpty() }
            click("assistant:new")
            ui.waitUntil(timeoutMillis = 2_000) { ui.onAllNodesWithTag("assistant:welcome").fetchSemanticsNodes().isNotEmpty() }
            click("assistant:conversations")
            ui.waitUntil(timeoutMillis = 2_000) { ui.onAllNodesWithTag("assistant:delete-demo-1").fetchSemanticsNodes().isNotEmpty() }
            click("assistant:conversation-demo-1")
            ui.waitUntil(timeoutMillis = 2_000) { ui.onAllNodesWithTag("assistant:reply").fetchSemanticsNodes().isNotEmpty() }
            // One transport — one session of the panel — for the whole chat.
            assertEquals(1, transports.opened)
        }
    }

    @Test
    fun `a page of a project opens in OpenPost, any other link in the browser`() {
        val pid = "11111111-1111-4111-8111-111111111111"
        val pubId = "22222222-2222-4222-8222-222222222222"
        val vid = "33333333-3333-4333-8333-333333333333"
        runAppTest(app = AssistantApp(CannedTransports()), prepare = { it.provide(OpClient.Key, testClient("https://post.example/")) }) {
            ui.waitUntil(timeoutMillis = 5_000) { ui.onAllNodesWithTag("assistant:welcome").fetchSemanticsNodes().isNotEmpty() }
            val chat = instance as AssistantInstance
            chat.open("/project/$pid/review")
            chat.open("/project/$pid/publication/$pubId/variant/$vid")
            chat.open("https://post.example/project/$pid/tasks")
            chat.open("/agents")
            chat.open("/project/7/review")
            chat.open("https://github.com/acme/repo/pull/7")
            chat.open("javascript:alert(1)")
            // Protocol-relative: would leave the server while looking like a path of it.
            chat.open("//evil.example/project/$pid/review")
            chat.open("tasks")
            // A link to another site never maps, even when its path looks like a project's.
            chat.open("https://evil.example/project/$pid/review")
            assertEquals(
                listOf(
                    "https://post.example/project/7/review",
                    "https://github.com/acme/repo/pull/7",
                    "https://evil.example/project/$pid/review",
                ),
                runtime.navigation.urls,
            )
            assertEquals(
                List(4) { OpApps.OpenPost },
                runtime.navigation.opened.map { it.first },
            )
            assertEquals(
                listOf("c/c1/p/$pid/review", "c/c1/p/$pid/pub/$pubId/$vid", "c/c1/p/$pid/tasks?view=list", "agents?c=c1"),
                runtime.navigation.opened.map { (_, config) -> OpConfigs.openPost.decode(config).getOrThrow().at },
            )
        }
    }

    @Test
    fun `a link names the conversation and the connection, and the chat opens that one`() {
        val seen = mutableListOf<String>()
        val transports = CannedTransports { RecordingTransport(DemoAssistantTransport("Демо", "ru"), seen) }
        runAppTest(
            app = AssistantApp(transports),
            config = OpConfigs.assistant(AssistantConfig(conn = "c2", c = "demo-1")),
            prepare = { it.provide(OpClient.Key, testClient(connections = 2)) },
        ) {
            ui.waitUntil(timeoutMillis = 5_000) { ui.onAllNodesWithTag("assistant:welcome").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(listOf("select:demo-1"), seen)
            // Two connections: the header says which server this is.
            assertEquals("Сервер 2", (instance as AssistantInstance).state.value.where)
        }
    }

    @Test
    fun `a link to a conversation the server does not have leaves the active one`() {
        val seen = mutableListOf<String>()
        val transports = CannedTransports { RecordingTransport(DemoAssistantTransport("Демо", "ru"), seen) }
        runAppTest(
            app = AssistantApp(transports),
            config = OpConfigs.assistant(AssistantConfig(conn = "nowhere", c = "gone")),
            prepare = { it.provide(OpClient.Key, testClient()) },
        ) {
            // The connection of another device is not here: the first signed-in one serves, and the stale id is dropped.
            ui.waitUntil(timeoutMillis = 5_000) { ui.onAllNodesWithTag("assistant:welcome").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(emptyList(), seen)
            // One connection: nothing to tell apart, so the header does not name the server.
            assertEquals(null, (instance as AssistantInstance).state.value.where)
        }
    }

    private fun refused(status: Int, lang: String, message: String = "", check: (AssistantState, OpClient) -> Unit) = runTest(UnconfinedTestDispatcher()) {
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val runtime = FakeAppRuntime(AppId("assistant"), scope).also { it.locale.langTag.value = lang }
        val client = testClient()
        val instance = AssistantInstance(runtime, AssistantConfig(), client, { RefusingTransport(status, message) }, "Assistant")
        instance.onLaunch()
        instance.start()
        testScheduler.advanceUntilIdle()
        check(instance.state.value, client)
        instance.dispose()
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    private val OpClient.signedIn: Boolean get() = session.connections.value.single().signedIn

    @Test
    fun `a refused device token signs the connection out`() = refused(401, "en") { state, client ->
        assertEquals(false, client.signedIn)
        assertEquals(AssistantWords("en").signedOut, state.error)
    }

    @Test
    fun `an account outside the group is told so, in the servers words when it has some`() {
        refused(403, "ru") { state, client ->
            assertEquals(true, client.signedIn)
            assertEquals(AssistantWords("ru").notAvailable, state.error)
            assertEquals(false, state.loading)
        }
        refused(403, "ru", message = "Ассистент вам не выдан — попросите администратора") { state, _ ->
            assertEquals("Ассистент вам не выдан — попросите администратора", state.error)
        }
    }

    @Test
    fun `an assistant switched off on the server is told so and stays signed in`() = refused(503, "en") { state, client ->
        assertEquals(true, client.signedIn)
        assertEquals(AssistantWords("en").off, state.error)
    }

    @Test
    fun `a server without the endpoint asks for an update`() = refused(404, "ru") { state, client ->
        assertEquals(true, client.signedIn)
        assertEquals(AssistantWords("ru").serverTooOld, state.error)
    }

    @Test
    fun `any other refusal is shown in the servers words and is not a sign-out`() = runTest(UnconfinedTestDispatcher()) {
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val client = testClient()
        val instance = AssistantInstance(FakeAppRuntime(AppId("assistant"), scope), AssistantConfig(), client, { RefusingTransport(502, "The assistant did not answer") }, "Assistant")
        instance.onLaunch()
        instance.start()
        testScheduler.advanceUntilIdle()
        assertEquals(true, client.signedIn)
        assertEquals("The assistant did not answer", instance.state.value.error)
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @Test
    fun `no connection to serve says so instead of failing`() = runTest(UnconfinedTestDispatcher()) {
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val client = testClient(connections = 0)
        val instance = AssistantInstance(FakeAppRuntime(AppId("assistant"), scope), AssistantConfig(), client, { error("never asked") }, "Assistant")
        instance.onLaunch()
        instance.start()
        testScheduler.advanceUntilIdle()
        assertEquals(AssistantWords("ru").noConnection + ". " + AssistantWords("ru").noConnectionHint, instance.state.value.error)
        assertEquals(false, instance.state.value.loading)
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @Test
    fun `the words exist in both languages, and anything but Russian reads English`() {
        val ru = AssistantWords("ru")
        val en = AssistantWords("en")
        assertEquals(false, ru.notAvailable == en.notAvailable)
        assertEquals(false, ru.off == en.off)
        assertEquals(false, ru.serverTooOld == en.serverTooOld)
        assertEquals(false, ru.newConversation == en.newConversation)
        assertEquals(en.send, AssistantWords("de-DE").send)
        assertEquals(ru.send, AssistantWords("ru-RU").send)
    }
}

/** Remembers what the chat asked of the conversations, in order. */
private class RecordingTransport(private val demo: DemoAssistantTransport, private val seen: MutableList<String>) : AssistantTransport by demo {
    override suspend fun select(id: String) {
        seen += "select:$id"
        demo.select(id)
    }
}

/** The server's door says no, as it does on the first call of a chat (`status`). */
private class RefusingTransport(private val status: Int, private val message: String) : AssistantTransport by DemoAssistantTransport("Демо", "ru") {
    override suspend fun status(): AgentStatus = throw AssistantException(status, message)
}
