// Корень сборки (composition root): конфиг пользователя -> движок с нужными механизмами.
// Единственный модуль, который знает все механизмы. UI зависит только от него и от ядра.
plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

dependencies {
    api(project(":engine:core"))
    implementation(project(":mechanisms:source-gtfs"))
    implementation(project(":mechanisms:source-table"))
    implementation(project(":mechanisms:adjust-live"))
    implementation(project(":mechanisms:adjust-manual"))
    implementation(project(":mechanisms:select-journey"))
    implementation(project(":mechanisms:hints"))
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
}
