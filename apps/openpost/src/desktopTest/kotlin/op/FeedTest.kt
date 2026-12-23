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
        assertEquals(listOf("v2", "v3"), filterFeed(items, null, null, null).map { it.v.id })
        assertEquals(listOf("v2", "v3"), filterFeed(items, "wait", null, null).map { it.v.id })
        assertEquals(listOf("v2"), filterFeed(items, null, "video", null).map { it.v.id })
        assertEquals(listOf("v3"), filterFeed(items, null, null, "vk").map { it.v.id })
        assertEquals(listOf("v1"), filterFeed(items, "out", null, null).map { it.v.id })
    }

    @Test
    fun aPostLeavesTheInboxAfterApproval() {
        val statuses = listOf("approved", "pending_review", "published", "changes_requested", "scheduled", "publishing", "rejected", "failed")
        val now = statuses.map { item(it, "pub-$it", it) }
        val was = now.filter { it.v.status != "failed" }.associate { it.key to "pending_review" }
        assertEquals(listOf("pending_review", "changes_requested", "failed"), filterFeed(now, null, null, null, was).map { it.v.id })
        assertEquals(listOf("pending_review", "changes_requested"), filterFeed(now, "wait", null, null, was).map { it.v.id })
        assertEquals(listOf("pending_review"), filterFeed(now, "wait", null, null).map { it.v.id })
        assertEquals(listOf("approved", "scheduled", "publishing"), filterFeed(now, "plan", null, null, was).map { it.v.id })
        assertEquals(listOf("published"), filterFeed(now, "out", null, null, was).map { it.v.id })
        assertEquals(FeedStatus.Inbox, FeedStatus.Waiting.loadStatus)
        assertEquals(FeedStatus.Planned, FeedStatus.of("plan").loadStatus)
    }

    @Test
    fun theOrderHoldsWhileThePersonIsInTheFeed() {
        val first = listOf(item("v1", "u1", "pending_review"), item("v2", "u2", "pending_review"), item("v3", "u3", "draft"))
        val kept = first.map { it.key }
        // v2 was approved. v1 and v3 keep their relative places and v9 goes on top.
        val again = listOf(item("v1", "u1", "changes_requested"), item("v3", "u3", "draft"), item("v9", "u9", "pending_review"))
        val next = keepOrder(kept, rankFeed(again))
        assertEquals(listOf("v9", "v1", "v3"), next.map { it.v.id })
        assertEquals("changes_requested", next[1].v.status)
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
    fun aStoryOpenedFromTheFeedGoesBackToIt() {
        val fallback = Route.Projects()
        val one = Route.Stories("c1", "p1", "c1", "v7", sheet = "magic", src = "feed")
        assertEquals("c/c1/p/p1/stories/variant/v7?src=feed&sheet=magic", one.path())
        assertEquals(one, parseRoute(one.path(), fallback))
        val all = Route.Stories(null, null, "c2", "v7", src = "feed")
        assertEquals("stories/c/c2/variant/v7?src=feed", all.path())
        assertEquals(all, parseRoute(all.path(), fallback))
        assertEquals(Route.Feed("c1", "p1"), one.parent("c9", "p9"))
        assertEquals(Route.Feed(), all.parent("c9", "p9"))
        // The feed's filter goes along, there and back.
        val videos = all.copy(fmt = "video", st = "wait", net = "tiktok")
        assertEquals("stories/c/c2/variant/v7?src=feed&st=wait&fmt=video&net=tiktok", videos.path())
        assertEquals(videos, parseRoute(videos.path(), fallback))
        assertEquals(Route.Feed(st = "wait", fmt = "video", net = "tiktok"), videos.parent("c9", "p9"))
        // A new start restores the default filter, on the same video.
        assertEquals(all.path(), AppState.Saved(videos.copy(sheet = "magic").path()).afresh().route)
        // The shelf's run and the feed's are kept apart, and so are the scopes and the filters; a page or a sheet is the same run.
        assertEquals(5, setOf(one, one.copy(src = null), all, all.copy(src = null), videos).map(::storyRunKey).toSet().size)
        assertEquals(storyRunKey(all), storyRunKey(all.copy(vconn = "c1", variant = "v8", sheet = "magic")))
    }

    @Test
    fun aRunMadeAnewIsTheFeedUnderTheLinksFilter() {
        val all = listOf(item("a", "u1", "pending_review", format = "short"), item("b", "u2", "published"), item("c", "u3", "scheduled", format = "short"), item("d", "u4", "scheduled"))
        val link = Route.Stories(null, null, "c1", "a", src = "feed", fmt = "video")
        assertEquals(filterFeed(rankFeed(all), null, "video", null).map { it.key }, makeRun(link, all).map { it.key })
        assertEquals(listOf("a"), makeRun(link.copy(fmt = null), all).map { it.v.id })
        assertEquals(listOf("c"), makeRun(link.copy(variant = "c", st = "plan"), all).map { it.v.id })
        assertEquals(listOf("b"), makeRun(link.copy(variant = "b", st = "out", fmt = null), all).map { it.v.id })
        // What the link names is there even when the filter passes it by.
        assertEquals(setOf("a", "b"), makeRun(link.copy(variant = "b"), all).map { it.v.id }.toSet())
        // The shelf's stories: only what waits.
        assertEquals(listOf("a"), makeRun(link.copy(src = null, fmt = null), all).map { it.v.id })
    }

    @Test
    fun whatIsLeafedThroughIsTheFeedAsItWasTapped() {
        val a = item("a", "u1", "pending_review")
        val b = item("b", "u2", "published")
        val a2 = item("a2", "u1", "pending_review")
        val shown = listOf(a, b, a2)
        assertEquals(shown, watchRun(shown, a, a))
        // The card was turned to another platform of its publication: that one opens in its place, nothing is lost.
        assertEquals(listOf(a2, b, a), watchRun(shown, a, a2))
        // That platform is filtered out of the feed: it still opens where the card was.
        assertEquals(listOf(a2, b), watchRun(listOf(a, b), a, a2))
    }

    @Test
    fun aLinkIsAskedForAgainBeforeItRunsOut() {
        val now = op.ui.kit.parseIsoMs("2026-12-23T10:00:00Z")!!
        assertTrue(linkHolds("2026-12-23T11:00:00Z", now))
        assertTrue(!linkHolds("2026-12-23T10:00:30Z", now))
        assertTrue(!linkHolds("2026-12-23T09:00:00Z", now))
        assertTrue(linkHolds(null, now))
    }

    @Test
    fun theClockOfAVideo() {
        assertEquals(listOf("0:00", "0:07", "1:23", "1:02:03"), listOf(-5L, 7_900L, 83_000L, 3_723_000L).map(::clock))
    }

    @Test
    fun aNewStartOpensTheFeedWithoutItsFilters() {
        val saved = AppState.Saved(Route.Feed("c1", "p1", st = "out", net = "vk", item = "v1", sheet = "magic").path(), listOf("c/c1/p/p1/home"), "c1", "p1")
        assertEquals("c/c1/p/p1/feed", saved.afresh().route)
        assertEquals(saved.trail, saved.afresh().trail)
        val home = AppState.Saved("c/c1/p/p1/home?x=1")
        assertEquals(home, home.afresh())
    }
}
