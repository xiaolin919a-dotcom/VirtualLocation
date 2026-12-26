# Android 正式签名与发布配置

本项目的 Release workflow 使用固定 Android keystore 签名。**同一应用后续所有版本必须继续使用同一份 keystore**，否则 Android 会拒绝覆盖安装更新。

## 1. 在自己的电脑生成签名密钥

安装 JDK 后，在安全的本地目录执行：

```bash
keytool -genkeypair -v -keystore virtual-location-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias virtual-location
```

按提示设置 keystore 密码、密钥密码并保存好。建议两者使用相同密码，便于配置。请把 `virtual-location-release.jks` 和密码保存在自己的安全备份中。

**不要**把 JKS 文件、密码或 Base64 内容提交到 GitHub 仓库，也不要贴到聊天或公开 Issue。

## 2. 转成 Base64

Linux：
```bash
base64 -w 0 virtual-location-release.jks
```

macOS：
```bash
base64 < virtual-location-release.jks | tr -d '\\n'
```

Windows PowerShell：
```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("virtual-location-release.jks"))
```

复制完整输出，作为下一步的密钥内容。

## 3. 在 GitHub 配置 Actions Secrets

打开仓库 Settings → Secrets and variables → Actions → New repository secret，逐项添加：

| Secret 名称 | 内容 |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | 上一步生成的完整 Base64 内容 |
| `ANDROID_KEYSTORE_PASSWORD` | keystore 密码 |
| `ANDROID_KEY_ALIAS` | `virtual-location` |
| `ANDROID_KEY_PASSWORD` | 密钥密码 |

仓库设置入口： https://github.com/xiaolin919a-dotcom/VirtualLocation/settings/secrets/actions

## 4. 发布正式版本

签名 Secrets 配置完成后，在仓库创建并推送版本标签，例如：

```bash
git tag v0.4.1
git push origin v0.4.1
```

标签触发 `.github/workflows/release.yml`，构建并签名 Release APK，再创建 GitHub Release，附件名称为 `VirtualLocation.apk`。应用内的“检查软件更新”会读取最新 Release 并下载该附件。

## 5. 首次安装与后续更新

当前 CI 产物是 Debug APK，使用 Android Debug 签名。正式 Release 使用独立固定 keystore，因此**正式版首次安装需要先安装一次 Release APK**；之后只要始终保留同一 keystore，后续版本才能覆盖更新。

发布成功后，还需要在目标设备上验证安装、版本检查、下载、安装覆盖和回滚/停止定位等流程。CI 构建成功不等于真机测试通过。
