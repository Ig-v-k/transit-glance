package transitglance.core

import java.time.Clock
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

/** Параметры движка, не зависящие от механизмов. */
data class EngineSettings(
    /** Сколько ближайших отправлений показывать на поездку. */
    val departuresPerJourney: Int = 3,
    /** На сколько вперёд искать отправления. */
    val lookahead: Duration = Duration.ofHours(24),
    /**
     * На сколько назад брать плановые отправления: опоздавший поезд, который по плану
     * уже ушёл, может ещё стоять впереди.
     */
    val lookbehind: Duration = Duration.ofMinutes(60),
    val zone: ZoneId = ZoneId.of("Europe/Warsaw"),
)

/**
 * Движок: собирает табло из источника, корректировок, выбора поездок и подсказок.
 * Не делает IO сам: всё IO спрятано в механизмах за портами.
 */
class GlanceEngine(
    private val timetable: TimetableSource,
    private val selector: JourneySelector,
    private val adjusters: List<DepartureAdjuster>,
    private val hintProviders: List<HintProvider>,
    private val locationProvider: LocationProvider,
    private val clock: Clock,
    private val settings: EngineSettings = EngineSettings(),
) {
    fun glance(): Board {
        val context = GlanceContext(ZonedDateTime.now(clock).withZoneSameInstant(settings.zone), locationProvider.current())
        val problems = mutableListOf<Hint>()
        val journeyBoards = selector.select(timetable.journeys(), context).map { journey ->
            JourneyBoard(journey, nextDepartures(journey, context, problems))
        }
        val board = Board(context.now, journeyBoards, problems.distinct(), timetable.status())
        val hints = hintProviders.flatMap { provider -> provider.hints(board, context) }
        return board.copy(hints = board.hints + hints)
    }

    private fun nextDepartures(journey: Journey, context: GlanceContext, problems: MutableList<Hint>): List<Departure> {
        var departures = timetable.departures(
            journey,
            context.now - settings.lookbehind,
            context.now + settings.lookahead,
        )
        for (adjuster in adjusters) {
            val result = adjuster.adjust(departures, context)
            departures = result.departures
            problems += result.problems
        }
        return departures
            .filter { departure -> !departure.expectedDeparture.isBefore(context.now) }
            .sortedBy { departure -> departure.expectedDeparture }
            .take(settings.departuresPerJourney)
    }
}
