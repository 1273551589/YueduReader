# 关于 `android/.github/workflows/legado.jks`

`legado.jks` 是 **Legado 上游项目公开的 CI 演示签名文件**，随「引擎逐字复制」一并进来。
它的密码在上游 workflow 里就是公开的。

## 它不是本项目的发布签名

本项目的正式签名是：
- **`keystore/yuedu-reader.jks`**（RSA 4096 / 10000 天 / alias `yuedu-reader`）
- 证书 SHA-256：`a33c8d873018e4087ffd7c44ddd5a9fddcd48722617be811fa401a7bff819bd7`
- 密码在 `keystore/keystore.properties`（已 gitignore，**不进仓库**）

## ⚠️ 请勿混用

- **不要**用 `legado.jks` 签本项目的发布包 —— 那是公开密钥，任何人都能伪造更新。
- 看到 `git ls-files | grep .jks` 输出 `legado.jks` 时，那**不是**我们的密钥泄露，
  是上游引擎的一部分（`android/app/src/main/java/io/legado/app/**` 之外的唯一 jks）。
- 本项目自己的 `.jks` 全部在 `keystore/` 下，且已被 `.gitignore` 排除。
