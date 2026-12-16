package transitglance.gtfs

import transitglance.core.StopNames
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.zip.ZipFile

/** Что пользователь хочет видеть: поездка между двумя остановками (по имени или stop_id). */
data class JourneySpec(val id: String, val label: String, val from: String, val to: String)

/** Фильтр рейсов. Пустые множества = без ограничения. */
data class TripFilter(
    /** agency_id, например SKMT (SKM Trójmiasto). */
    val agencies: Set<String> = emptySet(),
    /** route_short_name, например конкретные линии автобуса. */
    val lines: Set<String> = emptySet(),
)

class GtfsImportException(message: String) : RuntimeException(message)

/**
 * Импорт GTFS-архива в [CompactTimetable]. Читает архив потоково: подходит для телефона.
 * Знает только формат GTFS: ни конфиг, ни UI, ни сеть.
 */
class GtfsImporter(private val specs: List<JourneySpec>, private val filter: TripFilter = TripFilter()) {

    /** Отпечаток поездок и фильтра: если он изменился, старое компактное расписание не подходит. */
    val specsKey: String = (specs.map { "${it.id}|${it.label}|${it.from}|${it.to}" } +
        "agencies=${filter.agencies.sorted()}" + "lines=${filter.lines.sorted()}").joinToString(";")

    fun import(gtfsZip: File, sourceUrl: String, importedAt: Instant = Instant.now()): CompactTimetable =
        ZipFile(gtfsZip).use { zip ->
            fun rows(name: String, action: (CsvRow) -> Unit) {
                val entry = zip.getEntry(name) ?: return
                zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { CsvReader(it).forEachRow(action) }
            }

            val timeZone = firstValue(zip, "agency.txt", "agency_timezone") ?: "Europe/Warsaw"

            // 1. Остановки поездок: имя -> набор stop_id (станция и её платформы).
            val stops = mutableListOf<GtfsStop>()
            rows("stops.txt") { row ->
                stops += GtfsStop(
                    row["stop_id"], row["stop_name"], row["parent_station"],
                    row["stop_lat"].toDoubleOrNull(), row["stop_lon"].toDoubleOrNull(),
                )
            }
            val resolved = specs.associate { spec -> spec.id to (resolveStop(spec.from, stops) to resolveStop(spec.to, stops)) }
            val interestingStopIds = resolved.values.flatMap { (from, to) -> from.ids + to.ids }.toSet()

            // 2. Линии и рейсы с учётом фильтра.
            val routes = HashMap<String, String>()
            rows("routes.txt") { row ->
                val agencyAllowed = filter.agencies.isEmpty() || row["agency_id"] in filter.agencies
                val lineAllowed = filter.lines.isEmpty() || row["route_short_name"] in filter.lines
                if (agencyAllowed && lineAllowed) routes[row["route_id"]] = row["route_short_name"].ifBlank { row["route_long_name"] }
            }
            val trips = HashMap<String, GtfsTrip>()
            rows("trips.txt") { row ->
                val line = routes[row["route_id"]] ?: return@rows
                trips[row["trip_id"]] = GtfsTrip(row["service_id"], line, row["trip_headsign"])
            }

            // 3. stop_times: оставляем только заезды на интересные остановки.
            val visitsByTrip = HashMap<String, MutableList<StopVisit>>()
            rows("stop_times.txt") { row ->
                val stopId = row["stop_id"]
                if (stopId !in interestingStopIds) return@rows
                val tripId = row["trip_id"]
                if (tripId !in trips) return@rows
                visitsByTrip.getOrPut(tripId) { ArrayList(2) } += StopVisit(
                    stopId = stopId,
                    sequence = row["stop_sequence"].toInt(),
                    arrivalSeconds = parseGtfsTime(row["arrival_time"].ifBlank { row["departure_time"] }),
                    departureSeconds = parseGtfsTime(row["departure_time"].ifBlank { row["arrival_time"] }),
                    platform = row["platform"].ifBlank { null },
                )
            }

            // 4. Рейсы каждой поездки: сначала «откуда», потом «куда».
            val journeys = specs.map { spec ->
                val (from, to) = resolved.getValue(spec.id)
                val journeyTrips = visitsByTrip.mapNotNull { (tripId, visits) ->
                    val departure = visits.filter { it.stopId in from.ids }.minByOrNull { it.sequence } ?: return@mapNotNull null
                    val arrival = visits.filter { it.stopId in to.ids && it.sequence > departure.sequence }
                        .minByOrNull { it.sequence } ?: return@mapNotNull null
                    val trip = trips.getValue(tripId)
                    CompactTrip(
                        tripId, trip.serviceId, trip.line, trip.headsign,
                        departure.departureSeconds, arrival.arrivalSeconds,
                        departure.sequence, arrival.sequence, departure.platform,
                    )
                }.sortedBy { it.departureSeconds }
                CompactJourney(spec.id, spec.label, from.toCompact(), to.toCompact(), journeyTrips)
            }

            // 5. Календарь только для нужных сервисов.
            val usedServices = journeys.flatMap { journey -> journey.trips.map { it.serviceId } }.toSet()
            val serviceDates = HashMap<String, MutableSet<LocalDate>>()
            rows("calendar.txt") { row ->
                val serviceId = row["service_id"]
                if (serviceId !in usedServices) return@rows
                val activeDays = DayOfWeek.entries.filter { day -> row[day.name.lowercase()] == "1" }.toSet()
                var date = LocalDate.parse(row["start_date"], BASIC_DATE)
                val end = LocalDate.parse(row["end_date"], BASIC_DATE)
                while (!date.isAfter(end)) {
                    if (date.dayOfWeek in activeDays) serviceDates.getOrPut(serviceId) { HashSet() } += date
                    date = date.plusDays(1)
                }
            }
            rows("calendar_dates.txt") { row ->
                val serviceId = row["service_id"]
                if (serviceId !in usedServices) return@rows
                val date = LocalDate.parse(row["date"], BASIC_DATE)
                when (row["exception_type"]) {
                    "1" -> serviceDates.getOrPut(serviceId) { HashSet() } += date
                    "2" -> serviceDates[serviceId]?.remove(date)
                }
            }

            val allDates = serviceDates.values.flatten()
            CompactTimetable(
                sourceUrl = sourceUrl,
                importedAtEpochSecond = importedAt.epochSecond,
                timeZone = timeZone,
                validFrom = (firstValue(zip, "feed_info.txt", "feed_start_date") ?: allDates.minOrNull()?.format(BASIC_DATE)),
                validUntil = (firstValue(zip, "feed_info.txt", "feed_end_date") ?: allDates.maxOrNull()?.format(BASIC_DATE)),
                journeys = journeys,
                serviceDates = serviceDates.mapValues { (_, dates) -> dates.sorted().map { it.format(BASIC_DATE) } },
                journeySpecs = specsKey,
            )
        }

