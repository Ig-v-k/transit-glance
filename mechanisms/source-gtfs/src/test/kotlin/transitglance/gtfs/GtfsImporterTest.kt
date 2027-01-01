package transitglance.gtfs

import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals

class GtfsImporterTest {
    private val zone = ZoneId.of("Europe/Warsaw")

    private fun gtfsZip(changes: Map<String, String> = emptyMap()): File {
        val files = mapOf(
            "agency.txt" to "agency_id,agency_name,agency_url,agency_timezone\nSKMT,SKM,https://x,Europe/Warsaw\nPR,PolRegio,https://y,Europe/Warsaw\n",
            "stops.txt" to """
                stop_id,stop_name,stop_lat,stop_lon,location_type,parent_station
                10,Gdańsk Główny,54.36,18.64,1,
                10_P1,Gdańsk Główny,54.36,18.64,0,10
                20,Gdynia Główna,54.52,18.53,1,
                20_P1,Gdynia Główna,54.52,18.53,0,20
            """.trimIndent() + "\n",
            "routes.txt" to "route_id,agency_id,route_short_name,route_long_name,route_type\nS,SKMT,S1,SKM,2\nP,PR,R,PolRegio,2\n",
            "trips.txt" to "trip_id,route_id,service_id,trip_headsign\nT1,S,W,Gdynia Główna\nT2,S,W,Gdynia\nT3,P,W,Elbląg\nT4,S,W,Gdynia Główna\n",
            "stop_times.txt" to """
                trip_id,stop_sequence,stop_id,arrival_time,departure_time,platform
                T1,1,10_P1,08:00:00,08:00:30,1
                T1,5,20_P1,08:15:00,08:15:30,1
                T2,1,20_P1,09:00:00,09:00:30,2
                T2,5,10_P1,09:15:00,09:15:30,2
                T3,1,10_P1,08:30:00,08:30:00,
                T3,2,20_P1,08:40:00,08:40:00,
                T4,1,10_P1,24:10:00,24:10:00,
                T4,2,20_P1,24:25:00,24:25:00,
            """.trimIndent() + "\n",
            "calendar_dates.txt" to "date,service_id,exception_type\n20261214,W,1\n20261215,W,1\n",
        ) + changes
        val zip = Files.createTempFile("gtfs", ".zip").toFile()
        ZipOutputStream(zip.outputStream()).use { out ->
            files.forEach { (name, content) ->
                out.putNextEntry(ZipEntry(name)); out.write(content.toByteArray()); out.closeEntry()
            }
        }
        return zip
    }

    private val specs = listOf(
        JourneySpec("to-gdynia", "-> Gdynia", "Gdansk Glowny", "Gdynia Główna"),
        JourneySpec("to-gdansk", "-> Gdańsk", "Gdynia Główna", "Gdańsk Główny"),
    )

    @Test
    fun `keeps only trips of allowed agency in right direction`() {
        val timetable = GtfsImporter(specs, TripFilter(agencies = setOf("SKMT"))).import(gtfsZip(), "test")

        assertEquals(listOf("T1", "T4"), timetable.journeys[0].trips.map { it.tripId })
        assertEquals(listOf("T2"), timetable.journeys[1].trips.map { it.tripId })
        assertEquals("20261215", timetable.validUntil)
    }

    @Test
    fun `after-midnight trip belongs to previous service day`() {
        val timetable = GtfsImporter(specs, TripFilter(agencies = setOf("SKMT"))).import(gtfsZip(), "test")
        val source = CompactTimetableSource(timetable)
        val journey = source.journeys().first()

        val from = ZonedDateTime.of(2026, 12, 15, 0, 0, 0, 0, zone)
        val departures = source.departures(journey, from, from.plusHours(2))

        assertEquals(listOf("T4"), departures.map { it.trip.tripId })
        assertEquals(ZonedDateTime.of(2026, 12, 15, 0, 10, 0, 0, zone), departures.single().scheduledDeparture)
        assertEquals("2026-12-14", departures.single().trip.serviceDate.toString())
    }

    @Test
    fun `clock change does not move trips of that day`() {
        // GTFS считает время от «полудня минус 12 часов»: в день перевода часов это не полночь.
        for (day in listOf("2027-03-28", "2026-10-25").map(LocalDate::parse)) {
            val dates = "date,service_id,exception_type\n${day.format(GtfsImporter.BASIC_DATE)},W,1\n"
            val source = CompactTimetableSource(importSkm(mapOf("calendar_dates.txt" to dates)))

            val departures = source.departures(source.journeys().first(), day.atTime(6, 0).atZone(zone), day.atTime(20, 0).atZone(zone))

            assertEquals(listOf(day.atTime(8, 0, 30).atZone(zone)), departures.map { it.scheduledDeparture }, "$day")
            assertEquals(day.atTime(8, 15).atZone(zone), departures.single().scheduledArrival, "$day")
        }
    }

    @Test
    fun `trip that only drops off at the origin or only picks up at the destination is not offered`() {
        val timetable = importSkm(
            mapOf(
                "stop_times.txt" to """
                    trip_id,stop_sequence,stop_id,arrival_time,departure_time,pickup_type,drop_off_type
                    T1,1,10_P1,08:00:00,08:00:00,1,0
                    T1,5,20_P1,08:15:00,08:15:00,0,0
                    T2,1,10_P1,09:00:00,09:00:00,0,0
                    T2,5,20_P1,09:15:00,09:15:00,0,1
                    T4,1,10_P1,10:00:00,10:00:00,3,0
                    T4,5,20_P1,10:15:00,10:15:00,,3
                """.trimIndent(),
            ),
        )

        assertEquals(listOf("T4"), timetable.journeys[0].trips.map { it.tripId })
    }

    @Test
    fun `stop without times does not break the import`() {
        // Времена обязательны только в контрольных точках (GTFS, timepoint).
        val timetable = importSkm(
            mapOf(
                "stop_times.txt" to """
                    trip_id,stop_sequence,stop_id,arrival_time,departure_time
                    T1,1,10_P1,,
                    T1,5,20_P1,08:15:00,08:15:00
                    T4,1,10_P1,10:00:00,10:00:00
                    T4,5,20_P1,10:15:00,10:15:00
                """.trimIndent(),
            ),
        )

        assertEquals(listOf("T4"), timetable.journeys[0].trips.map { it.tripId })
    }

    private fun importSkm(changes: Map<String, String>) =
        GtfsImporter(specs, TripFilter(agencies = setOf("SKMT"))).import(gtfsZip(changes), "test")
}
