package transitglance.assembly

import transitglance.core.HttpGet
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Скачивание и файлы источников: что качается, сколько раз и куда пишется. */
class AssemblerTest {
    private val dataDir = createTempDirectory("tg-assembler").toFile()
    private val downloads = mutableListOf<String>()
    private val config = UserConfig(
        sources = listOf(SourceConfig.Gtfs(id = "skm", gtfsUrl = "https://example.org/gtfs.zip")),
        journeys = listOf(JourneyConfig("to-gdynia", "→ Gdynia", "Gdańsk Główny", "Gdynia Główna", "skm")),
    )

    private val gtfs: ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip ->
            mapOf(
                "agency.txt" to "agency_id,agency_timezone\nSKMT,Europe/Warsaw\nKM,Europe/Warsaw\n",
                "stops.txt" to "stop_id,stop_name,stop_lat,stop_lon,parent_station\n10,Gdańsk Główny,54.36,18.64,\n20,Gdynia Główna,54.52,18.53,\n",
                "routes.txt" to "route_id,agency_id,route_short_name\nS,SKMT,S1\n",
                "trips.txt" to "trip_id,route_id,service_id,trip_headsign\nT1,S,W,Gdynia\n",
                "stop_times.txt" to "trip_id,stop_sequence,stop_id,arrival_time,departure_time\nT1,1,10,08:00:00,08:00:00\nT1,5,20,08:15:00,08:15:00\n",
                "calendar_dates.txt" to "date,service_id,exception_type\n20261216,W,1\n20261230,W,1\n",
            ).forEach { (name, content) -> zip.putNextEntry(ZipEntry(name)); zip.write(content.toByteArray()); zip.closeEntry() }
        }
    }.toByteArray()

    private fun live(tripAgency: String, delayedTo: String) = """{"trip_updates":[{"trip_id":"T1","start_date":"2026-12-16","agency_id":"$tripAgency",
        "stop_times":[{"stop_sequence":1,"departure":"2026-12-16T$delayedTo:00+01:00"}]}]}"""

    private fun assembler(config: UserConfig, http: HttpGet = HttpGet { url, _ -> downloads += url; gtfs.inputStream() }) = Assembler(
        config, Environment(dataDir, http, Clock.fixed(Instant.parse("2026-12-16T05:00:00Z"), ZoneId.of("Europe/Warsaw"))),
    )

    @Test
    fun `new label does not download the archive again`() {
        assembler(config).updateStaleTimetables()
        val renamed = config.copy(journeys = config.journeys.map { it.copy(label = "домой") })

        assembler(renamed).updateStaleTimetables()

        assertEquals(1, downloads.size)
        assertEquals("домой", assembler(renamed).engine().glance().journeys.single().journey.label)
    }

    @Test
    fun `source id from a foreign config cannot leave the data directory`() {
        val outside = File(dataDir.parentFile, "config-${dataDir.name}.json").apply { writeText("мой конфиг") }
        val id = "x/../../${outside.nameWithoutExtension}"
        val foreign = config.copy(
            sources = listOf(SourceConfig.Gtfs(id = id, gtfsUrl = "https://example.org/gtfs.zip")),
            journeys = config.journeys.map { it.copy(source = id) },
        )

        assembler(foreign).updateTimetable()

        assertEquals("мой конфиг", outside.readText())
        assertEquals(dataDir.canonicalFile, assembler(foreign).timetableFile(foreign.sources.single() as SourceConfig.Gtfs).canonicalFile.parentFile)
        assertTrue(assembler(foreign).engine().glance().journeys.single().departures.isNotEmpty())
        outside.delete()
    }

    @Test
    fun `profiles with different live settings do not share delays`() {
        val http = HttpGet { url, _ ->
            when (url) {
                "https://a" -> live("SKMT", "08:02").byteInputStream()
                "https://b" -> live("SKMT", "08:07").byteInputStream()
                else -> gtfs.inputStream()
            }
        }
        val twoFeeds = config.copy(
            profiles = listOf("a", "b").map { ProfileConfig(it, adjusters = listOf(AdjusterConfig.Live(enabled = true, url = "https://$it"))) },
        )
        assembler(twoFeeds, http).updateTimetable()

        val delays = listOf("a", "b").map { assembler(twoFeeds, http).engine(it).glance().journeys.single().departures.single().delay.toMinutes() }

        assertEquals(listOf(2L, 7L), delays)
    }

    @Test
    fun `mobile network with wifi only delays is not called offline`() {
        assembler(config).updateTimetable()
        downloads.clear()
        val wifiOnly = config.copy(adjusters = listOf(Defaults.live.copy(enabled = true)))
        fun problems(isOnline: Boolean) = Assembler(
            wifiOnly,
            Environment(
                dataDir, { url, _ -> downloads += url; gtfs.inputStream() }, Clock.fixed(Instant.parse("2026-12-16T05:00:00Z"), ZoneId.of("Europe/Warsaw")),
                isOnWifi = { false }, isOnline = { isOnline },
            ),
        ).engine().glance().hints.map { it.code }.filter { it.startsWith("live-") }

        assertEquals(listOf("live-wifi-only"), problems(isOnline = true))
        assertEquals(listOf("live-offline"), problems(isOnline = false))
        assertEquals(emptyList(), downloads)
    }

    @Test
    fun `negative number of rows from json shows one departure instead of an error`() {
        assembler(config).updateTimetable()
        val typo = config.copy(display = DisplayConfig(departuresPerJourney = -1))

        assertEquals(1, assembler(typo).engine().glance().journeys.single().departures.size)
    }

    @Test
    fun `missing stop is not worth another download, missing network is`() {
        val noStop = config.copy(journeys = config.journeys.map { it.copy(to = "Hel") })

        val wrongConfig = assertFailsWith<UpdateFailedException> { assembler(noStop).updateTimetable() }
        val noNetwork = assertFailsWith<UpdateFailedException> { assembler(config) { _, _ -> throw IOException("нет связи") }.updateTimetable() }

        assertFalse(wrongConfig.canRetry)
        assertTrue("Hel" in wrongConfig.message!!)
        assertTrue(noNetwork.canRetry)
    }

    @Test
    fun `screen and background job updating at once download one archive`() {
        val slow = HttpGet { url, _ -> synchronized(downloads) { downloads += url }; Thread.sleep(200); gtfs.inputStream() }

        val failures = java.util.Collections.synchronizedList(mutableListOf<Throwable>())
        (1..3).map {
            thread { runCatching { assembler(config, slow).updateStaleTimetables() }.onFailure { failures += it } }
        }.forEach { it.join() }

        assertEquals(emptyList(), failures)
        assertEquals(1, downloads.size)
    }

    @Test
    fun `changed stops keep the old label until the new timetable is downloaded`() {
        assembler(config).updateTimetable()
        val reversed = config.copy(journeys = listOf(JourneyConfig("to-gdynia", "→ Gdańsk", "Gdynia Główna", "Gdańsk Główny", "skm")))

        assertEquals("→ Gdynia", assembler(reversed).engine().glance().journeys.single().journey.label)
    }
}
