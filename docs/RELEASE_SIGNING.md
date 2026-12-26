# Android 正式签名与发布配置

本项目的 Release workflow 使用固定 Android keystore 签名。**同一应用后续所有版本必须继续使用同一份 keystore**，否则 Android 会拒绝覆盖安装更新。

## 1. 签名密钥

请使用此前生成的 `release.jks`。务必在安全位置保留原始 JKS 文件及密码备份。以后更新 APK 必须继续使用这一份密钥。

**不要**把 JKS 文件、密码或 Base64 内容提交到 GitHub 仓库，也不要贴到聊天或公开 Issue。

## 2. GitHub Actions Secrets

打开仓库 Settings → Secrets and variables → Actions → New repository secret，添加以下四项（名称必须完全一致）：

| Secret 名称 | 内容 |
|---|---|
| `KEYSTORE_BASE64` | JKS 文件完整 Base64 内容 |
| `KEYSTORE_PASSWORD` | keystore 密码 |
| `KEY_ALIAS` | `virtual-location` |
| `KEY_PASSWORD` | 密钥密码 |

仓库设置入口：https://github.com/xiaolin919a-dotcom/VirtualLocation/settings/secrets/actions

> Secrets 只能在 GitHub 设置页面中安全保存。当前 GitHub 连接不提供写入 Actions Secrets 的接口，因此需要仓库管理员在 GitHub 页面添加；不要把密码发到聊天。

## 3. 正式发布

四项 Secrets 配置完成后，可在 GitHub 仓库 Actions 中手动运行 `release-apk` 工作流，或推送 `v*` 格式的版本标签。工作流会构建签名 Release APK 并创建 GitHub Release，附件名为 `VirtualLocation.apk`。

## 4. 首次安装与后续更新

当前 CI Debug APK 使用 Android Debug 签名；正式 Release 使用固定 keystore，因此正式版首次安装需要安装一次 Release APK。之后始终保留并使用同一 keystore，后续版本才可覆盖更新。

发布成功后，还需在目标设备上验证安装、版本检查、下载、覆盖安装和停止测试定位等流程。CI 构建成功不等于真机测试通过。
