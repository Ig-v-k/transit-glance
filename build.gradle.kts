import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.0.21" apply false
    kotlin("plugin.serialization") version "2.0.21" apply false
    kotlin("android") version "2.0.21" apply false
    id("com.android.application") version "8.10.1" apply false
    // Покрытие тестами (только сборка, в приложение не попадает): docs/adr/0004-ci-and-coverage.md
    id("org.jetbrains.kotlinx.kover") version "0.9.1"
}

// Модули с логикой (JVM), чьё покрытие сводится в один отчёт: ./gradlew koverXmlReport
val coveredModules = listOf(
    ":engine:core",
    ":engine:assembly",
    ":mechanisms:source-gtfs",
    ":mechanisms:source-table",
    ":mechanisms:adjust-live",
    ":mechanisms:adjust-manual",
    ":mechanisms:select-journey",
    ":mechanisms:hints",
    ":ui:text",
)

dependencies {
    coveredModules.forEach { modulePath -> add("kover", project(modulePath)) }
}

// Общие настройки JVM-модулей: байткод Java 17 (работает и на Android, и на десктопе).
subprojects {
    plugins.withId("org.jetbrains.kotlin.jvm") {
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension> {
            compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        }
        dependencies.add("testImplementation", "org.jetbrains.kotlin:kotlin-test")
        tasks.withType<Test>().configureEach { useJUnitPlatform() }
        apply(plugin = "org.jetbrains.kotlinx.kover")
    }
}
