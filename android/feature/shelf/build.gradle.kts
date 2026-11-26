plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.ayanami.reader.feature.shelf"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions {
        unitTests.apply {
            isIncludeAndroidResources = true
            all {
                it.jvmArgs("-Dfile.encoding=UTF-8")
                listOf("sourceLedger.online", "skipOnline", "pixiv.online").forEach { key ->
                    System.getProperty(key)?.let { v -> it.systemProperty(key, v) }
                }
            }
        }
    }
}

dependencies {
    api(project(":core:model"))
    api(project(":core:rule"))
    api(project(":core:storage"))
    api(project(":core:mod-sdk"))
    api(project(":core:state"))
    api(project(":core:pixiv"))
    // 搜索页内嵌 Pixiv 子 Tab，需要共用组件（模块 1 会拆走）
    api(project(":feature:pixiv"))
    api(project(":core:design"))
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.ui.graphics)
    api(libs.compose.ui.tooling.preview)
    api(libs.compose.material3)
    api(libs.compose.material.icons)
    api(libs.androidx.activity.compose)
    api(libs.androidx.lifecycle.viewmodel.compose)
    api(libs.androidx.lifecycle.runtime.compose)
    api(libs.androidx.navigation.compose)
    api(libs.kotlinx.coroutines.android)
    api(libs.jsoup)
    api(libs.okhttp)
    api(libs.coil.compose)
    api(libs.rhino)
    api(libs.gson)
    testImplementation(libs.junit)
}
