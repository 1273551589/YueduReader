plugins {
    id("com.android.library")
}

android {
    namespace = "com.ayanami.reader.core.rule"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.all {
            it.jvmArgs("-Dfile.encoding=UTF-8")
            // 书源台账：指定书源文件 / 报告输出路径 / 是否联网
            listOf("sourceLedger.online", "sourceLedger.file", "sourceLedger.out", "skipOnline").forEach { key ->
                System.getProperty(key)?.let { v -> it.systemProperty(key, v) }
            }
        }
    }
}

dependencies {
    api(project(":core:model"))
    api(project(":core:network"))
    api(libs.jsoup)
    api(libs.gson)
    // Rhino 1.7.15：Java 8 字节码，1.9.x 走 java.lang.invoke 在 Android 上不可用
    api(libs.rhino)
    api(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}
