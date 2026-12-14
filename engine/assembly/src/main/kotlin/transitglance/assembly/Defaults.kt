package transitglance.assembly

/** Профиль по умолчанию: SKM Gdańsk Przymorze-Uniwersytet <-> Gdańsk Śródmieście. */
object Defaults {
    const val TO_CENTER = "to-center"
    const val TO_HOME = "to-home"

    val skmPrzymorzeSrodmiescie = UserConfig(
        language = "ru",
        journeys = listOf(
            JourneyConfig(TO_CENTER, "→ Śródmieście", "Gdańsk Przymorze-Uniwersytet", "Gdańsk Śródmieście"),
            JourneyConfig(TO_HOME, "→ Przymorze", "Gdańsk Śródmieście", "Gdańsk Przymorze-Uniwersytet"),
        ),
        selector = SelectorConfig.All,
        adjusters = listOf(
            AdjusterConfig.Live(enabled = false),
            AdjusterConfig.Manual(enabled = true, minutes = 0),
        ),
        hints = listOf(
            HintConfig.LeaveIn(walkMinutes = mapOf(TO_CENTER to 7, TO_HOME to 3)),
            HintConfig.Gap(minutes = 30),
            HintConfig.TimetableFreshness(warnDays = 2),
        ),
    )

    /** Готовые варианты выбора направления (для экрана настроек). */
    fun selectorPresets(): Map<String, SelectorConfig> = mapOf(
        "all" to SelectorConfig.All,
        "time-of-day" to SelectorConfig.TimeOfDay(
            rules = listOf(
                TimeRuleConfig("04:00", "13:00", listOf(TO_CENTER)),
                TimeRuleConfig("13:00", "04:00", listOf(TO_HOME)),
            ),
        ),
        "nearest" to SelectorConfig.Nearest(maxDistanceMeters = 2000.0),
    )
}
