package transitglance.hints

import transitglance.core.Board
import transitglance.core.Departure
import transitglance.core.GlanceContext
import transitglance.core.Journey
import transitglance.core.JourneyBoard
import transitglance.core.Stop
import transitglance.core.TimetableStatus
import transitglance.core.TripRef
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class HintsTest {
    private val now = ZonedDateTime.of(2026, 12, 14, 8, 0, 0, 0, ZoneId.of("Europe/Warsaw"))
    private val journey = Journey("to-gdynia", "->S", Stop("P", "P", null), Stop("S", "S", null))
    private val context = GlanceContext(now, null)

    private fun departure(minutesFromNow: Long, tripId: String) = Departure(
        journey.id, TripRef(tripId, now.toLocalDate(), 1, 2), "S1", "S",
        now.plusMinutes(minutesFromNow), now.plusMinutes(minutesFromNow + 15),
    )

    private fun board(vararg departures: Departure, validUntil: java.time.LocalDate? = null) = Board(
        now, listOf(JourneyBoard(journey, departures.toList())), emptyList(),
        TimetableStatus(null, validUntil, null, "test"),
    )

    @Test
    fun `leave-in skips departures you cannot reach`() {
        val hints = LeaveInHint(mapOf("to-gdynia" to Duration.ofMinutes(8)))
            .hints(board(departure(5, "too-soon"), departure(20, "ok")), context)

        assertEquals(listOf("unreachable" to "too-soon", "leave-in" to "ok"), hints.map { it.code to it.trip?.tripId })
        assertEquals("12", hints.last().args["minutes"])
    }

    @Test
    fun `gap warns about long pause after departure`() {
        val hints = GapHint(Duration.ofMinutes(30)).hints(board(departure(5, "a"), departure(10, "b"), departure(55, "c")), context)

        assertEquals(listOf("b"), hints.map { it.trip?.tripId })
    }

    @Test
    fun `freshness warns before timetable ends`() {
        val hints = TimetableFreshnessHint(3).hints(board(validUntil = now.toLocalDate().plusDays(2)), context)

        assertEquals("timetable-expiring", hints.single().code)
    }
}
