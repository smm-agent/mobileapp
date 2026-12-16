package op

import openpost.contract.OpLinks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The door of a push: `openpost://app/openpost/notice?server=…&user=…&project=…[&pub=…][&variant=…][&task=…]` (layers/app-openpost-mobile-api). */
class NoticeLinkTest {
    private val q = mapOf("server" to "https://op.example.com", "user" to "7", "project" to "p1", "pub" to "u1", "variant" to "v1")

    @Test
    fun aNoticeIsThePublicationOnAConnectionNotYetNamed() {
        val at = OpLinks.noticeAt(q)!!
        assertEquals("c/~/p/p1/pub/u1/v1?server=https%3A//op.example.com&user=7", at)
        assertEquals(Route.Pub("~", "p1", "u1", "v1"), parseRoute(at, Route.Projects()))
    }

    @Test
    fun withoutAVariantItIsThePublication() {
        val at = OpLinks.noticeAt(q - "variant")!!
        assertEquals(Route.Pub("~", "p1", "u1", null), parseRoute(at, Route.Projects()))
    }

    @Test
    fun theServerAndThePersonAreReadBackDecoded() {
        assertEquals("https://op.example.com" to "7", noticeWho(OpLinks.noticeAt(q)))
        assertEquals("http://localhost:17280" to "3", noticeWho(OpLinks.noticeAt(q + ("server" to "http://localhost:17280") + ("user" to "3"))))
    }

    @Test
    fun aTaskEventOpensTheTaskEvenWithAPublication() {
        val withTask = q + ("task" to "t1")
        val at = OpLinks.noticeAt(withTask)!!
        assertEquals("c/~/p/p1/tasks/t1?server=https%3A//op.example.com&user=7", at)
        assertEquals(Route.Task("~", "p1", "t1"), parseRoute(at, Route.Projects()))
        assertEquals("https://op.example.com" to "7", noticeWho(at))
        // A task with no publication (an update_listing, a feedback check) opens just as well.
        assertEquals(Route.Task("~", "p1", "t1"), parseRoute(OpLinks.noticeAt(withTask - "pub" - "variant")!!, Route.Projects()))
    }

    @Test
    fun anythingElseNamesNobody() {
        assertNull(noticeWho(null))
        assertNull(noticeWho("c/abc12/p/p1/pub/u1"), "an ordinary route has its connection already")
        assertNull(noticeWho("c/~/p/p1/pub/u1"), "no server, no person")
        assertNull(OpLinks.noticeAt(q - "pub"), "nothing to open")
        assertNull(OpLinks.noticeAt(q - "pub" + ("task" to "")), "an empty task is no task")
        assertNull(OpLinks.noticeAt(q - "project"))
    }
}
