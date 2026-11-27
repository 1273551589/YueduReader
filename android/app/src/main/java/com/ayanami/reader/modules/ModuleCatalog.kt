package com.ayanami.reader.modules

import com.ayanami.reader.modsdk.FeatureModule

/**
 * 全 App **唯一**知道「有哪些模块」的地方。
 *
 * ## 这就是 R-ARC-2 的开关
 * 从 [modules] 里注释掉一行 → 重新构建 → 底栏少一格。
 * 宿主（`HostActivity` / `HostScaffold`）从不引用本文件，
 * 它只读 `FeatureModuleRegistry`，所以删模块不需要改宿主的任何一个字。
 * 这一条在 M0-S5 的 C7 里被真机实测过。
 *
 * ## 为什么是显式列表而不是 ServiceLoader
 * 见 `FeatureModuleRegistry` 的类注释与 `M0-S5-evidence.md` C1：
 * 单 APK 工程里 ServiceLoader 只增加隐式约定和混淆风险，没有收益。
 */
object ModuleCatalog {

    /**
     * 注册顺序只作为 `order` 相同时的次要排序依据；
     * 真正的底栏顺序由各模块 `navTab.order` 决定。
     */
    fun modules(): List<FeatureModule> = listOf(
        ShelfModule(),
        StoreModule(),
        PixivModule(),
        SearchModule(),
        SettingsModule(),
    )
}
