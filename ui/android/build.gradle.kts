// UI: Android-приложение и виджет главного экрана. Зависит только от assembly и ui:text.
plugins {
    id("com.android.application")
    kotlin("android")
}

android {
    namespace = "transitglance.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "transitglance.android"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "0.5.0"
        manifestPlaceholders["appLabel"] = "@string/app_name"
    }

    // Встроенные таблицы линий (docs/TABLE-FORMAT.md): data/tables/*.json -> assets/tables/*.json.
    sourceSets["main"].assets.srcDir(rootProject.file("data"))

    buildTypes {
        // Debug ставится рядом с основным приложением (другой id и подпись): проверка на своём телефоне
        // без удаления рабочей версии и её конфига.
        debug {
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            manifestPlaceholders["appLabel"] = "Transit Glance dev"
        }
        release {
            isMinifyEnabled = false
            // Подпись: пока debug-ключом, чтобы APK можно было поставить на свой телефон (docs/ANDROID.md).
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(project(":engine:assembly"))
    implementation(project(":ui:text"))
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit")
}
