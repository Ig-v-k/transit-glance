package transitglance.rules

import java.io.File
import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Документация не врёт там, где это можно проверить: ссылки, номера, статусы, версия. */
class DocumentationTest {
    private val documents = ProjectFiles.find { it.extension == "md" }

    @Test
    fun `relative links lead to existing files`() {
        val link = Regex("""\]\(([^)\s]+)\)""")
        // Ссылка внутри кода — пример, а не ссылка.
        val code = Regex("""(?s)```.*?```|`[^`\n]*`""")
        val broken = documents.flatMap { document ->
            link.findAll(document.readText().replace(code, "")).map { it.groupValues[1] }
                .filterNot { it.contains("://") || it.startsWith("#") || it.startsWith("mailto:") }
                .filterNot { File(document.parentFile, URLDecoder.decode(it.substringBefore('#'), "UTF-8")).exists() }
                .map { "${ProjectFiles.path(document)}: $it" }
        }

        assertEquals(emptyList(), broken)
    }

    @Test
    fun `documents named in code exist`() {
        val mention = Regex("""docs/[\w./-]+\.md""")
        val code = ProjectFiles.find { it.extension in setOf("kt", "kts", "xml", "yml") }
        val broken = code.flatMap { file ->
            mention.findAll(file.readText()).map { it.value }.filterNot { File(ProjectFiles.root, it).exists() }.map { "${ProjectFiles.path(file)}: $it" }
        }

        assertEquals(emptyList(), broken)
    }

    @Test
    fun `every decision is listed in the index`() {
        val index = ProjectFiles.text("docs/adr/README.md")
        val missing = documents.filter { it.parentFile.name == "adr" && it.name != "README.md" }.map { it.name }.filterNot { "($it)" in index }

        assertEquals(emptyList(), missing, "нет в docs/adr/README.md")
    }

    @Test
    fun `tasks have unique numbers and known statuses`() {
        assertRegister("docs/ROADMAP.md", "#", Regex("""\d+[a-z]?"""), setOf("ГОТОВО", "В РАБОТЕ", "ДАЛЬШЕ"))
    }

    @Test
    fun `ideas have unique numbers and known statuses`() {
        assertRegister("docs/IDEAS.md", "№", Regex("""И-\d+"""), setOf("НОВАЯ", "ПРИНЯТА", "СДЕЛАНА", "ОТЛОЖЕНА", "ОТКЛОНЕНА"))
    }

    @Test
    fun `application version has release notes`() {
        val version = Regex("""versionName = "([^"]+)"""").find(ProjectFiles.text("ui/android/build.gradle.kts"))!!.groupValues[1]

        assertTrue(
            Regex("""(?m)^## ${Regex.escape(version)}( |$)""").containsMatchIn(ProjectFiles.text("CHANGELOG.md")),
            "нет раздела «## $version» в CHANGELOG.md: без него workflow release не соберёт заметки",
        )
    }

    /** Все таблицы файла, у которых первая колонка [idColumn]: номера не повторяются, статус из списка. */
    private fun assertRegister(path: String, idColumn: String, idFormat: Regex, statuses: Set<String>) {
        val ids = mutableListOf<String>()
        val problems = mutableListOf<String>()
        var header: List<String>? = null
        for (line in ProjectFiles.text(path).lines()) {
            if (!line.startsWith("|")) {
                header = null
                continue
            }
            val cells = line.trim().trim('|').split('|').map { it.trim() }
            val columns = header
            when {
                columns == null -> header = cells
                cells.all { cell -> cell.all { it == '-' || it == ':' } } -> Unit
                columns.first() == idColumn -> {
                    ids += cells.first()
                    if (!idFormat.matches(cells.first())) problems += "номер: $line"
                    if (cells.size != columns.size) problems += "колонок ${cells.size} вместо ${columns.size}: $line"
                    if (cells.getOrNull(columns.indexOf("Статус")) !in statuses) problems += "статус: $line"
                }
            }
        }
        problems += ids.groupBy { it }.filterValues { it.size > 1 }.keys.map { "номер повторяется: $it" }

        assertTrue(ids.isNotEmpty(), "в $path нет таблицы с колонкой «$idColumn»")
        assertEquals(emptyList(), problems, path)
    }
}
