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
        versionCode = 4
        versionName = "0.4.0"
    }

    // Встроенные таблицы линий (docs/TABLE-FORMAT.md): data/tables/*.json -> assets/tables/*.json.
    sourceSets["main"].assets.srcDir(rootProject.file("data"))

    buildTypes {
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
