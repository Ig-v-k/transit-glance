package transitglance.table

import transitglance.core.HttpGet
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TableTimetableSourceTest {
    private val zone = ZoneId.of("Europe/Warsaw")

    private val table = StopTable(
        operator = "Test PKS",
        dayTypes = mapOf(
            "weekdays" to DayType(listOf("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY")),
            "sundays" to DayType(listOf("SUNDAY"), onHolidays = true),
        ),
        notes = mapOf(
            "m" to TripNote(skip = listOf("12-31")),
            "NR" to TripNote(add = listOf("01-01")),
        ),
        patterns = listOf(
            TablePattern(
                line = "400", dayType = "weekdays",
                stops = listOf("Starogard Gd., „Polpharma”", "Pruszcz Gd., Matejki", "Kłodawa", "Gdańsk, D.A."),
                trips = listOf(
                    TableTrip("5:00 5:26 - 6:18"),
                    TableTrip("23:00 23:30 23:50 24:20", notes = listOf("m")),
                    TableTrip("7:00 - 7:40 8:00"),
                ),
            ),
            TablePattern(
                line = "400", dayType = "sundays",
                stops = listOf("Starogard Gd., „Polpharma”", "Pruszcz Gd., Matejki", "Gdańsk, D.A."),
                trips = listOf(TableTrip("9:00 9:30 10:00"), TableTrip("11:00 11:30 12:00", notes = listOf("NR"))),
            ),
        ),
    )

    private fun source() = TableTimetableSource(table, listOf(TableJourneySpec("bus-to-gdansk", "→ Gdańsk", "pruszcz gd matejki", "Gdansk D.A.")))
    private fun at(date: String, time: String) = ZonedDateTime.of(LocalDate.parse(date), java.time.LocalTime.parse(time), zone)

    @Test
    fun `stop names match without case diacritics and punctuation`() {
        val journey = source().journeys().single()

        assertEquals("Pruszcz Gd., Matejki", journey.from.name)
        assertEquals("Gdańsk, D.A.", journey.to.name)
    }

    @Test
    fun `weekday trips stopping at both stops in order`() {
        val source = source()
        val journey = source.journeys().single()

        val departures = source.departures(journey, at("2026-12-16", "00:00"), at("2026-12-16", "23:59"))

        assertEquals(listOf("05:26", "23:30"), departures.map { it.scheduledDeparture.toLocalTime().toString() })
        assertEquals(at("2026-12-17", "00:20"), departures[1].scheduledArrival)
        assertEquals("Gdańsk, D.A.", departures[0].headsign)
    }

    @Test
    fun `holiday on weekday uses holiday table and notes add or skip trips`() {
        val source = source()
        val journey = source.journeys().single()

        val newYear = source.departures(journey, at("2027-01-01", "00:00"), at("2027-01-01", "23:59"))
        val newYearEve = source.departures(journey, at("2026-12-31", "00:00"), at("2026-12-31", "23:59"))

        assertEquals(listOf("09:30", "11:30"), newYear.map { it.scheduledDeparture.toLocalTime().toString() })
        assertEquals(listOf("05:26"), newYearEve.map { it.scheduledDeparture.toLocalTime().toString() })
    }

    @Test
    fun `unknown stop gives readable error with similar names`() {
        val error = assertFailsWith<TableException> {
            TableTimetableSource(table, listOf(TableJourneySpec("x", "x", "Pruszcz", "Gdańsk, D.A.")))
        }

        assertTrue(error.message!!.contains("Pruszcz Gd., Matejki"), error.message)
    }

    @Test
    fun `invalid table is rejected on load`() {
        val broken = """{"operator":"X","dayTypes":{"weekdays":{"days":["MONDAY"]}},
            "patterns":[{"line":"1","dayType":"weekdays","stops":["A","B"],"trips":[{"times":"5:00"}]}]}"""

        assertFailsWith<TableException> { StopTable.parse(broken) }
    }

    @Test
    fun `polish holidays include easter and christmas eve since 2025`() {
        assertEquals(LocalDate.parse("2026-04-05"), PolishHolidays.easterSunday(2026))
        assertEquals(LocalDate.parse("2027-03-28"), PolishHolidays.easterSunday(2027))
        assertTrue(PolishHolidays.isHoliday(LocalDate.parse("2026-12-24")))
        assertFalse(PolishHolidays.isHoliday(LocalDate.parse("2024-12-24")))
        assertTrue(PolishHolidays.isHoliday(LocalDate.parse("2026-06-04")), "Boże Ciało 2026")
        assertFalse(PolishHolidays.isHoliday(LocalDate.parse("2026-12-16")))
    }

    @Test
    fun `remote table is downloaded validated and cached`() {
        val directory = kotlin.io.path.createTempDirectory("tg-table").toFile()
        val text = File(REAL_TABLE).readText()
        var downloads = 0
        val http = HttpGet { _, _ -> downloads++; text.byteInputStream() }
        val clock = Clock.fixed(Instant.now(), zone)
        val store = StopTableStore("https://example.org/pks.json", File(directory, "table.json"), http, { null }, Duration.ofDays(7), clock)

        assertFailsWith<TableMissingException> { store.load() }
        assertTrue(store.needsUpdate())
        store.update()

        assertFalse(store.needsUpdate())
        assertEquals("PKS Starogard Gdański S.A.", store.load().operator)
        assertEquals(1, downloads)
    }

    @Test
    fun `real PKS Starogard table gives Pruszcz Gd Matejki to Gdansk departures`() {
        val real = StopTable.parse(File(REAL_TABLE).readText())
        val source = TableTimetableSource(real, listOf(TableJourneySpec("bus-to-gdansk", "→ Gdańsk", "Pruszcz Gd., Matejki", "Gdańsk, D.A.")))
        val journey = source.journeys().single()

        val wednesday = source.departures(journey, at("2026-12-16", "00:00"), at("2026-12-16", "23:59"))
        val christmasEve = source.departures(journey, at("2026-12-24", "00:00"), at("2026-12-24", "23:59"))

        // Сверено с PDF: первые рейсы из Pruszcz Gd., Matejki — 401 в 5:22, 400 в 5:49.
        assertEquals("05:22" to "401", wednesday[0].scheduledDeparture.toLocalTime().toString() to wednesday[0].line)
        assertTrue(wednesday.any { it.line == "400" && it.scheduledDeparture.toLocalTime().toString() == "05:49" })
        assertTrue(wednesday.size >= 20, "рейсов в будний день: ${wednesday.size}")
        assertTrue(wednesday.map { it.line }.toSet().containsAll(listOf("400", "401")), wednesday.map { it.line }.toSet().toString())
        // 24.12 — праздник: воскресная таблица без рейсов с пометкой «m».
        assertTrue(christmasEve.isNotEmpty() && christmasEve.size < wednesday.size)
        assertTrue(real.stopNames().size > 150)
    }

    private companion object {
        const val REAL_TABLE = "../../data/tables/pks-starogard.json"
    }

    @Test
    fun `clock change does not move trips of that day`() {
        // Воскресенья перевода часов: весной 02:00 → 03:00, осенью 03:00 → 02:00. В таблице местное время.
        for (day in listOf("2027-03-28", "2026-10-25")) {
            val departures = source().departures(source().journeys().single(), at(day, "06:00"), at(day, "20:00"))

            assertEquals(listOf(at(day, "09:30"), at(day, "11:30")), departures.map { it.scheduledDeparture })
            assertEquals(at(day, "10:00"), departures.first().scheduledArrival)
        }
    }

    @Test
    fun `typo in dates, days, zone or holidays is found on load, not on that day`() {
        val typos = listOf(
            table.copy(notes = table.notes + ("x" to TripNote(skip = listOf("13-45")))),
            table.copy(notes = table.notes + ("x" to TripNote(add = listOf("easter+one")))),
            table.copy(dayTypes = table.dayTypes + ("x" to DayType(listOf("MONDEY")))),
            table.copy(validFrom = "01.01.2026"),
            table.copy(timeZone = "Europe/Warszawa"),
            table.copy(holidays = "PLN"),
        )

        typos.forEach { typo -> assertFailsWith<TableException>("$typo") { typo.validate() } }
        table.validate()
    }
}
