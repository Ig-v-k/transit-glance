package transitglance.rules

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Правила из docs/ARCHITECTURE.md, «Модули и зависимости». */
class ModuleDependenciesTest {
    private val projectDependency = Regex("""project\("(:[^"]+)"\)""")

    /** Модуль -> модули, от которых он зависит. */
    private val dependencies: Map<String, Set<String>> = ProjectFiles.find { it.name == "build.gradle.kts" && it.parentFile != ProjectFiles.root }
        .associate { file ->
            ":" + ProjectFiles.path(file.parentFile).replace('/', ':') to
                projectDependency.findAll(file.readText()).map { it.groupValues[1] }.toSet()
        }

    private fun allowed(module: String): Set<String> = when {
        module.startsWith(":mechanisms:") || module == ":ui:text" -> setOf(":engine:core")
        module == ":engine:assembly" -> dependencies.keys.filter { it.startsWith(":mechanisms:") }.toSet() + ":engine:core"
        module.startsWith(":ui:") -> setOf(":engine:assembly", ":ui:text")
        else -> emptySet()
    }

    @Test
    fun `modules depend only on what the architecture allows`() {
        assertTrue(":engine:core" in dependencies && ":ui:android" in dependencies, "найдены модули: ${dependencies.keys}")

        val forbidden = dependencies.mapValues { (module, used) -> used - allowed(module) }.filterValues { it.isNotEmpty() }

        assertEquals(emptyMap(), forbidden, "лишние зависимости (docs/ARCHITECTURE.md)")
    }
}
