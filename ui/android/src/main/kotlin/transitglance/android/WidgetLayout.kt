package transitglance.android

/**
 * Что помещается в виджет заданной высоты. Чистая функция без Android: тестируется на JVM.
 * Ширина не учитывается: рейс всегда одна строка, текст сам уменьшается (autoSize в widget_journey.xml).
 */
data class WidgetLayout(
    /** Сколько рейсов на поездку. */
    val departureRows: Int,
    /** Строка «Выходи через N мин». */
    val showJourneyNote: Boolean,
    /** Подсказки под рейсом («дальше перерыв 40 мин»). */
    val showDepartureNotes: Boolean,
    /** Нижняя строка «обновлено 12:20» (важные предупреждения показываются всегда). */
    val showUpdatedAt: Boolean,
) {
    companion object {
        private const val PADDING_DP = 8
        private const val TITLE_DP = 16
        private const val NOTE_DP = 15
        private const val FOOTER_DP = 14
        /** Минимальная высота строки рейса (autoSize может уменьшить шрифт до 9sp). */
        private const val ROW_DP = 15

        fun forHeight(heightDp: Int, configuredRows: Int): WidgetLayout {
            val tall = heightDp >= 150
            val showNote = heightDp >= 90
            val fixed = PADDING_DP + TITLE_DP + (if (showNote) NOTE_DP else 0) + (if (tall) FOOTER_DP else 0)
            val rowsThatFit = ((heightDp - fixed) / ROW_DP).coerceAtLeast(1)
            return WidgetLayout(
                departureRows = rowsThatFit.coerceAtMost(configuredRows.coerceAtLeast(1)),
                showJourneyNote = showNote,
                showDepartureNotes = tall,
                showUpdatedAt = tall,
            )
        }
    }
}
