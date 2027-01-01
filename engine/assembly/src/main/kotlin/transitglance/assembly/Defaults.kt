package transitglance.assembly

/**
 * Конфиг первого запуска: SKM Gdańsk Główny <-> Gdynia Główna.
 * Источник `pks` (встроенная таблица PKS Starogard) подключён, но поездок по нему нет:
 * пользователь добавляет свои «от/до» в компактном конфиге (docs/CONFIG.md).
 */
object Defaults {
    const val TO_GDYNIA = "to-gdynia"
    const val TO_GDANSK = "to-gdansk"
    const val SKM_SOURCE = "skm"
    const val PKS_SOURCE = "pks"

    /** Опоздания в новом конфиге: выключены, а если включить — только по Wi-Fi (весь фид Польши каждые 5 минут). */
    val live = AdjusterConfig.Live(enabled = false, onlyOnWifi = true)

    val firstRun = UserConfig(
        language = "ru",
        sources = listOf(
            SourceConfig.Gtfs(id = SKM_SOURCE),
            SourceConfig.Table(id = PKS_SOURCE, url = "builtin:pks-starogard"),
        ),
        journeys = listOf(
            JourneyConfig(TO_GDYNIA, "→ Gdynia", "Gdańsk Główny", "Gdynia Główna", SKM_SOURCE),
            JourneyConfig(TO_GDANSK, "→ Gdańsk", "Gdynia Główna", "Gdańsk Główny", SKM_SOURCE),
        ),
        selector = SelectorConfig.All,
        adjusters = listOf(
            live,
            AdjusterConfig.Manual(enabled = true, minutes = 0),
        ),
        hints = listOf(
            HintConfig.LeaveIn(walkMinutes = mapOf(TO_GDYNIA to 7, TO_GDANSK to 3)),
            HintConfig.Gap(minutes = 30),
            HintConfig.TimetableFreshness(warnDays = 2),
        ),
    )

    /**
     * Готовые варианты выбора направления (для экрана настроек). «По времени»: до 13:00 — поездки от остановки
     * первой поездки списка, потом остальные («утром туда, потом обратно»).
     */
    fun selectorPresets(journeys: List<JourneyConfig>): Map<String, SelectorConfig> = mapOf(
        "all" to SelectorConfig.All,
        "time-of-day" to journeys.partition { it.from == journeys.first().from }.let { (there, back) ->
            SelectorConfig.TimeOfDay(
                rules = listOf(
                    TimeRuleConfig("04:00", "13:00", there.map { it.id }),
                    TimeRuleConfig("13:00", "04:00", back.map { it.id }),
                ).filter { it.journeys.isNotEmpty() },
            )
        },
        "nearest" to SelectorConfig.Nearest(maxDistanceMeters = 2000.0),
    )
}
