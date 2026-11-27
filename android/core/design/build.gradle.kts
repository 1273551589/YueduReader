plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    compileSdk = rootProject.extra["compile_sdk_version"] as Int

    // 本项目自有命名空间；Legado 的 namespace io.legado.app 保持不动。
    namespace = "com.ayanami.reader.design"

    kotlin {
        jvmToolchain {
            languageVersion.set(JavaLanguageVersion.of(21))
        }
    }

    defaultConfig {
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // 单测只需要 JVM，禁止把 android.* 的桩方法当成真实实现。
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
    }

    lint {
        checkDependencies = true
    }
}

dependencies {
    // Compose（BOM 统一版本，见 gradle/libs.versions.toml 的新增条目）
    api(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    // 线框图标（Part 3 §3.4③「Section header 图标是 line style」）
    implementation(libs.compose.material.icons.core)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    // GalleryActivity 需要 ComponentActivity + setContent
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)

    // 官方的 material-color-utilities Java 移植（HCT / SchemeTonalSpot）。
    // 该包随 com.google.android.material 一起发布；这是 C3(a) 依赖的唯一稳定来源，
    // 依据见 docs/parity/DEVIATIONS.md DEV-011。
    implementation(libs.material)

    testImplementation(libs.junit)
}
