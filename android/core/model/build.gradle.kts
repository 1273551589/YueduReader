plugins {
    id("com.android.library")
}

android {
    namespace = "com.ayanami.reader.core.model"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // @SerializedName 注解
    api(libs.gson)
    testImplementation(libs.junit)
}