    private fun resolveStop(query: String, stops: List<GtfsStop>): ResolvedStop {
        val byId = stops.filter { it.id == query }
        val normalizedQuery = normalizeName(query)
        val matched = byId.ifEmpty { stops.filter { normalizeName(it.name) == normalizedQuery } }
        if (matched.isEmpty()) throw GtfsImportException("Остановка не найдена в GTFS: '$query'")
        val matchedIds = matched.map { it.id }.toSet()
        val children = stops.filter { it.parentStation in matchedIds }
        val representative = matched.firstOrNull { it.parentStation.isBlank() } ?: matched.first()
        return ResolvedStop(representative, (matched + children).map { it.id }.toSet())
    }

    private fun firstValue(zip: ZipFile, file: String, column: String): String? {
        val entry = zip.getEntry(file) ?: return null
        return zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { reader ->
            var value: String? = null
            CsvReader(reader).forEachRow { row -> if (value == null) value = row[column].ifBlank { null } }
            value
        }
    }

    private data class GtfsStop(val id: String, val name: String, val parentStation: String, val lat: Double?, val lon: Double?)
    private data class GtfsTrip(val serviceId: String, val line: String, val headsign: String)
    private data class StopVisit(val stopId: String, val sequence: Int, val arrivalSeconds: Int, val departureSeconds: Int, val platform: String?)
    private data class ResolvedStop(val stop: GtfsStop, val ids: Set<String>) {
        fun toCompact() = CompactStop(stop.id, stop.name, stop.lat, stop.lon)
    }

    companion object {
        val BASIC_DATE: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE

        /** «Gdansk Glowny» == «Gdańsk Główny». */
        fun normalizeName(name: String): String = StopNames.normalize(name)

        fun parseGtfsTime(text: String): Int {
            val parts = text.trim().split(':')
            return parts[0].toInt() * 3600 + parts[1].toInt() * 60 + (parts.getOrNull(2)?.toInt() ?: 0)
        }
    }
}
