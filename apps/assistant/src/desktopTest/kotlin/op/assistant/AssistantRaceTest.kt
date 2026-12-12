package op.assistant

import cx.m42.superizer.app.AppId
import cx.m42.superizer.testing.FakeAppRuntime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import openpost.contract.AssistantConfig
import kotlin.test.assertEquals

/**
 * Found on a live panel (by the client this chat was ported from): «Новый диалог», then a message sent before the history of the new conversation came back —
 * the late history (empty) wiped the person's own message off the screen. A load older than a send keeps the screen.
 */
class AssistantRaceTest {

    private class SlowHistory(private val demo: DemoAssistantTransport) : AssistantTransport by demo {
        var gate: CompletableDeferred<Unit>? = null
        override suspend fun history(): List<ChatMessage> {
            val before = demo.history()
            gate?.await()
            return before
        }
        override fun run(message: String): Flow<AgentEvent> = demo.run(message)
    }

    @Test
    fun `nothing is sent while a new conversation is being made`() = runTest(UnconfinedTestDispatcher()) {
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val transport = SlowHistory(DemoAssistantTransport("Демо", "ru"))
        val instance = AssistantInstance(FakeAppRuntime(AppId("assistant"), scope), AssistantConfig(), testClient(), { transport }, "Ассистент")
        instance.onLaunch()
        instance.start()
        transport.gate = CompletableDeferred()
        instance.newConversation()
        assertEquals(true, instance.state.value.busy)
        instance.send("рано")
        assertEquals(emptyList(), instance.state.value.messages)
        transport.gate!!.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(false, instance.state.value.busy)
        instance.send("Привет")
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(Role.User, Role.Assistant), instance.state.value.messages.map { it.role })
        scope.cancel()
    }

    @Test
    fun `a history that comes after a send does not wipe the message`() = runTest(UnconfinedTestDispatcher()) {
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val runtime = FakeAppRuntime(AppId("assistant"), scope)
        val transport = SlowHistory(DemoAssistantTransport("Демо", "ru"))
        val instance = AssistantInstance(runtime, AssistantConfig(), testClient(), { transport }, "Ассистент")
        instance.onLaunch()
        instance.start()
        testScheduler.advanceUntilIdle()

        transport.gate = CompletableDeferred()
        instance.reload()
        instance.send("Привет")
        testScheduler.advanceUntilIdle()
        transport.gate!!.complete(Unit)
        testScheduler.advanceUntilIdle()

        val roles = instance.state.value.messages.map { it.role }
        assertEquals(listOf(Role.User, Role.Assistant), roles)
        assertEquals("Привет", instance.state.value.messages.first().text)
        scope.cancel()
    }
}

private fun kotlinx.coroutines.CoroutineScope.cancel() = (this.coroutineContext[kotlinx.coroutines.Job])?.cancel()
