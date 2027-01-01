package transitglance.text

/** Тексты подсказок и надписей. Новый язык = ещё одна карта здесь (docs/CONFIG.md, поле language). */
object Messages {
    private val ru = mapOf(
        "in-minutes" to "через {minutes} мин",
        "in-minutes-short" to "{minutes} мин",
        "in-minutes-tiny" to "{minutes} м",
        "in-minutes-minimal" to "{minutes}′",
        "now" to "сейчас",
        "leave-in" to "Выходи через {minutes} мин",
        "leave-now" to "Выходи сейчас!",
        "leave-in-short" to "{minutes} мин.",
        "leave-in-tiny" to "{minutes} м",
        "leave-now-short" to "Выходи!",
        "unreachable" to "не успеть",
        "gap" to "дальше перерыв {minutes} мин",
        "timetable-expiring" to "Расписание кончается через {days} дн.: открой приложение и обнови",
        "timetable-expired" to "Расписание устарело: обнови его",
        "live-offline" to "Без сети: только расписание",
        "live-wifi-only" to "Опоздания — только по Wi-Fi",
        "live-failed" to "Опоздания недоступны",
        "live-stale" to "Данные об опозданиях старые ({minutes} мин)",
        "no-departures" to "Нет рейсов",
        "no-timetable" to "Нет расписания: нажми, чтобы скачать",
        "updated-at" to "обновлено {time}",
        "hidden-journeys" to "ещё {count}: растяни виджет",
        "hidden-journeys-short" to "+{count}",
        "background-restricted" to "Батарея «ограничено»: виджет не обновляется",
    )
    private val pl = mapOf(
        "in-minutes" to "za {minutes} min",
        "in-minutes-short" to "{minutes} min",
        "in-minutes-tiny" to "{minutes} m",
        "in-minutes-minimal" to "{minutes}′",
        "now" to "teraz",
        "leave-in" to "Wyjdź za {minutes} min",
        "leave-now" to "Wychodź teraz!",
        "leave-in-short" to "{minutes} min.",
        "leave-in-tiny" to "{minutes} m",
        "leave-now-short" to "Wychodź!",
        "unreachable" to "nie zdążysz",
        "gap" to "potem przerwa {minutes} min",
        "timetable-expiring" to "Rozkład kończy się za {days} dni: otwórz aplikację i odśwież",
        "timetable-expired" to "Rozkład nieaktualny: odśwież",
        "live-offline" to "Brak sieci: tylko rozkład",
        "live-wifi-only" to "Opóźnienia tylko przez Wi-Fi",
        "live-failed" to "Opóźnienia niedostępne",
        "live-stale" to "Stare dane o opóźnieniach ({minutes} min)",
        "no-departures" to "Brak kursów",
        "no-timetable" to "Brak rozkładu: dotknij, aby pobrać",
        "updated-at" to "aktualizacja {time}",
        "hidden-journeys" to "jeszcze {count}: rozciągnij widżet",
        "hidden-journeys-short" to "+{count}",
        "background-restricted" to "Bateria «ograniczona»: widżet się nie odświeża",
    )
    private val en = mapOf(
        "in-minutes" to "in {minutes} min",
        "in-minutes-short" to "{minutes} min",
        "in-minutes-tiny" to "{minutes} m",
        "in-minutes-minimal" to "{minutes}′",
        "now" to "now",
        "leave-in" to "Leave in {minutes} min",
        "leave-now" to "Leave now!",
        "leave-in-short" to "{minutes} min.",
        "leave-in-tiny" to "{minutes} m",
        "leave-now-short" to "Leave!",
        "unreachable" to "too late",
        "gap" to "then {minutes} min gap",
        "timetable-expiring" to "Timetable ends in {days} days: open the app to update",
        "timetable-expired" to "Timetable outdated: update it",
        "live-offline" to "Offline: schedule only",
        "live-wifi-only" to "Delays over Wi-Fi only",
        "live-failed" to "Delays unavailable",
        "live-stale" to "Delay data is old ({minutes} min)",
        "no-departures" to "No departures",
        "no-timetable" to "No timetable: tap to download",
        "updated-at" to "updated {time}",
        "hidden-journeys" to "{count} more: widen the widget",
        "hidden-journeys-short" to "+{count}",
        "background-restricted" to "Battery «restricted»: widget does not update",
    )
    internal val languages = mapOf("ru" to ru, "pl" to pl, "en" to en)

    /** Есть ли текст для кода (например, короткий вариант «<код>-short»). */
    fun has(language: String, code: String): Boolean = languages[language]?.containsKey(code) == true || en.containsKey(code)

    fun text(language: String, code: String, args: Map<String, String> = emptyMap()): String {
        val template = languages[language]?.get(code) ?: en[code] ?: code
        return args.entries.fold(template) { text, (name, value) -> text.replace("{$name}", value) }
    }
}
