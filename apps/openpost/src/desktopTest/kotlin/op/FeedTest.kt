package op

import openpost.data.AccountBrief
import openpost.data.PublicationInfo
import openpost.data.Variant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** «Лента»: the order it comes in, its filters, and the links of the feed and of the stories. */
class FeedTest {
    private fun item(
        id: String,
        pub: String,
        status: String,
        net: String = "telegram",
        project: String = "p1",
        conn: String = "c1",
        format: String = "post",
        waiting: String? = null,
        published: String? = null,
        at: String? = null,
    ) = FeedItem(
        conn,
        Variant(
            id = id, publicationId = pub, publication = PublicationInfo(pub, "Pub $pub", project), status = status, format = format,
            account = AccountBrief(id = "a-$net", name = net, socialNetwork = net), waitingSince = waiting, publishedAt = published, effectiveScheduledAt = at,
        ),
        "Project $project",
    )

    @Test
    fun everyItemIsKeptAndWhatWaitsComesFirst() {
        val items = listOf(
            item("v1", "u1", "published", published = "2026-12-20T10:00:00Z"),
            item("v2", "u2", "pending_review", waiting = "2026-12-21T10:00:00Z"),
            item("v3", "u3", "scheduled", at = "2026-12-23T10:00:00Z"),
            item("v4", "u4", "pending_review", waiting = "2026-12-19T10:00:00Z"),
            item("v5", "u5", "generating"),
        )
        val ranked = rankFeed(items)
        assertEquals(items.map { it.key }.toSet(), ranked.map { it.key }.toSet())
        assertEquals(items.size, ranked.size)
        // The longest-waiting first.
        assertEquals("v4", ranked.first().v.id)
    }

    @Test
    fun thePlatformsOfOnePublicationDoNotStandSideBySide() {
        val items = (1..4).map { item("a$it", "u1", "pending_review", net = "n$it", waiting = "2026-12-1${it}T10:00:00Z") } +
            (1..4).map { item("b$it", "u$it-other", "pending_review", waiting = "2026-12-2${it}T10:00:00Z") }
        val ranked = rankFeed(items)
        ranked.zipWithNext().forEach { (a, b) -> assertTrue(a.pubKey != b.pubKey, "${a.v.id} and ${b.v.id} are of one publication: ${ranked.map { it.v.id }}") }
    }

    @Test
    fun projectsTakeTurns() {
        val items = (1..3).map { item("x$it", "ux$it", "pending_review", project = "p1", waiting = "2026-12-0${it}T10:00:00Z") } +
            (1..3).map { item("y$it", "uy$it", "pending_review", project = "p2", waiting = "2026-12-1${it}T10:00:00Z") }
        val ranked = rankFeed(items)
        ranked.zipWithNext().forEach { (a, b) -> assertTrue(a.projectKey != b.projectKey, ranked.map { it.v.id }.toString()) }
    }

    @Test
    fun oneProjectAloneStillShowsAll() {
        val items = (1..5).map { item("v$it", "u1", "pending_review", net = "n$it") }
        assertEquals(5, rankFeed(items).size)
    }

    @Test
    fun theFilterTakesStatusFormatAndPlatform() {
        val items = listOf(
            item("v1", "u1", "published"),
            item("v2", "u2", "pending_review", format = "short"),
            item("v3", "u3", "pending_review", net = "vk"),
            item("v4", "u4", "rejected"),
        )
        assertEquals(listOf("v1", "v2", "v3"), filterFeed(items, null, null, null).map { it.v.id })
        assertEquals(listOf("v2", "v3"), filterFeed(items, "wait", null, null).map { it.v.id })
        assertEquals(listOf("v2"), filterFeed(items, null, "video", null).map { it.v.id })
        assertEquals(listOf("v3"), filterFeed(items, null, null, "vk").map { it.v.id })
        assertEquals(listOf("v1"), filterFeed(items, "out", null, null).map { it.v.id })
    }

    @Test
    fun aPostDecidedUnderTheFilterStaysThere() {
        val now = listOf(item("v1", "u1", "approved"), item("v2", "u2", "pending_review"), item("v3", "u3", "published"))
        val was = mapOf("c1:v1" to "pending_review", "c1:v2" to "pending_review", "c1:v3" to "published")
        assertEquals(listOf("v1", "v2"), filterFeed(now, "wait", null, null, was).map { it.v.id })
        // A post that comes back to wait (a new version) shows up under the filter too.
        assertEquals(listOf("v2"), filterFeed(now, "wait", null, null).map { it.v.id })
    }

