package transitglance.assembly

import java.io.File
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ConfigStoreTest {
    private val directory = createTempDirectory("tg-config").toFile()
    private val store = ConfigStore(directory)
    private val mine = Defaults.firstRun.copy(language = "pl")

    @Test
    fun `first run writes the default config`() {
        assertEquals(Defaults.firstRun, store.load())
        assertEquals(Defaults.firstRun, UserConfig.parse(File(directory, "config.json").readText()))
    }

    @Test
    fun `unreadable config is set aside and the app still opens`() {
        for (text in listOf("", "{\"language\":\"pl\",\"jour", "{\"selector\":{\"type\":\"будущий\"}}")) {
            File(directory, "config.json").writeText(text)

            assertEquals(Defaults.firstRun, store.load(), text)
            assertEquals(text, store.takeBroken())
            assertNull(store.takeBroken(), "показываем один раз")
            assertEquals(Defaults.firstRun, store.load())
        }
    }

    @Test
    fun `previous config is used when the current one is unreadable`() {
        store.save(mine)
        store.keepPrevious()
        File(directory, "config.json").writeText("не конфиг")

        assertEquals(mine, store.load())
    }

    @Test
    fun `reader never sees a half written config`() {
        store.save(mine)
        val writer = thread { repeat(200) { index -> store.save(if (index % 2 == 0) Defaults.firstRun else mine) } }

        while (writer.isAlive) store.load()

        assertNull(store.takeBroken())
    }
}
