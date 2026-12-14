package transitglance.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WidgetLayoutTest {
    @Test
    fun `one row widget shows title and one or two departures only`() {
        val layout = WidgetLayout.forHeight(heightDp = 50, configuredRows = 3)

        assertTrue(layout.departureRows in 1..2)
        assertFalse(layout.showJourneyNote)
        assertFalse(layout.showUpdatedAt)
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
    fun `never less than one departure`() {
        assertEquals(1, WidgetLayout.forHeight(heightDp = 10, configuredRows = 3).departureRows)
    }
}
