package transitglance.android

import transitglance.text.CountdownStyle
import kotlin.math.ceil

/**
 * Раскладка виджета заданного размера. Чистая функция без Android: тестируется на JVM.
 *
 * Сетка: **колонка = клетка виджета** (~[CELL_WIDTH_DP]). В 2×1 помещаются 2 поездки, в 4×1 — 4.
 * Если поездок больше, чем колонок, и виджет высокий, поездки переносятся во второй ряд; остальные
 * скрываются, внизу «+N». Порядок поездок = порядок профиля (выбор направления уже применён).
 *
 * Внутри блока поездки высота раздаётся по приоритету, пока есть место:
 * заголовок + 1 рейс → «обновлено HH:mm» → «Выходи через N мин» → ещё рейсы → подсказки под рейсами.
 *
 * Шрифт рейсов один на весь виджет ([departureTextSp]): соседние колонки одинаковые. Не влезает
 * отсчёт — укорачивается формат («13 мин» → «13 м» → «13′» → без отсчёта), а не шрифт (решение владельца).
 *
 * Крупный шрифт в настройках телефона ([fontScale]) занимает больше места: строк и символов помещается меньше.
 */
data class WidgetLayout(
    /** Сколько рейсов на поездку. */
    val departureRows: Int,
    /** Строка «Выходи через N мин» (место резервируется во всех колонках). */
    val showJourneyNote: Boolean,
    /** Подсказки под рейсом («дальше перерыв 40 мин»). */
    val showDepartureNotes: Boolean,
    /** Нижняя строка «обновлено 12:20» (важные предупреждения показываются всегда). */
    val showUpdatedAt: Boolean,
    /** Узкая колонка: короткие тексты («7 мин.» вместо «Выходи через 7 мин»). */
    val compactText: Boolean = false,
    /** Колонок в ряду. */
    val columns: Int = 1,
    /** Рядов поездок. */
    val gridRows: Int = 1,
    /** Ширина колонки, dp (0 = неизвестна). */
    val columnWidthDp: Int = 0,
    /** Высота блока поездки, dp. */
    val blockHeightDp: Int = 0,
    /** Размер шрифта из настроек телефона: 1sp = [fontScale] dp. */
    val fontScale: Float = 1f,
) {
    /** Сколько поездок помещается. */
    val visibleJourneys: Int get() = columns * gridRows

    /** Самый длинный формат отсчёта, не длиннее настроенного, при котором строка рейса влезает в колонку. */
    fun fittingCountdown(configured: CountdownStyle): CountdownStyle {
        if (columnWidthDp <= 0) return configured
        val shorterOrSame = CountdownStyle.entries.dropWhile { it != configured }
        return shorterOrSame.firstOrNull { style -> lineWidthDp(lineChars(style), MIN_TEXT_SP * fontScale) <= columnWidthDp }
            ?: CountdownStyle.NONE
    }

    /** Один размер шрифта рейсов для всех колонок: по высоте строки и ширине колонки, от 12 до 26sp. */
    fun departureTextSp(style: CountdownStyle, withNote: Boolean): Float {
        val linesHeight = blockHeightDp / fontScale - TITLE_DP - (if (withNote) NOTE_DP else 0)
        val lineCount = departureRows * (if (showDepartureNotes) 2 else 1)
        val byHeight = linesHeight / lineCount.coerceAtLeast(1) / LINE_HEIGHT_PER_SP
        val byWidth = if (columnWidthDp > 0) columnWidthDp / fontScale / (lineChars(style) * CHAR_WIDTH_PER_SP) else MAX_TEXT_SP
        return minOf(byHeight, byWidth, MAX_TEXT_SP).coerceAtLeast(MIN_TEXT_SP)
    }

    companion object {
        /** Высоты строк при обычном шрифте (в разметке они в sp), сверены с эмулятором (uiautomator bounds / плотность). */
        const val PADDING_DP = 8
        const val TITLE_DP = 16
        const val NOTE_DP = 15
        const val FOOTER_DP = 14
        /** Высота строки рейса при минимальном шрифте 12sp. */
        const val ROW_DP = 16
        /** Поля виджета по горизонтали (widget_glance.xml) и отступ справа у блока (widget_journey.xml). */
        const val SIDE_PADDING_DP = 20
        const val BLOCK_GAP_DP = 6

        /** Ширина клетки лаунчера: 2×1 ≈ 172 dp, 4×1 ≈ 360 dp (лог TransitGlance на эмуляторе). */
        const val CELL_WIDTH_DP = 86
        /** Блок во втором ряду имеет смысл, если в него влезают заголовок, подсказка и два рейса. */
        const val MIN_BLOCK_DP = TITLE_DP + NOTE_DP + 2 * ROW_DP

        /** Уже этой ширины колонка не вмещает «Выходи через 7 мин». */
        const val COMPACT_COLUMN_DP = 120

        const val MIN_TEXT_SP = 12f
        const val MAX_TEXT_SP = 26f
        /** sans-serif-condensed: средняя ширина символа и высота строки на 1sp. */
        const val CHAR_WIDTH_PER_SP = 0.52f
        const val LINE_HEIGHT_PER_SP = 1.25f

        /** Символов в строке рейса «14:51 +2  13 мин» для формата отсчёта (с запасом на опоздание). */
        fun lineChars(style: CountdownStyle): Int = when (style) {
            CountdownStyle.LONG -> 18
            CountdownStyle.SHORT -> 13
            CountdownStyle.TINY -> 11
            CountdownStyle.MINIMAL -> 10
            CountdownStyle.NONE -> 6
        }

        private fun lineWidthDp(chars: Int, textSp: Float) = chars * CHAR_WIDTH_PER_SP * textSp

        fun forSize(heightDp: Int, widthDp: Int, configuredRows: Int, journeyCount: Int = 1, fontScale: Float = 1f): WidgetLayout {
            val journeys = journeyCount.coerceAtLeast(1)
            val cells = if (widthDp > 0) (widthDp / CELL_WIDTH_DP).coerceAtLeast(1) else journeys
            val columns = minOf(journeys, cells)
            val content = heightDp - PADDING_DP
            val footerDp = scaled(FOOTER_DP, fontScale)
            // Второй ряд поездок — только если остальные не влезли в первый и высоты хватает на полноценный блок.
            val neededRows = (journeys + columns - 1) / columns
            val fittingRows = ((content - footerDp) / scaled(MIN_BLOCK_DP, fontScale)).coerceAtLeast(1)
            val gridRows = minOf(neededRows, fittingRows)
            val block = if (gridRows == 1) {
                forHeight(heightDp, configuredRows, fontScale = fontScale)
            } else {
                val blockHeight = (content - footerDp) / gridRows
                forHeight(blockHeight + PADDING_DP, configuredRows, withFooter = false, fontScale = fontScale).copy(showUpdatedAt = true)
            }
            val blockHeightDp = if (gridRows == 1) content - (if (block.showUpdatedAt) footerDp else 0) else (content - footerDp) / gridRows
            val columnWidthDp = if (widthDp > 0) (widthDp - SIDE_PADDING_DP) / columns - BLOCK_GAP_DP else 0
            return block.copy(
                compactText = columnWidthDp > 0 && columnWidthDp < COMPACT_COLUMN_DP * fontScale,
                columns = columns,
                gridRows = gridRows,
                columnWidthDp = columnWidthDp,
                blockHeightDp = blockHeightDp,
            )
        }

        fun forHeight(heightDp: Int, configuredRows: Int, withFooter: Boolean = true, fontScale: Float = 1f): WidgetLayout {
            val maxRows = configuredRows.coerceAtLeast(1)
            val rowDp = scaled(ROW_DP, fontScale)
            var free = heightDp - PADDING_DP - scaled(TITLE_DP, fontScale) - rowDp

            fun take(height: Int): Boolean = (free >= height).also { fits -> if (fits) free -= height }

            val showUpdatedAt = withFooter && take(scaled(FOOTER_DP, fontScale))
            val showNote = take(scaled(NOTE_DP, fontScale))
            var rows = 1
            while (rows < maxRows && take(rowDp)) rows++
            // Подсказки под рейсами: только если после всех рейсов остаётся запас на строку под каждым.
            val showDepartureNotes = rows == maxRows && free >= rows * rowDp
            return WidgetLayout(rows, showNote, showDepartureNotes, showUpdatedAt, blockHeightDp = heightDp - PADDING_DP, fontScale = fontScale)
        }

        private fun scaled(heightDp: Int, fontScale: Float) = ceil(heightDp * fontScale).toInt()
    }
}