    @Test
    fun theOrderHoldsWhileThePersonIsInTheFeed() {
        val first = listOf(item("v1", "u1", "pending_review"), item("v2", "u2", "pending_review"), item("v3", "u3", "published"))
        val kept = first.map { it.key }
        // v1 got approved, v9 is new: v1 stays in place with its new state, v9 goes on top, v2 went away.
        val again = listOf(item("v1", "u1", "approved"), item("v3", "u3", "published"), item("v9", "u9", "pending_review"))
        val next = keepOrder(kept, rankFeed(again))
        assertEquals(listOf("v9", "v1", "v3"), next.map { it.v.id })
        assertEquals("approved", next[1].v.status)
    }

    @Test
    fun siblingsAreTheOtherPlatformsOfThePublication() {
        val all = listOf(item("v1", "u1", "pending_review", net = "telegram"), item("v2", "u2", "published"), item("v3", "u1", "published", net = "vk"))
        assertEquals(listOf("v1", "v3"), siblingsOf(all[0], all).map { it.v.id })
        assertEquals(listOf("v3", "v1"), siblingsOf(all[2], all).map { it.v.id })
    }

    @Test
    fun storiesAreWhatWaitsLongestWaitingFirst() {
        val items = listOf(
            item("v1", "u1", "pending_review", waiting = "2026-12-21T10:00:00Z"),
            item("v2", "u2", "published"),
            item("v3", "u3", "pending_review", waiting = "2026-12-20T10:00:00Z"),
        )
        assertEquals(listOf("v3", "v1"), storiesOrder(items).map { it.v.id })
    }

    @Test
    fun theSameIdOnTwoServersIsTwoItems() {
        val a = item("v1", "u1", "pending_review", conn = "c1")
        val b = item("v1", "u1", "pending_review", conn = "c2")
        assertEquals(2, rankFeed(listOf(a, b)).size)
    }

    @Test
    fun feedLinksNameTheScope() {
        val fallback = Route.Projects()
        assertEquals("feed", Route.Feed().path())
        assertEquals(Route.Feed(), parseRoute("feed", fallback))
        val one = Route.Feed("c1", "p1", st = "wait", net = "vk")
        assertEquals("c/c1/p/p1/feed?st=wait&net=vk", one.path())
        assertEquals(one, parseRoute(one.path(), fallback))
        val sheet = Route.Feed(item = "v1", sheet = "magic")
        assertEquals(sheet, parseRoute(sheet.path(), fallback))
        assertTrue(Route.Feed().focused)
        assertEquals(Route.Summary, Route.Feed().parent("c1", "p1"))
        assertEquals(Route.Home("c1", "p1"), Route.Feed("c1", "p1").parent("c9", "p9"))
    }

    @Test
    fun storyLinksNameTheVariant() {
        val fallback = Route.Projects()
        val all = Route.Stories(null, null, "c2", "v7")
        assertEquals("stories/c/c2/variant/v7", all.path())
        assertEquals(all, parseRoute(all.path(), fallback))
        val one = Route.Stories("c1", "p1", "c1", "v7", sheet = "revise")
        assertEquals("c/c1/p/p1/stories/variant/v7?sheet=revise", one.path())
        assertEquals(one, parseRoute(one.path(), fallback))
        // Leafing through the stories is one screen: «back» leaves them at once.
        assertEquals(all.screen, all.copy(variant = "v8").screen)
        assertTrue(all.focused)
    }

    @Test
    fun aNewStartOpensTheFeedWithoutItsFilters() {
        val saved = AppState.Saved(Route.Feed("c1", "p1", st = "wait", net = "vk", item = "v1", sheet = "magic").path(), listOf("c/c1/p/p1/home"), "c1", "p1")
        assertEquals("c/c1/p/p1/feed", saved.afresh().route)
        assertEquals(saved.trail, saved.afresh().trail)
        val home = AppState.Saved("c/c1/p/p1/home?x=1")
        assertEquals(home, home.afresh())
    }
}
