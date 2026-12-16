// Механизм: расписание из таблицы линий (порт TimetableSource), для перевозчиков без GTFS.
// Формат файла: docs/TABLE-FORMAT.md.
plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

dependencies {
    implementation(project(":engine:core"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
}
