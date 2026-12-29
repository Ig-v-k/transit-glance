package transitglance.assembly

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SharedConfigTest {
    @Test
    fun `shared file restores the same config`() {
        assertEquals(Defaults.firstRun, SharedConfig.read(SharedConfig.write(Defaults.firstRun)))
    }

    @Test
    fun `json and text with byte order mark are accepted`() {
        assertEquals(Defaults.firstRun, SharedConfig.read(UserConfig.format(Defaults.firstRun)))
        assertEquals(Defaults.firstRun, SharedConfig.read("\uFEFF" + SharedConfig.write(Defaults.firstRun)))
    }

    @Test
    fun `file without journeys is rejected`() {
        for (text in listOf("", "# заметка", "{}", """{"name":"другая программа"}""")) {
            assertFailsWith<SharedConfig.InvalidFileException>(text) { SharedConfig.read(text) }
        }
    }

    @Test
    fun `foreign text names the line`() {
        val error = assertFailsWith<CompactConfig.ParseException> { SharedConfig.read("\nКупить молоко") }

        assertEquals(2, error.lineNumber)
    }

    @Test
    fun `only https addresses are accepted, in sources and in live delays of any profile`() {
        val localFile = Defaults.firstRun.copy(sources = listOf(SourceConfig.Gtfs(id = Defaults.SKM_SOURCE, gtfsUrl = "file:///sdcard/a.zip")))
        val plainHttp = Defaults.firstRun.copy(
            profiles = listOf(ProfileConfig("p", adjusters = listOf(AdjusterConfig.Live(url = "http://example.org/live.json")))),
        )

        for (config in listOf(localFile, plainHttp)) {
            val error = assertFailsWith<SharedConfig.InvalidFileException> { SharedConfig.read(UserConfig.format(config)) }
            assertTrue(error.message!!.startsWith("Адрес не https"))
        }
    }

    @Test
    fun `addresses skip builtin tables and disabled live delays and repeat nothing`() {
        val live = AdjusterConfig.Live(enabled = true)
        val config = Defaults.firstRun.copy(profiles = listOf("a", "b").map { ProfileConfig(it, adjusters = listOf(live)) })

        assertEquals(listOf("https://mkuran.pl/gtfs/polish_trains.zip"), SharedConfig.addresses(Defaults.firstRun))
        assertEquals(
            listOf("https://mkuran.pl/gtfs/polish_trains.zip", "https://mkuran.pl/gtfs/polish_trains/updates.json"),
            SharedConfig.addresses(config),
        )
    }
}
