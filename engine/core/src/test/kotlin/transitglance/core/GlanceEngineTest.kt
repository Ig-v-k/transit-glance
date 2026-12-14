package transitglance.core

import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class GlanceEngineTest {
    private val zone = ZoneId.of("Europe/Warsaw")
    private val now = ZonedDateTime.of(2026, 12, 14, 8, 0, 0, 0, zone)
    private val przymorze = Stop("A", "Przymorze", null)
    private val srodmiescie = Stop("B", "Śródmieście", null)
    private val journey = Journey("to-center", "-> Śródmieście", przymorze, srodmiescie)

    private fun departureAt(hour: Int, minute: Int, tripId: String) = Departure(
        journeyId = journey.id,
        trip = TripRef(tripId, now.toLocalDate(), 1, 5),
        line = "S",
        headsign = "Gdańsk Śródmieście",
        scheduledDeparture = now.withHour(hour).withMinute(minute),
        scheduledArrival = now.withHour(hour).withMinute(minute).plusMinutes(15),
    )

    private val timetable = object : TimetableSource {
        override fun journeys() = listOf(journey)
        override fun departures(journey: Journey, from: ZonedDateTime, until: ZonedDateTime) = listOf(
            departureAt(7, 55, "late"),
            departureAt(8, 5, "next"),
            departureAt(8, 12, "after"),
            departureAt(8, 20, "third"),
        ).filter { departure -> !departure.scheduledDeparture.isBefore(from) && !departure.scheduledDeparture.isAfter(until) }

        override fun status() = TimetableStatus(LocalDate.MIN, LocalDate.MAX, null, "fake")
    }

    private fun engine(adjusters: List<DepartureAdjuster> = emptyList(), count: Int = 2) = GlanceEngine(
        timetable = timetable,
        selector = object : JourneySelector {
            override fun select(journeys: List<Journey>, context: GlanceContext) = journeys
        },
        adjusters = adjusters,
        hintProviders = emptyList(),
        locationProvider = { null },
        clock = Clock.fixed(now.toInstant(), zone),
        settings = EngineSettings(departuresPerJourney = count, zone = zone),
    )

    @Test
    fun `shows nearest departures not yet gone`() {
        val board = engine().glance()

        assertEquals(listOf("next", "after"), board.journeys.single().departures.map { it.trip.tripId })
    }

    @Test
    fun `delayed train scheduled in the past is still shown`() {
        val delayLateTrainByTenMinutes = object : DepartureAdjuster {
            override val id = "test"
            override fun adjust(departures: List<Departure>, context: GlanceContext) = AdjustResult(
                departures.map { departure ->
                    if (departure.trip.tripId == "late") departure.withAdjustment(Adjustment("test", Duration.ofMinutes(10)))
                    else departure
                },
            )
        }

        val board = engine(listOf(delayLateTrainByTenMinutes), count = 3).glance()

        assertEquals(listOf("late", "next", "after"), board.journeys.single().departures.map { it.trip.tripId })
    }
}
