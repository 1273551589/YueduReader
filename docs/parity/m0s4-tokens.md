# M0-S4 — Token 逐值对照表

> 来源：`pixiv-viewer-app/src/assets/style/md.styl` 的 `md-light-tokens()` / `md-dark-tokens()`
> 目标：`android/core/design/.../tokens/ColorTokens.kt`
> 方式：脚本自动比对（`grep` 提取两侧色值后逐项比较），**不是人工核对**

## 结果

**38 / 38 逐值一致**

## 语义色对照

| 模式 | token | md.styl | ColorTokens.kt | 一致 |
|---|---|---|---|---|
| Light | `primary` | `#6750A4` | `#6750A4` | ✅ |
| Light | `on-primary` | `#FFFFFF` | `#FFFFFF` | ✅ |
| Light | `primary-container` | `#EADDFF` | `#EADDFF` | ✅ |
| Light | `on-primary-container` | `#21005D` | `#21005D` | ✅ |
| Light | `secondary` | `#625B71` | `#625B71` | ✅ |
| Light | `tertiary` | `#7D5260` | `#7D5260` | ✅ |
| Light | `error` | `#B3261E` | `#B3261E` | ✅ |
| Light | `background` | `#FEF7FF` | `#FEF7FF` | ✅ |
| Light | `surface` | `#FEF7FF` | `#FEF7FF` | ✅ |
| Light | `on-surface` | `#1D1B20` | `#1D1B20` | ✅ |
| Light | `surface-variant` | `#E7E0EC` | `#E7E0EC` | ✅ |
| Light | `on-surface-variant` | `#49454F` | `#49454F` | ✅ |
| Light | `outline` | `#79747E` | `#79747E` | ✅ |
| Light | `outline-variant` | `#CAC4D0` | `#CAC4D0` | ✅ |
| Light | `surface-container-lowest` | `#FFFFFF` | `#FFFFFF` | ✅ |
| Light | `surface-container-low` | `#F7F2FA` | `#F7F2FA` | ✅ |
| Light | `surface-container` | `#F3EDF7` | `#F3EDF7` | ✅ |
| Light | `surface-container-high` | `#ECE6F0` | `#ECE6F0` | ✅ |
| Light | `surface-container-highest` | `#E6E0E9` | `#E6E0E9` | ✅ |
| Dark | `primary` | `#D0BCFF` | `#D0BCFF` | ✅ |
| Dark | `on-primary` | `#381E72` | `#381E72` | ✅ |
| Dark | `primary-container` | `#4F378B` | `#4F378B` | ✅ |
| Dark | `on-primary-container` | `#EADDFF` | `#EADDFF` | ✅ |
| Dark | `secondary` | `#CCC2DC` | `#CCC2DC` | ✅ |
| Dark | `tertiary` | `#EFB8C8` | `#EFB8C8` | ✅ |
| Dark | `error` | `#F2B8B5` | `#F2B8B5` | ✅ |
| Dark | `background` | `#141218` | `#141218` | ✅ |
| Dark | `surface` | `#141218` | `#141218` | ✅ |
| Dark | `on-surface` | `#E6E0E9` | `#E6E0E9` | ✅ |
| Dark | `surface-variant` | `#49454F` | `#49454F` | ✅ |
| Dark | `on-surface-variant` | `#CAC4D0` | `#CAC4D0` | ✅ |
| Dark | `outline` | `#938F99` | `#938F99` | ✅ |
| Dark | `outline-variant` | `#49454F` | `#49454F` | ✅ |
| Dark | `surface-container-lowest` | `#0F0D13` | `#0F0D13` | ✅ |
| Dark | `surface-container-low` | `#1D1B20` | `#1D1B20` | ✅ |
| Dark | `surface-container` | `#211F26` | `#211F26` | ✅ |
| Dark | `surface-container-high` | `#2B2930` | `#2B2930` | ✅ |
| Dark | `surface-container-highest` | `#36343B` | `#36343B` | ✅ |

## 形状

| token | md.styl | ShapeTokens.kt |
|---|---|---|
| sm | `8PX` | `SmDp = 8.dp` |
| md | `12PX` | `MdDp = 12.dp` |
| xl | `28PX` | `XlDp = 28.dp` |
| full | `999PX` | `FullDp = 999.dp` |

## 徽章（NovelCard.vue:17-22）

| 用途 | 背景 | 前景 | 来源 |
|---|---|---|---|
| R-18 | `#fb7299` | 白 | `:color="tagText === 'R-18' ? '#fb7299' : '#ff3f3f'"` |
| 其他分级 | `#ff3f3f` | 白 | 同上 |
| AI | `#536cb8` | 白 | `color="#536cb8"` |
| 字数 | `#cdeefe` | `#0b6aaf` | `color="#cdeefe" text-color="#0b6aaf"` |
| 点赞 | `#ffe1e1` | `#ad0000` | `color="#ffe1e1" text-color="#ad0000"` |

以上 5 组由 `TokensTest.badge*` 系列**单元测试断言**守护，改值即红。
