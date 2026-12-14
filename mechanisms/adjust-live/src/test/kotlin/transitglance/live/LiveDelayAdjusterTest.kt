package transitglance.live

import transitglance.core.Departure
import transitglance.core.GlanceContext
import transitglance.core.TripRef
import java.nio.file.Files
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class LiveDelayAdjusterTest {
    private val zone = ZoneId.of("Europe/Warsaw")
    private val now = ZonedDateTime.of(2026, 12, 14, 8, 0, 0, 0, zone)
    private val clock = Clock.fixed(now.toInstant(), zone)
    private val feed = """
        {"timestamp":"2026-12-14T07:59:00+01:00","trip_updates":[
          {"trip_id":"T1","start_date":"2026-12-14","agency_id":"SKMT","stop_times":[
            {"stop_sequence":3,"arrival":"2026-12-14T08:06:00+01:00","departure":"2026-12-14T08:07:30+01:00"}]}]}
    """.trimIndent()

    private fun departure(tripId: String) = Departure(
        "to-center", TripRef(tripId, LocalDate.of(2026, 12, 14), 3, 7), "S1", "Gdańsk Śródmieście",
        now.withMinute(5), now.withMinute(20),
    )

    private fun adjuster(networkAllowed: Boolean = true, calls: MutableList<String> = mutableListOf()) = LiveDelayAdjuster(
        LiveSettings(url = "https://live"),
        http = { url, _ -> calls += url; feed.byteInputStream() },
        cacheFile = Files.createTempDirectory("live").resolve("live.json").toFile(),
        clock = clock,
        canUseNetwork = { networkAllowed },
    )

    @Test
    fun `applies live delay to matching trip only`() {
        val result = adjuster().adjust(listOf(departure("T1"), departure("T2")), GlanceContext(now, null))

        assertEquals(Duration.ofSeconds(150), result.departures[0].delay)
        assertEquals(Duration.ZERO, result.departures[1].delay)
    }

    @Test
    fun `downloads once within cache ttl`() {
        val calls = mutableListOf<String>()
        val adjuster = adjuster(calls = calls)

        adjuster.adjust(listOf(departure("T1")), GlanceContext(now, null))
        adjuster.adjust(listOf(departure("T1")), GlanceContext(now, null))

        assertEquals(1, calls.size)
    }

    @Test
    fun `without network reports offline and keeps schedule`() {
        val result = adjuster(networkAllowed = false).adjust(listOf(departure("T1")), GlanceContext(now, null))

        assertEquals(Duration.ZERO, result.departures.single().delay)
        assertEquals("live-offline", result.problems.single().code)
    }
}
