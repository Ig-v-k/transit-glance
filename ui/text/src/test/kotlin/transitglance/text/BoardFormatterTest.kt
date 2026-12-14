package transitglance.text

import transitglance.core.Board
import transitglance.core.Departure
import transitglance.core.Hint
import transitglance.core.Journey
import transitglance.core.JourneyBoard
import transitglance.core.Stop
import transitglance.core.TimetableStatus
import transitglance.core.TripRef
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class BoardFormatterTest {
    private val now = ZonedDateTime.of(2026, 12, 14, 12, 50, 0, 0, ZoneId.of("Europe/Warsaw"))
    private val journey = Journey("to-center", "→ Śródmieście", Stop("P", "P", null), Stop("S", "S", null))
    private val departure = Departure(
        journey.id, TripRef("T1", now.toLocalDate(), 1, 2), "S1", "S", now.plusMinutes(9), now.plusMinutes(24),
    )
    private val board = Board(
        now, listOf(JourneyBoard(journey, listOf(departure))),
        listOf(Hint("leave-in", journey.id, "T1", mapOf("minutes" to "7"))),
        TimetableStatus(null, null, null, "test"),
    )

    @Test
    fun `wide widget uses full texts`() {
        val text = BoardFormatter("ru", CountdownStyle.LONG).format(board).journeys.single()

        assertEquals(listOf("Выходи через 7 мин"), text.notes)
        assertEquals("через 9 мин", text.lines.single().countdown)
    }

    @Test
    fun `narrow widget uses short texts`() {
        val text = BoardFormatter("ru", CountdownStyle.SHORT, compact = true).format(board).journeys.single()

        assertEquals(listOf("7 мин."), text.notes)
        assertEquals("9 мин", text.lines.single().countdown)
    }

    @Test
    fun `hint without short variant keeps full text in compact mode`() {
        val gapBoard = board.copy(hints = listOf(Hint("gap", journey.id, "T1", mapOf("minutes" to "40"))))

        val text = BoardFormatter("ru", compact = true).format(gapBoard).journeys.single()

        assertEquals(listOf("дальше перерыв 40 мин"), text.lines.single().notes)
    }
}
