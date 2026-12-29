package transitglance.text

import transitglance.core.Board
import transitglance.core.Departure
import transitglance.core.Journey
import java.time.format.DateTimeFormatter

/** Рейс для «поделиться»: [label] — строка в списке выбора, [message] — текст, который уйдёт собеседнику. */
data class DepartureShare(val label: String, val message: String)

/**
 * Рейсы табло как сообщения «на чём и когда приеду». Время ожидаемое (как на виджете), без отсчёта:
 * «через 9 мин» у получателя уже неверно. Слов нет, поэтому текст одинаков на любом языке.
 */
object DepartureShareFormatter {
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM")

    /** Рейсы всех табло (профилей) по порядку; один и тот же рейс в двух профилях — один раз. */
    fun departures(boards: List<Board>): List<DepartureShare> = boards
        .flatMap { board -> board.journeys }
        .flatMap { journeyBoard -> journeyBoard.departures.map { departure -> share(journeyBoard.journey, departure) } }
        .distinct()

    private fun share(journey: Journey, departure: Departure): DepartureShare {
        val departureTime = departure.expectedDeparture.format(timeFormat)
        val arrivalTime = departure.expectedArrival.format(timeFormat)
        val header = listOf(departure.expectedDeparture.format(dateFormat), departure.line).filter { it.isNotBlank() }.joinToString(", ")
        return DepartureShare(
            label = "${journey.label}   $departureTime – $arrivalTime",
            message = "$header: ${journey.from.name} $departureTime → ${journey.to.name} $arrivalTime",
        )
    }
}
