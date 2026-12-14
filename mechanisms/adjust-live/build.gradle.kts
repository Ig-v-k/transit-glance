// Механизм: живые опоздания из сети (порт DepartureAdjuster). Необязательный, выключается в конфиге.
plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

dependencies {
    implementation(project(":engine:core"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
}
