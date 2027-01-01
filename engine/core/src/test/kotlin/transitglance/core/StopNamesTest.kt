package transitglance.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StopNamesTest {
    @Test
    fun `case, diacritics and punctuation do not matter`() {
        assertTrue(StopNames.same("Gdansk Glowny", "Gdańsk Główny"))
        assertTrue(StopNames.same("Gdańska/ D.A.", "gdańska D.A."))
    }

    @Test
    fun `names in other alphabets differ from each other`() {
        assertFalse(StopNames.same("Київ", "Львів"))
        assertFalse(StopNames.same("Αθήνα", "Πάτρα"))
        assertTrue(StopNames.same("київ", "КИЇВ"))
    }

    @Test
    fun `name without letters and digits matches nothing`() {
        assertFalse(StopNames.same("...", "—"))
    }
}
