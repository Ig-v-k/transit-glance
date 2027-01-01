package transitglance.assembly

import transitglance.core.HttpGet
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ProfilesAndCompactConfigTest {
    private val complexConfig = Defaults.firstRun.copy(
        journeys = Defaults.firstRun.journeys + listOf(
            JourneyConfig("bus-to-gdansk", "→ Gdańsk \"PKS\"", "Pruszcz Gd., Matejki", "Gdańsk, D.A.", Defaults.PKS_SOURCE),
            JourneyConfig("bus-from-gdansk", "→ Pruszcz", "Gdańsk, D.A.", "Pruszcz Gd., Matejki", Defaults.PKS_SOURCE),
        ),
        profiles = listOf(
            ProfileConfig("train", "Поезд", journeys = listOf(Defaults.TO_GDYNIA, Defaults.TO_GDANSK)),
            ProfileConfig(
                "bus", "Автобус PKS", journeys = listOf("bus-to-gdansk", "bus-from-gdansk"),
                display = DisplayConfig(departuresPerJourney = 2, lookaheadHours = 12, countdown = "minimal"),
                selector = SelectorConfig.Nearest(
                    1500.0,
                    SelectorConfig.TimeOfDay(
                        listOf(
                            TimeRuleConfig("04:00", "13:00", listOf("bus-to-gdansk"), listOf("MONDAY", "FRIDAY")),
                            TimeRuleConfig("13:00", "04:00", listOf("bus-from-gdansk")),
                        ),
                    ),
                ),
                adjusters = listOf(AdjusterConfig.Manual(minutes = -2, journeys = listOf("bus-to-gdansk"), from = "07:00", to = "09:00")),
                hints = listOf(HintConfig.LeaveIn(walkMinutes = mapOf("bus-to-gdansk" to 5L)), HintConfig.Gap(enabled = false, minutes = 45)),
            ),
            ProfileConfig("mixed", journeys = listOf(Defaults.TO_GDYNIA, "bus-to-gdansk"), hints = emptyList(), adjusters = emptyList()),
        ),
    )

    @Test
    fun `compact text round trip keeps every setting`() {
        for (config in listOf(Defaults.firstRun, complexConfig)) {
            val text = CompactConfig.format(config)

            assertEquals(config, CompactConfig.parse(text), text)
        }
    }

    @Test
    fun `compact text written by hand`() {
        val config = CompactConfig.parse(
            """
            source pks table builtin:pks-starogard   # автобусы
            journey bus-to-gdansk "Pruszcz Gd., Matejki" > "Gdańsk, D.A."
            rows 2
            gap 40
            profile bus "Автобус"
              countdown long
              refresh-button off
              leave-in bus-to-gdansk=6
            """.trimIndent(),
        )
        val bus = config.resolve(config.profile("bus"))

        assertEquals("→ Gdańsk, D.A.", config.journeys.single().label)
        assertEquals("pks", config.sourceOf(config.journeys.single()))
        assertEquals(DisplayConfig(departuresPerJourney = 2, countdown = "long", refreshButton = false), bus.display)
        assertEquals(listOf<HintConfig>(HintConfig.LeaveIn(walkMinutes = mapOf("bus-to-gdansk" to 6L))), bus.hints)
    }

    @Test
    fun `example from docs CONFIG md parses and round trips`() {
        val doc = File("../../docs/CONFIG.md").readText()
        val example = doc.substringAfter("## Компактный текст").substringAfter("```\n").substringBefore("```")

        val config = CompactConfig.parse(example)

        assertEquals(listOf("train", "bus"), config.profiles.map { it.id })
        assertEquals(config, CompactConfig.parse(CompactConfig.format(config)))
    }

    @Test
    fun `journey line appended after profiles still counts`() {
        val text = CompactConfig.format(complexConfig) + "\njourney extra pks \"Kłodawa\" > \"Gdańsk, D.A.\"\n"

        val config = CompactConfig.parse(text)

        assertEquals("extra", config.journeys.last().id)
        assertEquals(complexConfig.profiles, config.profiles)
    }

    @Test
    fun `profile order decides journey order on the board`() {
        val config = complexConfig.copy(profiles = listOf(ProfileConfig("p", journeys = listOf("bus-from-gdansk", "bus-to-gdansk"))))

        val board = assembler(config).engine("p").glance()

        assertEquals(listOf("bus-from-gdansk", "bus-to-gdansk"), board.journeys.map { it.journey.id })
    }

    @Test
    fun `compact text errors name the line`() {
        val error = assertFailsWith<CompactConfig.ParseException> {
            CompactConfig.parse("rows 3\nprofile p\n  journeys nowhere\n")
        }
        val badSelector = assertFailsWith<CompactConfig.ParseException> { CompactConfig.parse("\n\nselect sometimes") }

        assertTrue(error.message!!.contains("nowhere"))
        assertEquals(3, badSelector.lineNumber)
    }

    @Test
    fun `impossible time, day or count names the line`() {
        val lines = listOf("select time 25:00-13:00 a", "select time 07:00-13:00 a days=MON", "shift 2 07:00-09:75", "rows 0", "ahead -5")

        for (line in lines) {
            val error = assertFailsWith<CompactConfig.ParseException>(line) { CompactConfig.parse("language ru\n$line") }
            assertEquals(2, error.lineNumber, line)
        }
    }

    @Test
    fun `old config with single timetable still works`() {
        val old = """{"language":"pl","timetable":{"gtfsUrl":"https://example.org/a.zip","agencies":["SKMT"]},
            "journeys":[{"id":"a","label":"A","from":"X","to":"Y"}]}"""

        val config = UserConfig.parse(old)

        assertEquals("gtfs", config.sourceOf(config.journeys.single()))
        assertEquals("https://example.org/a.zip", (config.effectiveSources().single() as SourceConfig.Gtfs).gtfsUrl)
        assertEquals(listOf("a"), config.resolve(config.profile(null)).journeys.map { it.id })
        assertEquals(config, UserConfig.parse(UserConfig.format(config)))
    }

    @Test
    fun `bus profile works offline from builtin table and shows only its journeys`() {
        val assembler = assembler(complexConfig)

        val board = assembler.engine("bus").glance()

        // Без GPS nearest → time-of-day; утреннее правило только пн/пт, а сегодня среда → all.
        assertEquals(listOf("bus-to-gdansk", "bus-from-gdansk"), board.journeys.map { it.journey.id })
        assertTrue(board.journeys.all { it.departures.size == 2 }, "rows 2 из профиля")
        assertTrue(assembler.stopNames(Defaults.PKS_SOURCE).contains("Pruszcz Gd., Matejki"))
    }

    @Test
    fun `mixed profile needs the train timetable too`() {
        assertFailsWith<NoTimetableException> { assembler(complexConfig).engine("mixed") }
    }

    @Test
    fun `gtfs source without journeys is not downloaded`() {
        val busOnly = complexConfig.copy(journeys = complexConfig.journeys.filter { it.source == Defaults.PKS_SOURCE }, profiles = emptyList())
        val http = HttpGet { url, _ -> error("не должно качать $url") }

        assembler(busOnly, http).updateTimetable()
        assertTrue(assembler(busOnly, http).hasAllTimetables())
    }

    @Test
    fun `timetable downloaded before profiles is reused for the implicit gtfs source`() {
        val dataDir = createTempDirectory("tg-legacy").toFile()
        File(dataDir, "timetable.json").writeText("{}")
        val old = UserConfig.parse("""{"journeys":[{"id":"a","label":"A","from":"X","to":"Y"}]}""")

        val file = Assembler(old, Environment(dataDir, HttpGet { _, _ -> error("нет сети") })).timetableFile(SourceConfig.Gtfs())

        assertEquals("timetable-gtfs.json", file.name)
        assertTrue(file.exists() && !File(dataDir, "timetable.json").exists())
    }

    private fun assembler(config: UserConfig, http: HttpGet = HttpGet { url, _ -> error("нет сети: $url") }) = Assembler(
        config,
        Environment(
            dataDir = createTempDirectory("tg-profiles").toFile(),
            http = http,
            // Среда 2026-12-16, 06:00 по Варшаве.
            clock = Clock.fixed(Instant.parse("2026-12-16T05:00:00Z"), ZoneId.of("Europe/Warsaw")),
            openBuiltinTable = { name -> File("../../data/tables/$name.json").takeIf { it.exists() }?.inputStream() },
        ),
    )
}
