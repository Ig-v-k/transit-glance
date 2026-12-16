// Механизм: офлайн-расписание из GTFS (порт TimetableSource).
plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

dependencies {
    implementation(project(":engine:core"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
}
