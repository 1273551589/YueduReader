# :core:mod-sdk —— 模块契约层。
#
# M0-S5 的模块清单由 :app 里的 `ModuleCatalog` 显式列出（不用 ServiceLoader，
# 原因见 docs/parity/steps/M0-S5-evidence.md「C1」）。契约本身是接口 + 数据类，
# release 混淆要保留接口与实现类，避免 minify 后注册表静默为空（底栏消失）。
-keep interface com.ayanami.reader.modsdk.FeatureModule { *; }
-keep interface com.ayanami.reader.modsdk.HostServices { *; }
-keep class * implements com.ayanami.reader.modsdk.FeatureModule { *; }
