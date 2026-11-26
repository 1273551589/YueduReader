plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.ayanami.reader"
    compileSdk = 36

    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        applicationId = "com.ayanami.reader"
        minSdk = 26
        targetSdk = 36
        versionCode = 15
        versionName = "0.8.1"
    }

    buildTypes {
        debug { isMinifyEnabled = false }
        release {
            isMinifyEnabled = false
            // 首版不接服务器，签名用 debug key，后续换正式 key
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        // 设置页要读 VERSION_NAME 显示真实版本号
        buildConfig = true
    }

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }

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
    // 宿主只依赖功能层，不直接碰内核 —— 保持「极简壳」
    implementation(project(":feature:reader"))
    implementation(project(":feature:shelf"))
    implementation(project(":feature:bookstore"))
    implementation(project(":feature:pixiv"))
    implementation(project(":core:state"))
    // 宿主直接引用各 feature 模块的 Composable 来装配 Tab（模块本身不互相依赖）
    implementation(project(":feature:reader"))
    implementation(project(":feature:shelf"))
    implementation(project(":feature:bookstore"))
    implementation(project(":feature:pixiv"))
    implementation(project(":core:mod-sdk"))
    implementation(project(":core:design"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.okhttp)

    debugImplementation(libs.compose.ui.tooling)
    testImplementation(libs.junit)

    // NavigationSmokeTest：真机点遍所有入口，防止「单测全绿、一点就崩」
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    debugImplementation(libs.compose.ui.test.manifest)
}
