package op.assistant

import kotlinx.serialization.builtins.ListSerializer
import openpost.contract.OpConnection
import openpost.data.MemorySessionStore
import openpost.data.MobileApi
import openpost.data.OpClient
import openpost.data.OpJson
import openpost.data.Session
import openpost.data.opHttpClient

/**
 * The shell's client as an app sees it: [connections] signed-in servers (`c1`, `c2`, …, titled «Сервер 1», …),
 * each with a device token. Nothing here talks to a server: the chat on these runs on a canned transport.
 */
internal fun testClient(server: String = "https://post.example", connections: Int = 1): OpClient {
    val store = MemorySessionStore()
    val list = (1..connections).map { OpConnection(id = "c$it", title = "Сервер $it", color = "blue", server = server, signedIn = true) }
    store.list = OpJson.encodeToString(ListSerializer(OpConnection.serializer()), list)
    list.forEach { store.tokens[it.id] = "opm_test_${it.id}" }
    val http = opHttpClient()
    return OpClient(Session(store, MobileApi(http), "Test", "test"), http)
}

/** A chat on the canned transport, and how many times a transport was asked for. */
internal class CannedTransports(private val transport: () -> AssistantTransport = { DemoAssistantTransport("Демо", "ru") }) : AssistantTransports {
    var opened = 0
    var closed = 0
    override fun open(lang: String) = AssistantTransports.Opened(
        factory = { opened++; transport() },
        close = { closed++ },
    )
}
