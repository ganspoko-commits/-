plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Параметры приходят из CI: -PappChannel=beta|stable -PappVersionCode=N -PappVersionName=X.Y.Z
val appChannel: String = (project.findProperty("appChannel") as String?) ?: "beta"
val appVersionCode: Int = (project.findProperty("appVersionCode") as String?)?.toInt() ?: 1
val appVersionName: String = (project.findProperty("appVersionName") as String?) ?: "0.0.1-local"

android {
    namespace = "app.platform.base"
    compileSdk = 35

    defaultConfig {
        // Тестовый и стабильный каналы ставятся рядом: разные applicationId
        applicationId = "app.platform.base"
        applicationIdSuffix = if (appChannel == "beta") ".beta" else ""
        minSdk = 26
        // Библиотека Godot тяжёлая: оставляем только arm64 (планшет и современные телефоны).
        ndk {
            abiFilters += "arm64-v8a"
        }
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("String", "CHANNEL", "\"$appChannel\"")
        // Публичные по замыслу значения: защита держится на RLS и коде приглашения.
        // Секретный ключ (sb_secret_*) в приложение попадать не должен.
        buildConfigField("String", "SUPABASE_URL", "\"https://ebagmaioqvzmyybovkyz.supabase.co\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"sb_publishable_fKN1dHa5spBt_jP-aXoXdg_BYAEI0cw\"")
    }

    // Ключ подписи берётся из переменных окружения (в CI из GitHub Secrets).
    // Без них release-сборка остаётся неподписанной.
    val keystorePath: String? = System.getenv("KEYSTORE_PATH")
    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }

    packaging {
        jniLibs {
            // Сжимаем нативные библиотеки в APK: без этого Godot занимает около 70 МБ,
            // и файл не влезает в лимит Storage (около 50 МБ на бесплатном плане).
            useLegacyPackaging = true
        }
    }

    androidResources {
        // Включает в сборку скрытый каталог .godot игрового проекта из assets.
        ignoreAssetsPattern = "!.svn:!.git:!.gitignore:!.ds_store:!*.scc:!CVS:!thumbs.db:!picasa.ini:!*~"
    }

    lint {
        // lint не блокирует сборку. Включить отдельной задачей после стабилизации.
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.godot)
    // GodotActivity наследует FragmentActivity: библиотека Godot подключает fragment только на этапе выполнения.
    implementation(libs.androidx.fragment)

    testImplementation(libs.junit)
}
