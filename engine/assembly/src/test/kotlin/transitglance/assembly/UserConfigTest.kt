package transitglance.assembly

import kotlin.test.Test
import kotlin.test.assertEquals

class UserConfigTest {
    @Test
    fun `default config survives json round trip`() {
        val text = UserConfig.format(Defaults.skmPrzymorzeSrodmiescie)

        assertEquals(Defaults.skmPrzymorzeSrodmiescie, UserConfig.parse(text))
    }

    @Test
    fun `every selector preset survives json round trip`() {
        Defaults.selectorPresets().values.forEach { preset ->
            val config = Defaults.skmPrzymorzeSrodmiescie.copy(selector = preset)
            assertEquals(config, UserConfig.parse(UserConfig.format(config)))
        }
    }
}
