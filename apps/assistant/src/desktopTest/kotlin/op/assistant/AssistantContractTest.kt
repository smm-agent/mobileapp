package op.assistant

import cx.m42.superizer.testing.AppContractTest
import cx.m42.superizer.testing.FakeAppRuntime
import openpost.data.OpClient

class AssistantContractTest : AppContractTest(AssistantApp(CannedTransports())) {
    override val configFixtures = listOf("""{}""", """{"conn":"c1"}""", """{"conn":"c1","c":"conversation-7"}""")
    override val stateFixtures = listOf("""{}""", """{"draft":"half a question"}""", """{"draft":{"old":"shape"}}""")

    override fun provideServices(runtime: FakeAppRuntime) {
        runtime.provide(OpClient.Key, testClient())
    }
}
