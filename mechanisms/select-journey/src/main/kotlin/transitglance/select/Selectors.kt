package transitglance.select

import transitglance.core.GlanceContext
import transitglance.core.Journey
import transitglance.core.JourneySelector
import java.time.DayOfWeek
import java.time.LocalTime

/** Показывать все поездки (например, «туда» и «обратно» одновременно). */
class AllJourneysSelector : JourneySelector {
    override fun select(journeys: List<Journey>, context: GlanceContext) = journeys
}

/** Правило «в это время суток показывать эти поездки». Окно может переходить через полночь. */
data class TimeWindowRule(
    val from: LocalTime,
    val to: LocalTime,
    val journeyIds: List<String>,
    /** Пусто = все дни недели. */
    val days: Set<DayOfWeek> = emptySet(),
) {
    fun matches(context: GlanceContext): Boolean {
        if (days.isNotEmpty() && context.now.dayOfWeek !in days) return false
        val time = context.now.toLocalTime()
        return if (!from.isAfter(to)) !time.isBefore(from) && time.isBefore(to)
        else !time.isBefore(from) || time.isBefore(to)
    }
}

/**
 * По времени суток: первое подходящее правило, у которого есть поездки на этом табло; иначе [fallback].
 * Общее правило видит и профиль с другими поездками: пустое табло ему не показываем.
 */
class TimeOfDaySelector(
    private val rules: List<TimeWindowRule>,
    private val fallback: JourneySelector = AllJourneysSelector(),
) : JourneySelector {
    override fun select(journeys: List<Journey>, context: GlanceContext): List<Journey> {
        for (rule in rules.filter { it.matches(context) }) {
            val selected = rule.journeyIds.mapNotNull { id -> journeys.firstOrNull { it.id == id } }
            if (selected.isNotEmpty()) return selected
        }
        return fallback.select(journeys, context)
    }
}

/**
 * По местоположению: поездки, которые начинаются на ближайшей остановке
 * (не дальше [maxDistanceMeters]). Нет GPS или далеко от всех остановок -> [fallback].
 */
class NearestOriginSelector(
    private val maxDistanceMeters: Double,
    private val fallback: JourneySelector = AllJourneysSelector(),
) : JourneySelector {
    override fun select(journeys: List<Journey>, context: GlanceContext): List<Journey> {
        val location = context.location ?: return fallback.select(journeys, context)
        val nearest = journeys
            .mapNotNull { journey -> journey.from.location?.let { journey to it.distanceTo(location) } }
            .filter { (_, distance) -> distance <= maxDistanceMeters }
            .minByOrNull { (_, distance) -> distance }
            ?: return fallback.select(journeys, context)
        val nearestStopId = nearest.first.from.id
        return journeys.filter { it.from.id == nearestStopId }
    }
}
