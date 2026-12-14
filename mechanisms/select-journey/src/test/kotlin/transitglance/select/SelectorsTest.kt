package transitglance.select

import transitglance.core.GeoPoint
import transitglance.core.GlanceContext
import transitglance.core.Journey
import transitglance.core.Stop
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class SelectorsTest {
    private val przymorze = Stop("P", "Przymorze", GeoPoint(54.4006, 18.5765))
    private val srodmiescie = Stop("S", "Śródmieście", GeoPoint(54.3466, 18.6442))
    private val toCenter = Journey("to-center", "->S", przymorze, srodmiescie)
    private val toHome = Journey("to-home", "->P", srodmiescie, przymorze)
    private val journeys = listOf(toCenter, toHome)

    private fun at(hour: Int, location: GeoPoint? = null) =
        GlanceContext(ZonedDateTime.of(2026, 12, 14, hour, 0, 0, 0, ZoneId.of("Europe/Warsaw")), location)

    @Test
    fun `time of day picks rule window and falls back to all`() {
        val selector = TimeOfDaySelector(listOf(
            TimeWindowRule(LocalTime.of(5, 0), LocalTime.of(13, 0), listOf("to-center")),
            TimeWindowRule(LocalTime.of(13, 0), LocalTime.of(23, 0), listOf("to-home")),
        ))

        assertEquals(listOf(toCenter), selector.select(journeys, at(8)))
        assertEquals(listOf(toHome), selector.select(journeys, at(17)))
        assertEquals(journeys, selector.select(journeys, at(2)))
    }

    @Test
    fun `nearest origin uses location and falls back without it`() {
        val selector = NearestOriginSelector(maxDistanceMeters = 1500.0)

        assertEquals(listOf(toHome), selector.select(journeys, at(8, GeoPoint(54.3480, 18.6430))))
        assertEquals(journeys, selector.select(journeys, at(8, null)))
        assertEquals(journeys, selector.select(journeys, at(8, GeoPoint(52.23, 21.01))))
    }
}
