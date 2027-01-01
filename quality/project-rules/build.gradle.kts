// Правила проекта как тесты: зависимости модулей, ссылки и учёт в документации (AGENTS.md, «Что проверяется само»).
// Кода приложения здесь нет.
plugins {
    kotlin("jvm")
}

tasks.test {
    // Тесты читают файлы всего проекта: без этого Gradle не заметит правку документа и возьмёт старый результат.
    inputs.files(
        fileTree(rootDir) {
            include("**/*.md", "**/build.gradle.kts", "**/*.kt", "**/*.xml", "**/*.yml")
            exclude("**/build/**", "**/.gradle/**")
        },
    ).withPropertyName("projectFiles").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("project.root", rootDir.path)
}
