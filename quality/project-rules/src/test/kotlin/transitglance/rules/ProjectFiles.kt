package transitglance.rules

import java.io.File

/** Файлы проекта, которые читают проверки. */
internal object ProjectFiles {
    val root = File(System.getProperty("project.root"))
    private val skippedDirectories = setOf("build", ".gradle", ".git", ".kotlin", ".idea")

    fun find(accepts: (File) -> Boolean): List<File> =
        root.walkTopDown().onEnter { it.name !in skippedDirectories }.filter { it.isFile && accepts(it) }.toList()

    fun text(path: String): String = File(root, path).readText()

    fun path(file: File): String = file.relativeTo(root).invariantSeparatorsPath
}
