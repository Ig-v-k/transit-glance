// Transit Glance: модули проекта. Карта модулей и правила зависимостей: docs/ARCHITECTURE.md
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "transit-glance"

// Ядро: модель, порты, движок. Без IO и без зависимостей.
include(":engine:core")
// Корень сборки: конфиг пользователя -> собранный движок.
include(":engine:assembly")

// Механизмы: каждый реализует один порт ядра и не знает о других.
include(":mechanisms:source-gtfs")
include(":mechanisms:source-table")
include(":mechanisms:adjust-live")
include(":mechanisms:adjust-manual")
include(":mechanisms:select-journey")
include(":mechanisms:hints")

// UI: общий текстовый слой и конкретные интерфейсы.
include(":ui:text")

// Проверка правил проекта (зависимости модулей, документация): только тесты, в приложение не попадает.
include(":quality:project-rules")

// Android собирается только при наличии Android SDK (local.properties или ANDROID_HOME).
val androidSdkAvailable = file("local.properties").exists() ||
    System.getenv("ANDROID_HOME") != null || System.getenv("ANDROID_SDK_ROOT") != null
if (androidSdkAvailable) {
    include(":ui:android")
}
