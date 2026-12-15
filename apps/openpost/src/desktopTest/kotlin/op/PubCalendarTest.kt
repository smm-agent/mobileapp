package op

import kotlinx.datetime.LocalDate
import op.ui.screens.monthsBetween
import op.ui.screens.planDays
import openpost.data.ContentPlan
import openpost.data.PlanSchedule
import kotlin.test.Test
import kotlin.test.assertEquals

class PubCalendarTest {
    private val from = LocalDate(2026, 12, 1)
    private val until = LocalDate(2027, 1, 1)

    @Test
    fun aWeeklyPlanFallsOnItsWeekdaysFromItsStart() {
        // 2026-12-15 is a Tuesday; ISO 2 = Tuesday, 5 = Friday.
        val p = ContentPlan("p", schedule = PlanSchedule("weekly", "10:00", weekdays = listOf(2, 5)))
        assertEquals(
            listOf(15, 18, 22, 25, 29).map { LocalDate(2026, 12, it) },
            planDays(p, from, until, LocalDate(2026, 12, 15)),
        )
    }

    @Test
    fun dailyMonthlyInactiveAndCustom() {
        val start = LocalDate(2026, 12, 29)
        assertEquals(3, planDays(ContentPlan("d", schedule = PlanSchedule("daily")), from, until, start).size)
        assertEquals(listOf(LocalDate(2026, 12, 31), LocalDate(2027, 1, 31)), planDays(ContentPlan("m", schedule = PlanSchedule("monthly", monthDay = 31)), from, LocalDate(2027, 2, 15), start))
        assertEquals(emptyList(), planDays(ContentPlan("off", isActive = false, schedule = PlanSchedule("daily")), from, until, start))
        // A custom cron: only the server's next runs, and not before the start.
        val custom = ContentPlan("c", schedule = null, nextRuns = listOf("2026-12-20T12:00:00Z", "2026-12-30T12:00:00Z"))
        assertEquals(listOf(LocalDate(2026, 12, 30)), planDays(custom, from, until, start))
    }

    @Test
    fun monthsAcrossTheYear() {
        assertEquals(1, monthsBetween(LocalDate(2026, 12, 15), LocalDate(2027, 1, 2)))
        assertEquals(-12, monthsBetween(LocalDate(2026, 12, 15), LocalDate(2025, 12, 31)))
    }

    @Test
    fun theOldContentLinksLandInPublications() {
        val fb = Route.Home("c", "p")
        assertEquals(Route.Tasks("c", "p", view = "calendar", day = 3), parseRoute("c/c/p/p/content/month?day=3", fb))
        assertEquals(Route.Tasks("c", "p", pf = "help"), parseRoute("c/c/p/p/content/board?f=failed", fb))
        assertEquals(Route.Tasks("c", "p", pf = "out"), parseRoute("c/c/p/p/content/published", fb))
        val cal = Route.Tasks("c", "p", view = "calendar", month = -1, day = -20)
        assertEquals(cal, parseRoute(cal.path(), fb))
        assertEquals(Tab.Tasks, cal.tab)
    }
}
