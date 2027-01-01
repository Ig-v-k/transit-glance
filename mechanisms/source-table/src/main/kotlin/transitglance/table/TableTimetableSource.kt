package transitglance.table

import transitglance.core.Departure
import transitglance.core.Journey
import transitglance.core.Stop
import transitglance.core.StopNames
import transitglance.core.TimetableSource
import transitglance.core.TimetableStatus
import transitglance.core.TripRef
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Поездка пользователя в таблице: имена остановок «от» и «до» (сравнение без регистра и знаков). */
data class TableJourneySpec(val id: String, val label: String, val from: String, val to: String)

/**
 * Реализация порта [TimetableSource] поверх [StopTable]. Без сети.
 * Рейс подходит поездке, если останавливается на «от», а потом на «до».
 */
class TableTimetableSource(
    private val table: StopTable,
    specs: List<TableJourneySpec>,
) : TimetableSource {
    private val zone: ZoneId = ZoneId.of(table.timeZone)
    private val calendar = ServiceCalendar(table)
    private val stopNames = table.stopNames()
    private val journeys: List<Journey>
    private val legsByJourney: Map<String, List<Leg>>

    init {
        val resolved = specs.map { spec ->
            val from = resolve(spec.from)
            val to = resolve(spec.to)
            Journey(spec.id, spec.label, Stop(StopNames.normalize(from), from, null), Stop(StopNames.normalize(to), to, null)) to
                legs(from, to)
        }
        journeys = resolved.map { it.first }
        legsByJourney = resolved.associate { (journey, legs) -> journey.id to legs }
    }

    override fun journeys(): List<Journey> = journeys

    override fun departures(journey: Journey, from: ZonedDateTime, until: ZonedDateTime): List<Departure> {
        val legs = legsByJourney[journey.id] ?: return emptyList()
        val result = ArrayList<Departure>()
        // Рейс «после полуночи» (24:10) относится к предыдущему дню: начинаем на день раньше.
        var serviceDate = from.withZoneSameInstant(zone).toLocalDate().minusDays(1)
        val lastDate = until.withZoneSameInstant(zone).toLocalDate()
        while (!serviceDate.isAfter(lastDate)) {
            // В таблице местное время, как на остановке: складываем до перевода в зону, чтобы перевод часов не сдвигал рейсы.
            val midnight = serviceDate.atStartOfDay()
            for (leg in legs) {
                if (!calendar.runs(leg.pattern, leg.trip, serviceDate)) continue
                val departureTime = midnight.plusMinutes(leg.departureMinutes.toLong()).atZone(zone)
                if (departureTime.isBefore(from) || departureTime.isAfter(until)) continue
                result += Departure(
                    journeyId = journey.id,
                    trip = TripRef(leg.tripId, serviceDate, leg.fromIndex, leg.toIndex),
                    line = leg.pattern.line,
                    headsign = leg.pattern.headsign ?: leg.pattern.stops.last(),
                    scheduledDeparture = departureTime,
                    scheduledArrival = midnight.plusMinutes(leg.arrivalMinutes.toLong()).atZone(zone),
                )
            }
            serviceDate = serviceDate.plusDays(1)
        }
        return result.sortedBy { it.scheduledDeparture }
    }

    override fun status(): TimetableStatus = TimetableStatus(
        validFrom = table.validFrom?.let(LocalDate::parse),
        validUntil = table.validUntil?.let(LocalDate::parse),
        importedAt = null,
        description = table.operator,
    )

    /** Имя из таблицы для запроса пользователя; нет такой остановки = понятная ошибка с похожими именами. */
    private fun resolve(query: String): String {
        val normalizedQuery = StopNames.normalize(query)
        stopNames.firstOrNull { StopNames.same(it, query) }?.let { return it }
        val similar = stopNames.filter { StopNames.normalize(it).contains(normalizedQuery.take(5)) }.take(5)
        val hint = if (similar.isEmpty()) "" else ". Похожие: ${similar.joinToString("; ")}"
        throw TableException("Остановка не найдена в таблице ${table.operator}: '$query'$hint")
    }

    private fun legs(from: String, to: String): List<Leg> {
        val fromKey = StopNames.normalize(from)
        val toKey = StopNames.normalize(to)
        return table.patterns.flatMapIndexed { patternIndex, pattern ->
            val keys = pattern.stops.map(StopNames::normalize)
            pattern.trips.mapIndexedNotNull { tripIndex, trip ->
                val times = trip.times.trim().split(Regex("\\s+"))
                val fromIndex = keys.indices.firstOrNull { keys[it] == fromKey && times[it] != NO_STOP } ?: return@mapIndexedNotNull null
                val toIndex = (fromIndex + 1 until keys.size).firstOrNull { keys[it] == toKey && times[it] != NO_STOP }
                    ?: return@mapIndexedNotNull null
                Leg("${pattern.line}:$patternIndex:$tripIndex", pattern, trip, fromIndex, toIndex, minutes(times[fromIndex]), minutes(times[toIndex]))
            }
        }
    }

    private fun minutes(time: String): Int {
        val (hours, minutes) = time.split(':').map(String::toInt)
        return hours * 60 + minutes
    }

    private class Leg(
        val tripId: String,
        val pattern: TablePattern,
        val trip: TableTrip,
        val fromIndex: Int,
        val toIndex: Int,
        val departureMinutes: Int,
        val arrivalMinutes: Int,
    )
}
