package transitglance.assembly

import transitglance.core.Departure
import transitglance.core.Journey
import transitglance.core.TimetableSource
import transitglance.core.TimetableStatus
import java.time.ZonedDateTime

/**
 * Несколько источников как один (поезд SKM и автобус PKS на одном виджете).
 * Показывает только поездки профиля, в порядке профиля. Состояние — самое строгое из источников:
 * раньше всех кончающееся расписание и самое старое скачивание (для подсказки о свежести).
 */
class CompositeTimetableSource(
    private val sources: List<TimetableSource>,
    private val journeyOrder: List<String>,
) : TimetableSource {
    private val sourceByJourney: Map<String, TimetableSource> = buildMap {
        for (source in sources) for (journey in source.journeys()) putIfAbsent(journey.id, source)
    }
    private val journeys: List<Journey> = run {
        val all = sources.flatMap { it.journeys() }.associateBy { it.id }
        journeyOrder.mapNotNull { all[it] }
    }

    override fun journeys(): List<Journey> = journeys

    override fun departures(journey: Journey, from: ZonedDateTime, until: ZonedDateTime): List<Departure> =
        sourceByJourney[journey.id]?.departures(journey, from, until) ?: emptyList()

    override fun status(): TimetableStatus {
        val statuses = sources.map { it.status() }
        return TimetableStatus(
            validFrom = statuses.mapNotNull { it.validFrom }.maxOrNull(),
            validUntil = statuses.mapNotNull { it.validUntil }.minOrNull(),
            importedAt = statuses.mapNotNull { it.importedAt }.minOrNull(),
            description = statuses.joinToString(" + ") { it.description },
        )
    }
}
