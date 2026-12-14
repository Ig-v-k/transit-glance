package transitglance.android

/**
 * Что помещается в виджет заданной высоты. Чистая функция без Android: тестируется на JVM.
 * Ширина не учитывается: рейс всегда одна строка, текст сам уменьшается (autoSize в widget_journey.xml).
 *
 * Высота раздаётся по приоритету, пока есть место:
 * заголовок + 1 рейс → «обновлено HH:mm» → «Выходи через N мин» → ещё рейсы → подсказки под рейсами.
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
    /** Узкий виджет: короткие тексты («7 мин.» вместо «Выходи через 7 мин»), шрифт не уменьшается. */
    val compactText: Boolean = false,
) {
    companion object {
        /** Высоты элементов в dp, сверены с эмулятором (uiautomator bounds / плотность). */
        const val PADDING_DP = 8
        const val TITLE_DP = 16
        const val NOTE_DP = 15
        const val FOOTER_DP = 14
        /** Высота строки рейса при минимальном шрифте 12sp (autoSize не уменьшает ниже). */
        const val ROW_DP = 16

        /** Уже этой ширины (dp) колонка поездки не вмещает «Выходи через 7 мин». */
        const val COMPACT_WIDTH_DP = 250

        fun forSize(heightDp: Int, widthDp: Int, configuredRows: Int): WidgetLayout =
            forHeight(heightDp, configuredRows).copy(compactText = widthDp in 1 until COMPACT_WIDTH_DP)

        fun forHeight(heightDp: Int, configuredRows: Int): WidgetLayout {
            val maxRows = configuredRows.coerceAtLeast(1)
            var free = heightDp - PADDING_DP - TITLE_DP - ROW_DP

            fun take(height: Int): Boolean = (free >= height).also { fits -> if (fits) free -= height }

            val showUpdatedAt = take(FOOTER_DP)
            val showNote = take(NOTE_DP)
            var rows = 1
            while (rows < maxRows && take(ROW_DP)) rows++
            // Подсказки под рейсами: только если после всех рейсов остаётся запас на строку под каждым.
            val showDepartureNotes = rows == maxRows && free >= rows * ROW_DP
            return WidgetLayout(rows, showNote, showDepartureNotes, showUpdatedAt)
        }
    }
}
