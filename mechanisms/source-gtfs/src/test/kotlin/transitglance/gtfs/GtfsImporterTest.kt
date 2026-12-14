package transitglance.gtfs

import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals

class GtfsImporterTest {
    private val zone = ZoneId.of("Europe/Warsaw")

    private fun gtfsZip(): File {
        val files = mapOf(
            "agency.txt" to "agency_id,agency_name,agency_url,agency_timezone\nSKMT,SKM,https://x,Europe/Warsaw\nPR,PolRegio,https://y,Europe/Warsaw\n",
            "stops.txt" to """
                stop_id,stop_name,stop_lat,stop_lon,location_type,parent_station
                10,Gdańsk Przymorze-Uniwersytet,54.40,18.57,1,
                10_P1,Gdańsk Przymorze-Uniwersytet,54.40,18.57,0,10
                20,Gdańsk Śródmieście,54.34,18.64,1,
                20_P1,Gdańsk Śródmieście,54.34,18.64,0,20
            """.trimIndent() + "\n",
            "routes.txt" to "route_id,agency_id,route_short_name,route_long_name,route_type\nS,SKMT,S1,SKM,2\nP,PR,R,PolRegio,2\n",
            "trips.txt" to "trip_id,route_id,service_id,trip_headsign\nT1,S,W,Gdańsk Śródmieście\nT2,S,W,Gdynia\nT3,P,W,Elbląg\nT4,S,W,Gdańsk Śródmieście\n",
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
        )
        val zip = Files.createTempFile("gtfs", ".zip").toFile()
        ZipOutputStream(zip.outputStream()).use { out ->
            files.forEach { (name, content) ->
                out.putNextEntry(ZipEntry(name)); out.write(content.toByteArray()); out.closeEntry()
            }
        }
        return zip
    }

    private val specs = listOf(
        JourneySpec("to-center", "-> Śródmieście", "Gdansk Przymorze Uniwersytet", "Gdańsk Śródmieście"),
        JourneySpec("to-home", "-> Przymorze", "Gdańsk Śródmieście", "Gdańsk Przymorze-Uniwersytet"),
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
}
