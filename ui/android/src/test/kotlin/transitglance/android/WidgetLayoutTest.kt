package transitglance.android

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
    fun `narrow widget switches to compact texts`() {
        assertTrue(WidgetLayout.forSize(heightDp = 108, widthDp = 172, configuredRows = 3).compactText)
        assertFalse(WidgetLayout.forSize(heightDp = 108, widthDp = 360, configuredRows = 3).compactText)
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
}
