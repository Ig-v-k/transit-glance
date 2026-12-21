// UI: Android-приложение и виджет главного экрана. Зависит только от assembly и ui:text.
plugins {
    id("com.android.application")
}

android {
    namespace = "transitglance.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "transitglance.android"
        minSdk = 26
        targetSdk = 35
        versionCode = 8
        versionName = "0.5.3"
        manifestPlaceholders["appLabel"] = "@string/app_name"
    }

    // Встроенные таблицы линий (docs/TABLE-FORMAT.md): data/tables/*.json -> assets/tables/*.json.
    sourceSets["main"].assets.srcDir(rootProject.file("data"))

    // Постоянный ключ релиза (ADR 0007, docs/RELEASE-SIGNING.md): из переменных окружения, на CI — из секретов.
    // Без TG_RELEASE_KEYSTORE release подписывается debug-ключом: такой APK не обновит установленный релиз.
    val releaseKeystore = providers.environmentVariable("TG_RELEASE_KEYSTORE").orNull
    if (releaseKeystore != null) {
        signingConfigs.create("release") {
            val storePasswordValue = providers.environmentVariable("TG_RELEASE_STORE_PASSWORD").orNull
            storeFile = file(releaseKeystore)
            storePassword = storePasswordValue
            keyAlias = providers.environmentVariable("TG_RELEASE_KEY_ALIAS").orNull ?: "transit-glance"
            keyPassword = providers.environmentVariable("TG_RELEASE_KEY_PASSWORD").orNull ?: storePasswordValue
        }
    }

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
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":engine:assembly"))
    implementation(project(":ui:text"))
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit")
}
