package transitglance.live

import transitglance.core.Departure
import transitglance.core.GlanceContext
import transitglance.core.TripRef
import java.io.IOException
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
        "to-gdynia", TripRef(tripId, LocalDate.of(2026, 12, 14), 3, 7), "S1", "Gdynia Główna",
        now.withMinute(5), now.withMinute(20),
    )

    private fun adjuster(network: LiveNetwork = LiveNetwork.ALLOWED, calls: MutableList<String> = mutableListOf()) = LiveDelayAdjuster(
        LiveSettings(url = "https://live"),
        http = { url, _ -> calls += url; feed.byteInputStream() },
        cacheFile = Files.createTempDirectory("live").resolve("live.json").toFile(),
        clock = clock,
        network = { network },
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
        val result = adjuster(network = LiveNetwork.OFFLINE).adjust(listOf(departure("T1")), GlanceContext(now, null))

        assertEquals(Duration.ZERO, result.departures.single().delay)
        assertEquals("live-offline", result.problems.single().code)
    }

    @Test
    fun `failed download is tried once per glance and not repeated every minute`() {
        var attempts = 0
        val cacheFile = Files.createTempDirectory("live").resolve("live.json").toFile()

        fun glance(minutesLater: Long): List<String> {
            val moment = now.plusMinutes(minutesLater)
            // Движок собирается заново на каждый взгляд, а поездок на табло несколько.
            val adjuster = LiveDelayAdjuster(
                LiveSettings(url = "https://live"),
                http = { _, _ -> attempts++; throw IOException("нет связи") },
                cacheFile = cacheFile,
                clock = Clock.fixed(moment.toInstant(), zone),
            )
            return (1..2).flatMap { adjuster.adjust(listOf(departure("T1")), GlanceContext(moment, null)).problems.map { it.code } }.distinct()
        }

        assertEquals(listOf("live-failed"), glance(0))
        assertEquals(1, attempts, "две поездки — одна попытка")
        assertEquals(listOf("live-failed"), glance(1))
        assertEquals(1, attempts, "через минуту не повторяем")
        glance(3)
        assertEquals(2, attempts)
    }

    @Test
    fun `unreadable time of one stop does not lose the other delays`() {
        val broken = feed.replace("\"stop_times\":[", "\"stop_times\":[{\"stop_sequence\":1,\"departure\":\"скоро\"},{\"stop_sequence\":2,\"departure\":null},")
        val adjuster = LiveDelayAdjuster(
            LiveSettings(url = "https://live"), { _, _ -> broken.byteInputStream() },
            Files.createTempDirectory("live").resolve("live.json").toFile(), clock,
        )

        val result = adjuster.adjust(listOf(departure("T1")), GlanceContext(now, null))

        assertEquals(Duration.ofSeconds(150), result.departures.single().delay)
    }

    @Test
    fun `cache from the future is not fresh`() {
        val calls = mutableListOf<String>()
        val cacheFile = Files.createTempDirectory("live").resolve("live.json").toFile()

        for (moment in listOf(now.plusDays(1), now)) {
            LiveDelayAdjuster(LiveSettings(url = "https://live"), { url, _ -> calls += url; feed.byteInputStream() }, cacheFile, Clock.fixed(moment.toInstant(), zone))
                .adjust(listOf(departure("T1")), GlanceContext(moment, null))
        }

        assertEquals(2, calls.size, "часы телефона перевели назад")
    }
}
