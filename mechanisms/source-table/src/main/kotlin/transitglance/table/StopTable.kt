package transitglance.table

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import transitglance.core.StopNames
import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZoneId

/**
 * Таблица линий перевозчика: остановки по порядку и времена рейсов, как в бумажном расписании.
 * Для перевозчиков без GTFS (например, PKS Starogard публикует только PDF). Формат: docs/TABLE-FORMAT.md.
 */
@Serializable
data class StopTable(
    val format: Int = FORMAT_VERSION,
    val operator: String,
    /** Откуда взяты данные (страница перевозчика). */
    val source: String = "",
    /** Когда данные сверены с источником, yyyy-MM-dd. */
    val checkedAt: String? = null,
    val timeZone: String = "Europe/Warsaw",
    /** Действует с / по, yyyy-MM-dd. null = без ограничения. */
    val validFrom: String? = null,
    val validUntil: String? = null,
    /** Календарь праздников: PL или none. */
    val holidays: String = "PL",
    /** Типы дней: код -> по каким дням недели и в праздники ли ходит. */
    val dayTypes: Map<String, DayType> = emptyMap(),
    /** Пометки рейсов из легенды: код -> в какие даты не ходит / ходит дополнительно. */
    val notes: Map<String, TripNote> = emptyMap(),
    val patterns: List<TablePattern> = emptyList(),
) {
    /** Все остановки в порядке первого появления, по одному написанию на имя (для выбора «от/до»). */
    fun stopNames(): List<String> =
        patterns.flatMap { it.stops }.distinctBy { StopNames.normalize(it) }

    companion object {
        const val FORMAT_VERSION = 1
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): StopTable {
            val table = json.decodeFromString(serializer(), text)
            table.validate()
            return table
        }
    }

    /** Ошибки данных лучше увидеть при загрузке, а не пустым табло. */
    fun validate() {
        if (format > FORMAT_VERSION) throw TableException("Формат таблицы $format новее поддерживаемого $FORMAT_VERSION")
        if (holidays.lowercase() !in HOLIDAYS) throw TableException("holidays: PL или none, а не '$holidays'")
        readable("timeZone", timeZone) { ZoneId.of(it) }
        // Конструктор календаря разбирает сроки и дни недели, matches — пометки: опечатка видна сразу, а не в этот день.
        readable("validFrom, validUntil, dayTypes", "$validFrom, $validUntil, ${dayTypes.values.flatMap { it.days }}") { ServiceCalendar(this) }
        notes.forEach { (code, note) ->
            (note.skip + note.add).forEach { token -> readable("пометка '$code'", token) { ServiceCalendar.matches(it, LocalDate.of(2026, 1, 1)) } }
        }
        patterns.forEachIndexed { patternIndex, pattern ->
            val where = "линия ${pattern.line}, таблица ${patternIndex + 1}"
            if (pattern.dayType !in dayTypes) throw TableException("$where: неизвестный тип дней '${pattern.dayType}'")
            pattern.trips.forEachIndexed { tripIndex, trip ->
                val times = trip.times.trim().split(Regex("\\s+"))
                if (times.size != pattern.stops.size) {
                    throw TableException("$where, рейс ${tripIndex + 1}: ${times.size} времён на ${pattern.stops.size} остановок")
                }
                times.filter { it != NO_STOP }.forEach { time ->
                    if (!TIME.matches(time)) throw TableException("$where, рейс ${tripIndex + 1}: не время '$time'")
                }
                trip.notes.forEach { note ->
                    if (note !in notes) throw TableException("$where, рейс ${tripIndex + 1}: неизвестная пометка '$note'")
                }
            }
        }
    }
}

private fun readable(name: String, value: String, parse: (String) -> Unit) {
    try {
        parse(value)
    } catch (error: DateTimeException) {
        throw TableException("$name: не разобрать '$value'")
    } catch (error: IllegalArgumentException) {
        throw TableException("$name: не разобрать '$value'")
    }
}

private val HOLIDAYS = setOf("pl", "none")

/** Рейс не останавливается на этой остановке. */
const val NO_STOP = "-"
private val TIME = Regex("\\d{1,2}:\\d{2}")

@Serializable
data class DayType(
    /** MONDAY..SUNDAY */
    val days: List<String>,
    /** true = ходит и в праздники (в любой день недели); false = в праздники не ходит. */
    val onHolidays: Boolean = false,
)

@Serializable
data class TripNote(
    val text: String = "",
    /** Даты, когда рейс не ходит: "MM-dd", "easter" (Пасха), "easter+1" (смещение в днях), "yyyy-MM-dd". */
    val skip: List<String> = emptyList(),
    /** Даты, когда рейс ходит дополнительно, в том же формате. */
    val add: List<String> = emptyList(),
)

/** Одна таблица: линия, тип дней, остановки по порядку, рейсы (колонки). */
@Serializable
data class TablePattern(
    val line: String,
    val dayType: String,
    val stops: List<String>,
    val trips: List<TableTrip>,
    /** Конечная для табло; по умолчанию последняя остановка. */
    val headsign: String? = null,
)

/** Рейс: времена через пробел по остановкам таблицы, "-" = не останавливается. 24:10 = после полуночи. */
@Serializable
data class TableTrip(val times: String, val notes: List<String> = emptyList())

class TableException(message: String) : RuntimeException(message)
