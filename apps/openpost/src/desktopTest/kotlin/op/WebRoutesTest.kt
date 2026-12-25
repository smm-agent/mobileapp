package op

import kotlinx.datetime.LocalDate
import openpost.contract.WebTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class WebRoutesTest {
    private val server = "https://openpost.m42.cx"
    private val pid = "11111111-1111-4111-8111-111111111111"
    private val pubId = "22222222-2222-4222-8222-222222222222"
    private val vid = "33333333-3333-4333-8333-333333333333"
    private val revId = "44444444-4444-4444-8444-444444444444"
    private val mediaId = "55555555-5555-4555-8555-555555555555"

    @Test
    fun mapsRoutesToCanonicalWebUrlsWithRevisionUuid() {
        val pubRoute = Route.Pub("c1", pid, pubId, vid)
        assertEquals(
            "$server/project/$pid/publication/$pubId/variant/$vid",
            WebRoutes.url(pubRoute, server),
        )
        assertEquals(
            "$server/project/$pid/publication/$pubId/variant/$vid/revision/$revId/history",
            WebRoutes.url(pubRoute.copy(view = "history", v = 3), server, revId = revId),
        )
        assertEquals(
            "$server/project/$pid/tasks?view=board&status=failed",
            WebRoutes.url(Route.Tasks("c1", pid, f = "failed", view = "board"), server),
        )
        assertEquals(
            "$server/project/$pid/media/media-file/$mediaId",
            WebRoutes.url(Route.Media("c1", pid, item = mediaId), server),
        )
        assertEquals(
            "$server/project/$pid/accounts?section=audiences",
            WebRoutes.url(Route.Section("c1", pid, "audiences"), server),
        )
        assertEquals(
            "$server/agents",
            WebRoutes.url(Route.Section("c1", pid, "agents"), server),
        )
    }

    @Test
    fun parsesRevIdFractionalTimeMediaAndPublishedVariantRoutes() {
        val pub = assertIs<Route.Pub>(parseRoute("c/c1/p/$pid/pub/$pubId/$vid?view=history&revId=$revId", Route.Projects()))
        assertEquals(revId, pub.revId)
        assertEquals("history", pub.view)

        val edits = assertIs<Route.Edits>(parseRoute("c/c1/p/$pid/pub/$pubId/$vid/edits?t=12.5&revId=$revId", Route.Projects()))
        assertEquals(12.5, edits.t)
        assertEquals(revId, edits.revId)

        val marks = assertIs<Route.Marks>(parseRoute("c/c1/p/$pid/pub/$pubId/$vid/marks?media=$mediaId&mark=m1", Route.Projects()))
        assertEquals(mediaId, marks.media)
        assertEquals("m1", marks.mark)

        val published = assertIs<Route.PublishedVariant>(parseRoute("c/c1/p/$pid/published/variant/$vid", Route.Projects()))
        assertEquals(vid, published.variantId)

        val converted = assertIs<Route.PublishedVariant>(WebRoutes.toRoute(WebTarget.Published(server, pid, vid), "c1"))
        assertEquals(vid, converted.variantId)
    }

    @Test
    fun convertsCalendarDateAndOffsetsRoundTrip() {
        val today = LocalDate(2026, 12, 25)
        val offsets = calendarOffsets("2027-01-05", today)!!
        assertEquals(1 to 11, offsets)
        assertEquals("2027-01-05", calendarDateFromOffsets(offsets.first, offsets.second, today))
    }
}
