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
    private val gdanskMain = Stop("P", "Gdańsk Główny", GeoPoint(54.3556, 18.6440))
    private val gdyniaMain = Stop("S", "Gdynia Główna", GeoPoint(54.5200, 18.5300))
    private val toCenter = Journey("to-gdynia", "->S", gdanskMain, gdyniaMain)
    private val toHome = Journey("to-gdansk", "->P", gdyniaMain, gdanskMain)
    private val journeys = listOf(toCenter, toHome)

    private fun at(hour: Int, location: GeoPoint? = null) =
        GlanceContext(ZonedDateTime.of(2026, 12, 14, hour, 0, 0, 0, ZoneId.of("Europe/Warsaw")), location)

    @Test
    fun `time of day picks rule window and falls back to all`() {
        val selector = TimeOfDaySelector(listOf(
            TimeWindowRule(LocalTime.of(5, 0), LocalTime.of(13, 0), listOf("to-gdynia")),
            TimeWindowRule(LocalTime.of(13, 0), LocalTime.of(23, 0), listOf("to-gdansk")),
        ))

        assertEquals(listOf(toCenter), selector.select(journeys, at(8)))
        assertEquals(listOf(toHome), selector.select(journeys, at(17)))
        assertEquals(journeys, selector.select(journeys, at(2)))
    }

    @Test
    fun `nearest origin uses location and falls back without it`() {
        val selector = NearestOriginSelector(maxDistanceMeters = 1500.0)

        assertEquals(listOf(toHome), selector.select(journeys, at(8, GeoPoint(54.5190, 18.5310))))
        assertEquals(journeys, selector.select(journeys, at(8, null)))
        assertEquals(journeys, selector.select(journeys, at(8, GeoPoint(52.23, 21.01))))
    }

    @Test
    fun `rule about journeys of another profile does not leave the board empty`() {
        val selector = TimeOfDaySelector(listOf(
            TimeWindowRule(LocalTime.of(4, 0), LocalTime.of(13, 0), listOf("bus")),
            TimeWindowRule(LocalTime.of(4, 0), LocalTime.of(10, 0), listOf("to-gdansk")),
        ))

        assertEquals(listOf(toHome), selector.select(journeys, at(8)), "первое правило, которое подходит к поездкам профиля")
        assertEquals(journeys, selector.select(journeys, at(11)), "подходящих правил нет: запасной выбор")
    }
}
