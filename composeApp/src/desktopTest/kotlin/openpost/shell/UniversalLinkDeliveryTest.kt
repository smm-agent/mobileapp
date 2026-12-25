package openpost.shell

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import op.media.DesktopLinkHooks
import openpost.contract.OpApps
import openpost.contract.OpConnection
import openpost.contract.OpLinks
import openpost.contract.WebLinks
import openpost.data.MemorySessionStore
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UniversalLinkDeliveryTest {
    private val server = "https://openpost.m42.cx"
    private val pid = "11111111-1111-4111-8111-111111111111"
    private val pubId = "22222222-2222-4222-8222-222222222222"
    private val vid = "33333333-3333-4333-8333-333333333333"
    private val revId = "44444444-4444-4444-8444-444444444444"
    private val noteId = "55555555-5555-4555-8555-555555555555"
    private val mediaId = "66666666-6666-4666-8666-666666666666"

    private fun makeHost(connections: List<OpConnection>): Pair<OpenPostHost, CoroutineScope> {
        val store = MemorySessionStore().apply {
            list = Json.encodeToString(connections)
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val host = OpenPostHost(scope, store, "Test", "desktop", debug = true)
        return host to scope
    }

    private fun queryMap(url: String): Map<String, String> =
        url.substringAfter('?', "")
            .split('&')
            .filter { '=' in it }
            .associate { kv ->
                kv.substringBefore('=') to WebLinks.decode(kv.substringAfter('='))
            }

    @AfterTest
    fun tearDown() {
        DesktopLinkHooks.reset()
    }

    @Test
    fun deliversSynchronouslyForSingleConnectionAcrossAllApps() {
        val (host, scope) = makeHost(
            listOf(OpConnection("c1", "Main", "blue", server, userId = "1", signedIn = true)),
        )
        try {
            // Cold start: route is set synchronously with zero awaits.
            host.deliver("$server/project/$pid/publication/$pubId/variant/$vid")
            val pubLink = host.superizer.route.route.value
            assertNotNull(pubLink)
            assertTrue(pubLink.startsWith("openpost://app/${OpApps.OpenPost}/${OpLinks.OPEN}?"))
            assertEquals("c/c1/p/$pid/pub/$pubId/$vid", queryMap(pubLink)["at"])

            // Warm start switch to VideoEditor with fractional t and revId.
            host.deliver("$server/project/$pid/publication/$pubId/variant/$vid/revision/$revId/note/$noteId?video=1&t=12.5")
            val videoLink = host.superizer.route.route.value!!
            assertTrue(videoLink.startsWith("openpost://app/${OpApps.VideoEditor}/${OpLinks.EDITS}?"))
            val videoCfg = OpLinks.videoEditorConfig(queryMap(videoLink))
            assertEquals("c1", videoCfg.conn)
            assertEquals(revId, videoCfg.revId)
            assertEquals(12.5, videoCfg.t)
            assertEquals(noteId, videoCfg.note)
            assertTrue(videoCfg.linked)

            // Warm start switch to PhotoEditor with image id.
            host.deliver("$server/project/$pid/publication/$pubId/variant/$vid/note/$noteId?tab=images&image=$mediaId")
            val photoLink = host.superizer.route.route.value!!
            assertTrue(photoLink.startsWith("openpost://app/${OpApps.PhotoEditor}/${OpLinks.MARKS}?"))
            val photoCfg = OpLinks.photoEditorConfig(queryMap(photoLink))
            assertEquals(mediaId, photoCfg.media)
            assertEquals(noteId, photoCfg.mark)

            // Warm start switch to Assistant with conversation id.
            host.deliver("$server/assistant?c=conv-7")
            val assistantLink = host.superizer.route.route.value!!
            assertTrue(assistantLink.startsWith("openpost://app/${OpApps.Assistant}/${OpLinks.CHAT}?"))
            val assistantCfg = OpLinks.assistantConfig(queryMap(assistantLink))
            assertEquals("c1", assistantCfg.conn)
            assertEquals("conv-7", assistantCfg.c)

            // Warm start back to OpenPost published variant resolver.
            host.deliver("$server/project/$pid/published/variant/$vid")
            val backLink = host.superizer.route.route.value!!
            assertTrue(backLink.startsWith("openpost://app/${OpApps.OpenPost}/${OpLinks.OPEN}?"))
            assertEquals("c/c1/p/$pid/published/variant/$vid", queryMap(backLink)["at"])
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun usesUnresolvedConnForMultipleActiveConnectionsOnSameServer() {
        val (host, scope) = makeHost(
            listOf(
                OpConnection("c1", "A", "blue", server, userId = "1", signedIn = true),
                OpConnection("c2", "B", "green", server, userId = "2", signedIn = true),
            ),
        )
        try {
            host.deliver("$server/project/$pid/review")
            val link = host.superizer.route.route.value!!
            assertTrue(link.startsWith("openpost://app/${OpApps.OpenPost}/${OpLinks.OPEN}?"))
            assertEquals("c/${OpLinks.UNRESOLVED}/p/$pid/review?server=${OpLinks.encode(server)}", queryMap(link)["at"])

            // Non-project route takes first active connection synchronously.
            host.deliver("$server/assistant?c=abc")
            val chatLink = host.superizer.route.route.value!!
            val chat = OpLinks.assistantConfig(queryMap(chatLink))
            assertEquals("c1", chat.conn)
            assertEquals("abc", chat.c)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun savesPendingLinkForUnconnectedServerAndPreservesAcrossQrConnect() {
        val (host, scope) = makeHost(emptyList())
        try {
            val link = "$server/project/$pid/publication/$pubId/variant/$vid"
            host.deliver(link)
            assertEquals(link, host.pendingLink.peek())
            val connectLink = host.superizer.route.route.value!!
            assertTrue(queryMap(connectLink)["at"]!!.startsWith("connect/password?server="))

            // Scanning QR openpost://connect must NOT drop pendingLink.
            host.deliver("openpost://connect?server=${OpLinks.encode(server)}&code=ABCD-1234")
            assertEquals(link, host.pendingLink.peek())
            val qrLink = host.superizer.route.route.value!!
            assertTrue(queryMap(qrLink)["at"]!!.startsWith("connect/manual?"))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun routesSignedOutServerToExistingConnectionWithoutDuplicate() {
        val (host, scope) = makeHost(
            listOf(OpConnection("existing-1", "Main", "blue", server, userId = "7", signedIn = false)),
        )
        try {
            val link = "$server/project/$pid/review"
            host.deliver(link)
            assertEquals(link, host.pendingLink.peek())
            val routed = host.superizer.route.route.value!!
            assertEquals("connections?item=existing-1", queryMap(routed)["at"])
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun opensWebOnlyAndLegacyNumericLinksInExternalBrowser() {
        val (host, scope) = makeHost(
            listOf(OpConnection("c1", "Main", "blue", server, userId = "1", signedIn = true)),
        )
        try {
            val notesUrl = "$server/project/$pid/notes?path=brief.md"
            host.deliver(notesUrl)
            assertEquals(notesUrl, DesktopLinkHooks.lastBrowserUrl)
            assertNull(host.superizer.route.route.value)

            val legacyUrl = "$server/project/12/publication/34"
            host.deliver(legacyUrl)
            assertEquals(legacyUrl, DesktopLinkHooks.lastBrowserUrl)
            assertNull(host.superizer.route.route.value)
        } finally {
            scope.cancel()
        }
    }
}
