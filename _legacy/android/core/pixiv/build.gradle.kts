plugins {
    id("com.android.library")
}

android {
    namespace = "com.ayanami.reader.core.pixiv"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":core:model"))
    api(project(":core:network"))
    api(libs.okhttp)
    api(libs.jsoup)
    api(libs.gson)
    api(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}
