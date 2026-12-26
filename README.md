# 虚拟定位助手（Android）

面向 Android 设备所有者的本地定位测试工具，用于自有应用开发、地图测试和定位流程验证。

## 当前版本：0.4.1

已实现：
- OpenStreetMap 地图选点与 WGS-84 经纬度输入
- 收藏地点、路线节点编辑与路线播放
- GPX 路线导入/导出（最多 5,000 个有效点）
- 测试定位启动/停止、运行日志
- GitHub Release 版本检查与 APK 下载更新入口

## 构建状态

- 最新 PR 分支 Debug APK：GitHub Actions 构建成功
- 最新 Debug artifact：`VirtualLocation-v0.4.1-debug-apk`
- 正式签名 Release：待配置 Android 签名密钥
- GitHub Release：尚未发布
- iQOO Neo10 Pro+ / Android 17 真机验证：尚未完成

## 正式发布前必须完成

请按 [正式签名与发布配置](docs/RELEASE_SIGNING.md) 配置固定签名密钥。密钥只存放在本地和 GitHub Actions Secrets，绝不能提交到仓库。

## 重要边界

- 仅用于自有应用开发、地图与定位流程测试。
- Android 会将模拟位置标记为测试位置；不隐藏 mock 状态，也不绕过第三方应用的真实性检测或风控。
- 使用者需在系统开发者选项中主动授权测试应用，并可随时停止测试。

## 技术栈

- Kotlin / Android
- Android SDK 36
- OpenStreetMap / osmdroid 6.1.20
- GitHub Actions
