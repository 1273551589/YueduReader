pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "YueduReader"

// ================= 内核层（自底向上，禁止反向依赖） =================
// 依赖顺序即编译顺序，越往下越底层
include(":core:model")     // 纯数据实体 + RuleError
include(":core:network")    // OkHttp 工厂 / HostGate / 代理
include(":core:rule")       // Legado 规则引擎 + 书源会话 + 体检 + 下载 + 分类 + 书城引擎
include(":core:pixiv")      // Pixiv 抓取引擎
include(":core:storage")    // 仓储：书架 / 历史 / 书源 / 体检结果 / 进度 / 设置
include(":core:design")     // 设计令牌 + 通用组件
include(":core:mod-sdk")    // MOD 加载 + FeatureModule/HostServices 契约
include(":core:state")      // 应用状态中枢（ReaderViewModel 及各扩展）

// ================= 功能层 =================
include(":feature:reader")    // 阅读器
include(":feature:shelf")     // 书架 / 历史 / 书源管理 / 详情 / 搜索 / 设置
include(":feature:bookstore") // 书城（占位，后续独立模块接入）
include(":feature:pixiv")     // Pixiv（占位，后续独立模块接入）

// ================= 宿主 =================
include(":app")
