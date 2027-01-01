package transitglance.core

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime

/** Точка на карте (WGS84). */
data class GeoPoint(val lat: Double, val lon: Double) {
    /** Расстояние по большому кругу, в метрах. */
    fun distanceTo(other: GeoPoint): Double {
        val earthRadiusMeters = 6_371_000.0
        val deltaLat = Math.toRadians(other.lat - lat)
        val deltaLon = Math.toRadians(other.lon - lon)
        val haversine = Math.sin(deltaLat / 2).let { it * it } +
            Math.cos(Math.toRadians(lat)) * Math.cos(Math.toRadians(other.lat)) *
            Math.sin(deltaLon / 2).let { it * it }
        return 2 * earthRadiusMeters * Math.asin(Math.sqrt(haversine))
    }
}

/** Остановка или станция. Тип транспорта ядру не важен (поезд, автобус, трамвай). */
data class Stop(val id: String, val name: String, val location: GeoPoint?)

/** Поездка пользователя: «откуда -> куда». Например «Gdańsk Główny -> Gdynia Główna». */
data class Journey(val id: String, val label: String, val from: Stop, val to: Stop)

/**
 * Ссылка на конкретный рейс в источнике данных. Нужна механизмам корректировки,
 * чтобы сопоставить рейс с данными реального времени.
 */
data class TripRef(
    val tripId: String,
    val serviceDate: LocalDate,
    val fromStopSequence: Int,
    val toStopSequence: Int,
)

/** Поправка ко времени отправления: от кого и на сколько. */
data class Adjustment(val source: String, val amount: Duration)

/** Одно отправление по поездке пользователя. */
data class Departure(
    val journeyId: String,
    val trip: TripRef,
    val line: String,
    val headsign: String,
    val scheduledDeparture: ZonedDateTime,
    val scheduledArrival: ZonedDateTime,
    val adjustments: List<Adjustment> = emptyList(),
    val platform: String? = null,
) {
    val delay: Duration get() = adjustments.fold(Duration.ZERO) { sum, adjustment -> sum + adjustment.amount }
    val expectedDeparture: ZonedDateTime get() = scheduledDeparture + delay
    val expectedArrival: ZonedDateTime get() = scheduledArrival + delay

    fun withAdjustment(adjustment: Adjustment): Departure = copy(adjustments = adjustments + adjustment)
}

/** Состояние источника расписания: для подсказок «расписание устарело». */
data class TimetableStatus(
    val validFrom: LocalDate?,
    val validUntil: LocalDate?,
    val importedAt: Instant?,
    val description: String,
)

/**
 * Подсказка для UI. Ядро и механизмы не формируют текст: только код и параметры,
 * текст и язык выбирает UI (модуль ui:text).
 */
data class Hint(
    val code: String,
    val journeyId: String? = null,
    /** Рейс вместе с датой: один и тот же `tripId` сегодня и завтра — разные рейсы на табло. */
    val trip: TripRef? = null,
    val args: Map<String, String> = emptyMap(),
)

/** Табло одной поездки. */
data class JourneyBoard(val journey: Journey, val departures: List<Departure>)

/** Результат движка: всё, что UI должен показать «одним взглядом». */
data class Board(
    val generatedAt: ZonedDateTime,
    val journeys: List<JourneyBoard>,
    val hints: List<Hint>,
    val timetableStatus: TimetableStatus,
)
