package transitglance.assembly

import kotlin.test.Test
import kotlin.test.assertEquals

class UserConfigTest {
    @Test
    fun `default config survives json round trip`() {
        val text = UserConfig.format(Defaults.firstRun)

        assertEquals(Defaults.firstRun, UserConfig.parse(text))
    }

    @Test
    fun `every selector preset survives json round trip`() {
        Defaults.selectorPresets(Defaults.firstRun.journeys).values.forEach { preset ->
            val config = Defaults.firstRun.copy(selector = preset)
            assertEquals(config, UserConfig.parse(UserConfig.format(config)))
        }
    }

    @Test
    fun `time of day preset uses the journeys of this config`() {
        val journeys = listOf(
            JourneyConfig("bus", "→ Gdańsk", "Pruszcz Gd., Matejki", "Gdańsk, D.A."),
            JourneyConfig("bus-back", "→ Pruszcz", "Gdańsk, D.A.", "Pruszcz Gd., Matejki"),
        )

        val preset = Defaults.selectorPresets(journeys).getValue("time-of-day") as SelectorConfig.TimeOfDay

        assertEquals(listOf(listOf("bus"), listOf("bus-back")), preset.rules.map { it.journeys })
        assertEquals(SelectorConfig.TimeOfDay(), Defaults.selectorPresets(emptyList())["time-of-day"])
    }

    @Test
    fun `new config loads delays over wifi only but a written live on keeps its meaning`() {
        val offered = Defaults.firstRun.adjusters.filterIsInstance<AdjusterConfig.Live>().single()
        val written = CompactConfig.parse(CompactConfig.format(Defaults.firstRun).replace(Regex("(?m)^live .*$"), "live on"))

        assertEquals(true, offered.onlyOnWifi)
        assertEquals(false, written.adjusters.filterIsInstance<AdjusterConfig.Live>().single().onlyOnWifi)
    }
}
