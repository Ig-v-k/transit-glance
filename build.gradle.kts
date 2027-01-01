import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.5.0" apply false
    kotlin("plugin.serialization") version "2.5.0" apply false
    id("com.android.application") version "9.5.3" apply false
    // Покрытие тестами (только сборка, в приложение не попадает): docs/adr/0004-ci-and-coverage.md
    id("org.jetbrains.kotlinx.kover") version "0.9.11"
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

// Общие настройки JVM-модулей: байткод и API Java 8 (работает и на Android 8+, и на десктопе).
subprojects {
    plugins.withId("org.jetbrains.kotlin.jvm") {
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_1_8
            targetCompatibility = JavaVersion.VERSION_1_8
        }
        extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension> {
            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_1_8)
                // Приложение работает на Android 8: метод новее Java 8 собрался бы, но упал на старом телефоне.
                freeCompilerArgs.add("-Xjdk-release=1.8")
            }
        }
        dependencies.add("testImplementation", "org.jetbrains.kotlin:kotlin-test")
        tasks.withType<Test>().configureEach { useJUnitPlatform() }
        apply(plugin = "org.jetbrains.kotlinx.kover")
    }
}
