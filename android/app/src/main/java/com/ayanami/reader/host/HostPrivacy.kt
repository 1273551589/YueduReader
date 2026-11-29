package com.ayanami.reader.host

/**
 * 本项目的隐私文案。
 *
 * ## 为什么不直接用 `assets/privacyPolicy.md`
 * 那是引擎 Legado 的原文，写着「采用 Google Firebase 收集崩溃报告和性能报告」。
 * 但本项目在 M0-S3a 已把 Firebase **完全剥离**（DEV-003：
 * 移除 google-services 插件、json 配置与全部初始化调用），
 * 继续显示那句话是**对用户的误导**。
 *
 * `assets/` 属于「逐字复制」范围不能改，所以在读取处替换文案。
 */
internal object HostPrivacy {

    val POLICY: String = """
        * 本应用没有服务端，不收集、不上传任何用户信息。
        * 本应用不含 Firebase、崩溃上报、埋点统计等任何第三方数据采集组件。
        * 网络同步与备份采用 WebDAV 协议，由用户自行提供同步服务，数据只经过用户自己的服务器。
        * 存储权限仅用于打开本地文件与本地备份恢复。
        * 本应用为开源软件（AGPL-3.0），内置 JS 引擎；书源调用 JS 产生的任何问题由用户自行承担。
        * 书籍内容来自用户自行导入的书源，本应用不提供、不分发任何内容。
    """.trimIndent()
}
