plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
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
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("String", "CHANNEL", "\"$appChannel\"")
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

    lint {
        // Этап 1: lint не блокирует сборку. Включить вместе с тестами на следующих этапах.
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
}
