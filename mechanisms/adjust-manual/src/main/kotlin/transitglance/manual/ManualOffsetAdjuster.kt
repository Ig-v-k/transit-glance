package transitglance.manual

import transitglance.core.AdjustResult
import transitglance.core.Adjustment
import transitglance.core.Departure
import transitglance.core.DepartureAdjuster
import transitglance.core.GlanceContext
import java.time.Duration
import java.time.LocalTime

/**
 * Правило ручной поправки: «поезда в часы пик в среднем опаздывают на 2 минуты».
 * Пустой [journeyIds] = все поездки; [from]/[to] = окно времени суток (может переходить через полночь).
 */
data class OffsetRule(
    val offset: Duration,
    val journeyIds: Set<String> = emptySet(),
    val from: LocalTime? = null,
    val to: LocalTime? = null,
)

/** Корректировка по правилам пользователя: работает без интернета, всегда предсказуемо. */
class ManualOffsetAdjuster(private val rules: List<OffsetRule>) : DepartureAdjuster {
    override val id = "manual"

    override fun adjust(departures: List<Departure>, context: GlanceContext): AdjustResult =
        AdjustResult(departures.map { departure -> rules.filter { it.matches(departure) }.fold(departure) { adjusted, rule ->
            adjusted.withAdjustment(Adjustment(id, rule.offset))
        } })

    private fun OffsetRule.matches(departure: Departure): Boolean {
        if (journeyIds.isNotEmpty() && departure.journeyId !in journeyIds) return false
        if (from == null || to == null) return true
        val time = departure.scheduledDeparture.toLocalTime()
        return if (!from.isAfter(to)) !time.isBefore(from) && time.isBefore(to)
        else !time.isBefore(from) || time.isBefore(to)
    }
}
