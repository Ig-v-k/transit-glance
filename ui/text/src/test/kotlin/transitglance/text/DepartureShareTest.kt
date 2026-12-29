package transitglance.text

import transitglance.core.Adjustment
import transitglance.core.Board
import transitglance.core.Departure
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

class DepartureShareTest {
    private val now = ZonedDateTime.of(2026, 12, 29, 23, 50, 0, 0, ZoneId.of("Europe/Warsaw"))
    private val journey = Journey("to-gdynia", "→ Gdynia", Stop("G", "Gdańsk Główny", null), Stop("Y", "Gdynia Główna", null))

    private fun departure(line: String = "S1") =
        Departure(journey.id, TripRef("T1", now.toLocalDate(), 1, 2), line, "", now.plusMinutes(5), now.plusMinutes(29))

    private fun board(vararg departures: Departure) =
        Board(now, listOf(JourneyBoard(journey, departures.toList())), emptyList(), TimetableStatus(null, null, null, "test"))

    @Test
    fun `message says line, date, stops and both times`() {
        val share = DepartureShareFormatter.departures(listOf(board(departure()))).single()

        assertEquals("29.12, S1: Gdańsk Główny 23:55 → Gdynia Główna 00:19", share.message)
        assertEquals("→ Gdynia   23:55 – 00:19", share.label)
    }

    @Test
    fun `delay moves times and the date over midnight`() {
        val late = departure().withAdjustment(Adjustment("live", Duration.ofMinutes(6)))

        assertEquals("30.12, S1: Gdańsk Główny 00:01 → Gdynia Główna 00:25", DepartureShareFormatter.departures(listOf(board(late))).single().message)
    }

    @Test
    fun `departure without line has no empty place for it`() {
        assertEquals("29.12: Gdańsk Główny 23:55 → Gdynia Główna 00:19", DepartureShareFormatter.departures(listOf(board(departure(line = "")))).single().message)
    }

    @Test
    fun `same departure in two profiles is listed once`() {
        assertEquals(1, DepartureShareFormatter.departures(listOf(board(departure()), board(departure()))).size)
    }
}
