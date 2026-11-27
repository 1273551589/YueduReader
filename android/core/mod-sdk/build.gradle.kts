plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    compileSdk = rootProject.extra["compile_sdk_version"] as Int

    // 契约层自有命名空间；Legado 的 io.legado.app 不参与。
    namespace = "com.ayanami.reader.modsdk"

    kotlin {
        jvmToolchain {
            languageVersion.set(JavaLanguageVersion.of(21))
        }
    }

    defaultConfig {
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    lint {
        checkDependencies = true
    }
}

dependencies {
    // 契约层只依赖 Compose 的「表达式」部分：ImageVector（图标）与 @Composable（路由内容）。
    // 不依赖 material3 / foundation / activity —— 那是宿主与设计系统的事。
    api(platform(libs.compose.bom))
    api(libs.compose.runtime)
    api(libs.compose.ui)
    api(libs.compose.ui.graphics)

    testImplementation(libs.junit)
}
