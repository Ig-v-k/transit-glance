package transitglance.android

import transitglance.assembly.DisplayConfig
import transitglance.text.CountdownStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WidgetLayoutTest {
    /** Сумма высот того, что решено показать, не должна выходить за высоту виджета. */
    private fun usedHeight(layout: WidgetLayout) =
        WidgetLayout.PADDING_DP + WidgetLayout.TITLE_DP +
            layout.departureRows * WidgetLayout.ROW_DP +
            (if (layout.showJourneyNote) WidgetLayout.NOTE_DP else 0) +
            (if (layout.showUpdatedAt) WidgetLayout.FOOTER_DP else 0)

    @Test
    fun `one row widget of about 100 dp shows updated-at line`() {
        // Регресс v0.2: 4x1 (~100 dp) прятал «обновлено N» при свободных 2-3 строках.
        val layout = WidgetLayout.forHeight(heightDp = 100, configuredRows = 3)

        assertTrue(layout.showUpdatedAt)
        assertTrue(layout.showJourneyNote)
        assertTrue(layout.departureRows >= 2)
        assertTrue(usedHeight(layout) <= 100)
    }

    @Test
    fun `smallest widget keeps one departure and updated-at`() {
        val layout = WidgetLayout.forHeight(heightDp = 56, configuredRows = 3)

        assertEquals(1, layout.departureRows)
        assertTrue(layout.showUpdatedAt)
        assertTrue(usedHeight(layout) <= 56)
    }

    @Test
    fun `tall widget shows everything up to configured rows`() {
        val layout = WidgetLayout.forHeight(heightDp = 250, configuredRows = 3)

        assertEquals(3, layout.departureRows)
        assertTrue(layout.showJourneyNote)
        assertTrue(layout.showDepartureNotes)
        assertTrue(layout.showUpdatedAt)
    }

    @Test
    fun `narrow column switches to compact texts`() {
        assertTrue(WidgetLayout.forSize(heightDp = 108, widthDp = 172, configuredRows = 3, journeyCount = 2).compactText)
        assertFalse(WidgetLayout.forSize(heightDp = 108, widthDp = 360, configuredRows = 3, journeyCount = 2).compactText)
    }

    @Test
    fun `column is one widget cell and extra journeys are hidden`() {
        val narrow = WidgetLayout.forSize(heightDp = 108, widthDp = 172, configuredRows = 3, journeyCount = 4)
        val wide = WidgetLayout.forSize(heightDp = 108, widthDp = 360, configuredRows = 3, journeyCount = 4)

        assertEquals(2 to 1, narrow.columns to narrow.gridRows, "2×1: две колонки, остальные «+2»")
        assertEquals(2, narrow.visibleJourneys)
        assertEquals(4, wide.columns)
    }

    @Test
    fun `tall narrow widget moves journeys to a second row`() {
        val layout = WidgetLayout.forSize(heightDp = 233, widthDp = 172, configuredRows = 3, journeyCount = 4)

        assertEquals(2 to 2, layout.columns to layout.gridRows)
        assertTrue(layout.showUpdatedAt)
        assertTrue(layout.departureRows >= 2)
    }

    @Test
    fun `fewer journeys than cells get wider columns`() {
        val layout = WidgetLayout.forSize(heightDp = 108, widthDp = 360, configuredRows = 3, journeyCount = 2)

        assertEquals(2, layout.columns)
        assertEquals(CountdownStyle.SHORT, layout.fittingCountdown(CountdownStyle.SHORT))
    }

    @Test
    fun `countdown gets shorter instead of the font when the column is narrow`() {
        val narrow = WidgetLayout.forSize(heightDp = 108, widthDp = 172, configuredRows = 3, journeyCount = 2)

        assertEquals(CountdownStyle.TINY, narrow.fittingCountdown(CountdownStyle.SHORT))
        assertEquals(CountdownStyle.TINY, narrow.fittingCountdown(CountdownStyle.LONG))
        assertEquals(CountdownStyle.MINIMAL, narrow.fittingCountdown(CountdownStyle.MINIMAL))
        assertEquals(CountdownStyle.NONE, narrow.fittingCountdown(CountdownStyle.NONE))
    }

    @Test
    fun `config countdown values are exactly the countdown styles in the same order`() {
        assertEquals(
            DisplayConfig.COUNTDOWN_STYLES,
            CountdownStyle.entries.map { it.name.lowercase() },
        )
    }

    @Test
    fun `one font size for all columns grows with the widget and stays in bounds`() {
        val small = WidgetLayout.forSize(heightDp = 108, widthDp = 172, configuredRows = 3, journeyCount = 2)
        val big = WidgetLayout.forSize(heightDp = 233, widthDp = 360, configuredRows = 3, journeyCount = 2)
        val smallSp = small.departureTextSp(small.fittingCountdown(CountdownStyle.SHORT), withNote = true)
        val bigSp = big.departureTextSp(big.fittingCountdown(CountdownStyle.SHORT), withNote = true)

        assertTrue(smallSp in WidgetLayout.MIN_TEXT_SP..WidgetLayout.MAX_TEXT_SP, "small=$smallSp")
        assertTrue(bigSp > smallSp, "big=$bigSp small=$smallSp")
        assertTrue(bigSp <= WidgetLayout.MAX_TEXT_SP)
    }

    @Test
    fun `never less than one departure`() {
        val layout = WidgetLayout.forHeight(heightDp = 10, configuredRows = 3)

        assertEquals(1, layout.departureRows)
        assertFalse(layout.showUpdatedAt)
    }

    @Test
    fun `layout always fits whenever height allows one departure`() {
        for (height in 40..300) {
            val layout = WidgetLayout.forHeight(height, configuredRows = 3)
            assertTrue(usedHeight(layout) <= height, "height=$height layout=$layout")
        }
    }

    @Test
    fun `large phone font leaves fewer rows and shorter texts instead of clipped ones`() {
        val normal = WidgetLayout.forSize(heightDp = 108, widthDp = 172, configuredRows = 3, journeyCount = 2)
        val large = WidgetLayout.forSize(heightDp = 108, widthDp = 172, configuredRows = 3, journeyCount = 2, fontScale = 1.5f)

        assertTrue(large.departureRows < normal.departureRows, "$large")
        assertTrue(large.fittingCountdown(CountdownStyle.SHORT) > normal.fittingCountdown(CountdownStyle.SHORT))
        for (scale in listOf(1f, 1.15f, 1.3f, 1.5f, 2f)) {
            for (height in 80..300) {
                val layout = WidgetLayout.forHeight(height, configuredRows = 3, fontScale = scale)
                val used = (usedHeight(layout) - WidgetLayout.PADDING_DP) * scale + WidgetLayout.PADDING_DP
                assertTrue(used <= height, "scale=$scale height=$height used=$used")
            }
        }
    }
}
