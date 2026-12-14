package transitglance.text

import transitglance.core.Board
import transitglance.core.Departure
import transitglance.core.Hint
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Строка отправления, готовая к показу в любом UI. */
data class DepartureLine(
    /** «08:05» (ожидаемое время). */
    val time: String,
    /** «+3» при опоздании, «-1» при раннем отправлении, иначе пусто. */
    val delay: String,
    /** «через 7 мин» / «сейчас»: считается от момента форматирования. */
    val countdown: String,
    val line: String,
    val platform: String?,
    /** Подсказки к рейсу, например «дальше перерыв 40 мин». «Не успеть» = флаг [unreachable]. */
    val notes: List<String>,
    val unreachable: Boolean,
    /** Ожидаемое отправление (для таймеров обратного отсчёта в UI). */
    val expectedDeparture: ZonedDateTime,
)

data class JourneyText(val journeyId: String, val title: String, val lines: List<DepartureLine>, val notes: List<String>)

data class BoardText(val journeys: List<JourneyText>, val notes: List<String>, val generatedAt: String)

/** Как писать «сколько осталось»: для узких экранов нужен короткий вариант. */
enum class CountdownStyle(val messageCode: String?) {
    /** «через 9 мин» */
    LONG("in-minutes"),
    /** «9 мин» */
    SHORT("in-minutes-short"),
    /** «9′» */
    MINIMAL("in-minutes-minimal"),
    /** не показывать */
    NONE(null);

    companion object {
        fun fromConfig(value: String): CountdownStyle =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: SHORT
    }
}

/**
 * Переводит [Board] в текст. Не знает ни Android, ни консоли.
 * [compact] = узкий экран: подсказки берутся в коротком варианте («<код>-short»), если он есть.
 */
class BoardFormatter(
    private val language: String,
    private val countdownStyle: CountdownStyle = CountdownStyle.SHORT,
    private val compact: Boolean = false,
) {
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

    fun format(board: Board, now: ZonedDateTime = board.generatedAt): BoardText {
        val tripHints = board.hints.filter { it.tripId != null }.groupBy { it.journeyId to it.tripId }
        return BoardText(
            journeys = board.journeys.map { journeyBoard ->
                val journeyId = journeyBoard.journey.id
                JourneyText(
                    journeyId = journeyId,
                    title = journeyBoard.journey.label,
                    lines = journeyBoard.departures.map { departure ->
                        line(departure, now, tripHints[journeyId to departure.trip.tripId].orEmpty())
                    },
                    notes = board.hints.filter { it.journeyId == journeyId && it.code in JOURNEY_LEVEL_CODES }.map(::text)
                        .ifEmpty { if (journeyBoard.departures.isEmpty()) listOf(Messages.text(language, "no-departures")) else emptyList() },
                )
            },
            notes = board.hints.filter { it.journeyId == null }.map(::text).distinct(),
            generatedAt = Messages.text(language, "updated-at", mapOf("time" to board.generatedAt.format(timeFormat))),
        )
    }

    fun text(hint: Hint): String {
        val shortCode = "${hint.code}-short"
        val code = if (compact && Messages.has(language, shortCode)) shortCode else hint.code
        return Messages.text(language, code, hint.args)
    }

    private fun line(departure: Departure, now: ZonedDateTime, hints: List<Hint>): DepartureLine {
        val delayMinutes = departure.delay.toMinutes()
        val minutesLeft = Duration.between(now, departure.expectedDeparture).toMinutes()
        return DepartureLine(
            time = departure.expectedDeparture.format(timeFormat),
            delay = when {
                delayMinutes > 0 -> "+$delayMinutes"
                delayMinutes < 0 -> "$delayMinutes"
                else -> ""
            },
            countdown = when {
                countdownStyle.messageCode == null -> ""
                minutesLeft <= 0 -> Messages.text(language, "now")
                else -> Messages.text(language, countdownStyle.messageCode, mapOf("minutes" to minutesLeft.toString()))
            },
            line = departure.line,
            platform = departure.platform,
            notes = hints.filter { it.code !in JOURNEY_LEVEL_CODES && it.code != "unreachable" }.map(::text),
            unreachable = hints.any { it.code == "unreachable" },
            expectedDeparture = departure.expectedDeparture,
        )
    }

    private companion object {
        /** Подсказки, которые показываются у заголовка поездки, а не у рейса. */
        val JOURNEY_LEVEL_CODES = setOf("leave-in", "leave-now")
    }
}
