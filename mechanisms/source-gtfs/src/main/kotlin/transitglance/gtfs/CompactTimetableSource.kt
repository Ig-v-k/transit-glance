package transitglance.gtfs

import transitglance.core.Departure
import transitglance.core.GeoPoint
import transitglance.core.Journey
import transitglance.core.Stop
import transitglance.core.TimetableSource
import transitglance.core.TimetableStatus
import transitglance.core.TripRef
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Реализация порта [TimetableSource] поверх [CompactTimetable]. Без сети. */
class CompactTimetableSource(private val timetable: CompactTimetable) : TimetableSource {
    private val zone: ZoneId = ZoneId.of(timetable.timeZone)
    private val activeDates: Map<String, Set<LocalDate>> = timetable.serviceDates.mapValues { (_, dates) ->
        dates.map { LocalDate.parse(it, GtfsImporter.BASIC_DATE) }.toSet()
    }
    private val journeys: List<Journey> = timetable.journeys.map { journey ->
        Journey(journey.id, journey.label, journey.from.toStop(), journey.to.toStop())
    }
    private val tripsByJourney = timetable.journeys.associate { it.id to it.trips }

    override fun journeys(): List<Journey> = journeys

    override fun departures(journey: Journey, from: ZonedDateTime, until: ZonedDateTime): List<Departure> {
        val trips = tripsByJourney[journey.id] ?: return emptyList()
        val result = ArrayList<Departure>()
        // Рейсы «после полуночи» (25:10) принадлежат предыдущему дню сервиса: начинаем на день раньше.
        var serviceDate = from.withZoneSameInstant(zone).toLocalDate().minusDays(1)
        val lastDate = until.withZoneSameInstant(zone).toLocalDate()
        while (!serviceDate.isAfter(lastDate)) {
            // Отсчёт от полуночи; на переходе на летнее/зимнее время возможен сдвиг на час (см. docs/modules/source-gtfs.md).
            val midnight = serviceDate.atStartOfDay(zone)
            for (trip in trips) {
                if (activeDates[trip.serviceId]?.contains(serviceDate) != true) continue
                val departureTime = midnight.plusSeconds(trip.departureSeconds.toLong())
                if (departureTime.isBefore(from) || departureTime.isAfter(until)) continue
                result += Departure(
                    journeyId = journey.id,
                    trip = TripRef(trip.tripId, serviceDate, trip.fromStopSequence, trip.toStopSequence),
                    line = trip.line,
                    headsign = trip.headsign,
                    scheduledDeparture = departureTime,
                    scheduledArrival = midnight.plusSeconds(trip.arrivalSeconds.toLong()),
                    platform = trip.platform,
                )
            }
            serviceDate = serviceDate.plusDays(1)
        }
        return result.sortedBy { it.scheduledDeparture }
    }

    override fun status(): TimetableStatus = TimetableStatus(
        validFrom = timetable.validFrom?.let { LocalDate.parse(it, GtfsImporter.BASIC_DATE) },
        validUntil = timetable.validUntil?.let { LocalDate.parse(it, GtfsImporter.BASIC_DATE) },
        importedAt = Instant.ofEpochSecond(timetable.importedAtEpochSecond),
        description = timetable.sourceUrl,
    )

    private fun CompactStop.toStop() = Stop(id, name, if (lat != null && lon != null) GeoPoint(lat, lon) else null)
}
