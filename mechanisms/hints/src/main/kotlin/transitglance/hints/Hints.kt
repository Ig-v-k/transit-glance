package transitglance.hints

import transitglance.core.Board
import transitglance.core.GlanceContext
import transitglance.core.Hint
import transitglance.core.HintProvider
import java.time.Duration
import java.time.temporal.ChronoUnit

/*
 * Коды подсказок (их переводит ui:text):
 *   leave-in            через сколько выходить, чтобы успеть (args: minutes)
 *   leave-now           выходить сейчас
 *   unreachable         на этот рейс уже не успеть пешком (tripId)
 *   gap                 после этого рейса долгий перерыв (tripId, args: minutes)
 *   timetable-expiring  расписание скоро закончится (args: days)
 *   timetable-expired   расписание закончилось
 */

/** «Выходи через N минут»: время дойти до остановки, своё для каждой поездки. */
class LeaveInHint(private val walkTimeByJourney: Map<String, Duration>) : HintProvider {
    override fun hints(board: Board, context: GlanceContext): List<Hint> = board.journeys.flatMap { journeyBoard ->
        val walk = walkTimeByJourney[journeyBoard.journey.id] ?: return@flatMap emptyList()
        val (unreachable, reachable) = journeyBoard.departures.partition { departure ->
            departure.expectedDeparture.isBefore(context.now + walk)
        }
        val unreachableHints = unreachable.map { Hint("unreachable", journeyBoard.journey.id, it.trip.tripId) }
        val first = reachable.firstOrNull() ?: return@flatMap unreachableHints
        val minutes = ChronoUnit.MINUTES.between(context.now, first.expectedDeparture - walk)
        val leaveHint = if (minutes <= 0) Hint("leave-now", journeyBoard.journey.id, first.trip.tripId)
        else Hint("leave-in", journeyBoard.journey.id, first.trip.tripId, mapOf("minutes" to minutes.toString()))
        unreachableHints + leaveHint
    }
}

/** «Следующий только через 40 минут»: предупреждение о долгом перерыве после рейса. */
class GapHint(private val threshold: Duration) : HintProvider {
    override fun hints(board: Board, context: GlanceContext): List<Hint> = board.journeys.flatMap { journeyBoard ->
        journeyBoard.departures.zipWithNext().mapNotNull { (current, next) ->
            val gap = Duration.between(current.expectedDeparture, next.expectedDeparture)
            if (gap >= threshold) Hint("gap", journeyBoard.journey.id, current.trip.tripId, mapOf("minutes" to gap.toMinutes().toString()))
            else null
        }
    }
}

/** «Расписание скоро закончится»: пора обновить (или нет интернета давно). */
class TimetableFreshnessHint(private val warnDays: Long) : HintProvider {
    override fun hints(board: Board, context: GlanceContext): List<Hint> {
        val validUntil = board.timetableStatus.validUntil ?: return emptyList()
        val daysLeft = ChronoUnit.DAYS.between(context.now.toLocalDate(), validUntil)
        return when {
            daysLeft < 0 -> listOf(Hint("timetable-expired"))
            daysLeft <= warnDays -> listOf(Hint("timetable-expiring", args = mapOf("days" to daysLeft.toString())))
            else -> emptyList()
        }
    }
}
