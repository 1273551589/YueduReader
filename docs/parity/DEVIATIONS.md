# Deviations

## DEV-001 — Oracle 构建配置 minSdk 由 23 提升至 26

- **变更**：仅在 `/tmp/oracle-build/app/build.gradle` 将 `minSdk 23` 改为 `minSdk 26`；黄金副本 `/tmp/ref/legado-master/` 保持不变，变更由 `docs/parity/oracle-patch/minSdk26.patch` 显式管理。
- **原因**：依赖 `htmlunit-core-js-5.3.0-legado.4.jar` 使用 VarHandle / `MethodHandle.invokeExact`，D8 要求 min-api≥26；无可行的 minSdk 23 构建路径。目标 AVD/API 基线为 36，产品基线为 26。
- **影响面**：oracle 不代表 API 23–25；引擎源码、依赖、desugar、R8 未修改，API 26+ 对账有效性不受影响。
- **回滚**：移除补丁目录并重建 `/tmp/oracle-build`，从黄金副本复制即可。
- **批准状态**：按 M0-S2 事故记录 #1 补充中的 Director 最终决策采纳；业主追认仍待定。

## DEV-002 — 黄金副本曾被构建产物污染（已重置消除）

- **变更**：无源码变更。`/tmp/ref/legado-master/` 曾含 `.gradle/`、`.kotlin/`、`app/build/`、`build/`、
  `modules/book/build/`、`modules/rhino/build/`、`local.properties`（第一轮直接在黄金副本里执行构建所致）。
- **原因**：M0-S2 第一轮规格允许在 `/tmp/ref/legado-master` 原地构建，与后续「黄金副本逐字节只读」的决策冲突
  （属 SPEC-DEFECT，已由 Director 在 M0-S2 事故记录 #1 中修正）。
- **影响面**：**零**。全量 `diff -r` 对比「从原始 zip 重解」与「被污染副本」，
  非构建路径的差异为 **0 条**，源码逐字节一致；`app/build.gradle` 哈希全程为 `3dce5dca…`。
  唯一影响是 `du -sh` 从 37M 变 196M，以及「逐字节原样」的字面要求不成立。
- **回滚 / 处置**：已从 `/Users/mac/Downloads/Edge/legado-master.zip` 重新解压替换，
  核验 37M、零构建产物、哈希不变、文件计数 1675/1567 不变。
- **批准状态**：Director 直接处置（纯环境清理，不涉及产品代码与规格判断）。
