package transitglance.table

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.MonthDay

/** В какие даты ходит рейс таблицы: тип дней + праздники + пометки из легенды. */
class ServiceCalendar(private val table: StopTable) {
    private val validFrom = table.validFrom?.let(LocalDate::parse)
    private val validUntil = table.validUntil?.let(LocalDate::parse)
    private val dayTypes = table.dayTypes.mapValues { (_, dayType) ->
        dayType.days.map { DayOfWeek.valueOf(it.uppercase()) }.toSet() to dayType.onHolidays
    }

    fun runs(pattern: TablePattern, trip: TableTrip, date: LocalDate): Boolean {
        if (validFrom != null && date.isBefore(validFrom)) return false
        if (validUntil != null && date.isAfter(validUntil)) return false
        val notes = trip.notes.mapNotNull { table.notes[it] }
        if (notes.any { note -> note.add.any { token -> matches(token, date) } }) return true
        if (notes.any { note -> note.skip.any { token -> matches(token, date) } }) return false
        val (days, onHolidays) = dayTypes[pattern.dayType] ?: return false
        return if (isHoliday(date)) onHolidays else date.dayOfWeek in days
    }

    fun isHoliday(date: LocalDate): Boolean = when (table.holidays.lowercase()) {
        "pl" -> PolishHolidays.isHoliday(date)
        else -> false
    }

    companion object {
        /** "MM-dd", "yyyy-MM-dd", "easter", "easter+N" / "easter-N". */
        fun matches(token: String, date: LocalDate): Boolean {
            val trimmed = token.trim().lowercase()
            if (trimmed.startsWith("easter")) {
                val offset = trimmed.removePrefix("easter").ifEmpty { "0" }.removePrefix("+").toLong()
                return date == PolishHolidays.easterSunday(date.year).plusDays(offset)
            }
            if (trimmed.length == 10) return date == LocalDate.parse(trimmed)
            return MonthDay.from(date) == MonthDay.parse("--$trimmed")
        }
    }
}

/** Ustawowo wolne dni w Polsce (с 2025 года и Wigilia 24.12). */
object PolishHolidays {
    private val fixed = listOf("01-01", "01-06", "05-01", "05-03", "08-15", "11-01", "11-11", "12-25", "12-26")
        .map { MonthDay.parse("--$it") }

    fun isHoliday(date: LocalDate): Boolean {
        if (MonthDay.from(date) in fixed) return true
        if (date.year >= 2025 && date.monthValue == 12 && date.dayOfMonth == 24) return true
        val easter = easterSunday(date.year)
        // Пасха, понедельник Пасхи, Троица (+49), Божье Тело (+60).
        return date == easter || date == easter.plusDays(1) || date == easter.plusDays(49) || date == easter.plusDays(60)
    }

    /** Григорианская Пасха (алгоритм Meeus/Jones/Butcher; однобуквенные имена = обозначения алгоритма). */
    fun easterSunday(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }
}
