package com.ayanami.reader.feature.store

/**
 * R18 三态显示（R-CLS-4 / R-PX-13）。
 *
 * ## 为什么是三态而不是两态
 * 规格 R-PX-13 原文：
 * > The template also has a **censored (blurred) state** via `isCensored`.
 * > **Implement R18 as three states — hidden / blurred / shown** aligned with
 * > the template's r18/r18g/ai switches, and log the deviation
 *
 * 两态（开/关）的问题是：用户有时候**知道有成人书，但不想现在看到内容** ——
 * 比如在公共场合。全部隐藏会让他找不到自己加过的书；
 * 全部显示又尴尬。模糊态填这个空。
 *
 * ## 三态语义
 * | 状态 | 列表里能看到书 | 封面/简介 | 能点进去 |
 * |---|---|---|---|
 * | [Hidden] | ❌ 完全不出现 | — | — |
 * | [Blurred] | ✅ 标题、作者可见 | ❌ 打码 | ✅ 可以（进详情自己决定） |
 * | [Shown] | ✅ 全部可见 | ✅ 正常 | ✅ |
 *
 * ## 与开关的关系
 * 开关只有「开/关」两档（用户心智负担小），
 * 但「关」时默认 [Hidden]，「开」时可以在 [Blurred] / [Shown] 之间选。
 */
internal enum class R18DisplayMode(val label: String) {
    /** 完全隐藏（R18 关闭时的唯一合法状态） */
    Hidden("隐藏了"),

    /** 模糊：只显示书名作者，封面/简介打码 */
    Blurred("模糊显示"),

    /** 完整显示 */
    Shown("完整显示"),
    ;

    companion object {
        /**
         * 根据开关推出实际显示模式。
         *
         * **R18 关闭时强制 [Hidden]** —— 这是 R-CLS-4 的结构保证：
         * 不给上层任何「关着但显示」的可能性。
         */
        fun of(r18Enabled: Boolean, blurredWhenOn: Boolean): R18DisplayMode =
            if (!r18Enabled) Hidden else if (blurredWhenOn) Blurred else Shown
    }
}
