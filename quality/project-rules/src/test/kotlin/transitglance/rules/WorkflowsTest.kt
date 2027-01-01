package transitglance.rules

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Сборка на GitHub видит ключ подписи: чужой код в ней закреплён. */
class WorkflowsTest {
    private val workflows = ProjectFiles.find { it.extension == "yml" && it.parentFile.name == "workflows" }

    @Test
    fun `actions are pinned to a commit and say which version it is`() {
        val uses = Regex("""uses:\s*(.+)""")
        val pinned = Regex("""[\w./-]+@[0-9a-f]{40} # v\d+(\.\d+)*""")
        val loose = workflows.flatMap { file ->
            uses.findAll(file.readText()).map { it.groupValues[1].trim() }.filterNot(pinned::matches).map { "${file.name}: $it" }
        }

        assertTrue(workflows.isNotEmpty())
        assertEquals(emptyList(), loose, "тег можно переставить на другой код, commit — нельзя")
    }
}
