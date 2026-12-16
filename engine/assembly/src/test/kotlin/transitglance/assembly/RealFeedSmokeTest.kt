package transitglance.assembly

import transitglance.core.HttpGet
import java.io.File
import java.net.URL
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Дымовой тест на настоящих данных. Запускается только при заданной переменной
 * TG_REAL_GTFS = путь к скачанному polish_trains.zip (см. docs/DEVELOPMENT.md).
 * TG_REAL_LIVE=1 дополнительно включает живые опоздания из сети.
 */
class RealFeedSmokeTest {
    @Test
    fun `real feed gives departures for default journeys`() {
        val gtfsPath = System.getenv("TG_REAL_GTFS") ?: return
        val dataDir = Files.createTempDirectory("tg-real").toFile()
        val localZipUrl = File(gtfsPath).toURI().toString()
        val http = HttpGet { url, _ -> URL(url).openStream() }
        val config = Defaults.firstRun.copy(
            sources = listOf(SourceConfig.Gtfs(id = Defaults.SKM_SOURCE, gtfsUrl = localZipUrl)),
            adjusters = Defaults.firstRun.adjusters.map { adjuster ->
                if (adjuster is AdjusterConfig.Live) adjuster.copy(enabled = System.getenv("TG_REAL_LIVE") == "1") else adjuster
            },
        )
        val assembler = Assembler(config, Environment(dataDir, http))

        assembler.updateTimetable()
        val board = assembler.engine().glance()

        println("timetable: ${assembler.timetableFile(SourceConfig.Gtfs(id = Defaults.SKM_SOURCE)).length()} bytes")
        board.journeys.forEach { journeyBoard ->
            println(journeyBoard.journey.label)
            journeyBoard.departures.forEach { departure ->
                println("  ${departure.expectedDeparture.toLocalTime()} (${departure.delay.toMinutes()}) ${departure.line} ${departure.headsign}")
            }
        }
        println("hints: ${board.hints}")
        assertTrue(board.journeys.all { it.departures.isNotEmpty() })
    }
}
