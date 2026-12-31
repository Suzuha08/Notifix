# Notifix

面向 **Android 17 (API 37)** 重构的 Xposed / LSPosed 通知图标修复模块，采用 **Material 3 Expressive (MD3E)** 无框设计语言，并原生集成 **ANIP**（Android Notification Icon Project）规范单色图标库。

> 基于开源项目 [xudazhu1/NoticeFix](https://github.com/xudazhu1/NoticeFix) 全面重构并更名为 **Notifix**（包名 `com.notifix.app`）。

---

## 核心特性

### 1. Android 17 (API 37) SystemUI 适配
- **修复不规范通知小图标**：将未遵循 Android 透明单色规范（显示为白块、灰块或彩色方块）的通知小图标自动替换为标准单色透明图标。
- **Android 16 / 17 下拉栏单色小图标强制恢复**：拦截 SystemUI 的 `NotificationIconStyleProviderImpl#shouldShowAppIcon`（并保留 `NotificationRowIconView#setIconProvider` 与 `EXTRA_PREFER_SMALL_ICON` 兼容兜底），抑制系统在下拉通知栏中用彩色桌面图标覆盖单色小图标的行为，实现顶栏与下拉栏视觉统一。
- **零 Root 跨进程共享**：通过 `NotifixProvider`（`ContentProvider` + 只读 `ParcelFileDescriptor`）向 `com.android.systemui` 共享配置与 ANIP 图标包，日常替换图标无需给应用授予 Root 权限（仅应用内「重启 SystemUI」快捷按钮需要 Root）。
- **配置热刷新**：通过内部静音信号通知触发 SystemUI 实时重载配置与图标快照，调整规则后无需频繁重启 SystemUI。

### 2. 原生集成 ANIP 图标库（开箱离线可用）
- 集成 [BetterAndroid/android-notification-icon-project](https://github.com/BetterAndroid/android-notification-icon-project) 官方 `anip-sdk`（`1.0.1`），支持应用 / 游戏 / 系统（Common / MiOS / ColorOS）分类与多语言搜索。
- **内置离线图标包**：APK 内置最新官方 ANIP 图标库（836+ 图标），弱网或无代理环境下开箱即用。
- **多源在线同步与兼容**：支持 GitHub 官方源、镜像代理前缀、自定义 `anip-release.json` 清单地址，具备自动重试与多镜像兜底，同时兼容导入旧版 NoticeFix JSON 图标包。

### 3. 三级可编排替换管线与逐应用规则
- **可视化拖拽优先级**：在首页自由拖拽排序并独立开关 **自定义图标**、**ANIP 图标库**、**单色算法** 三级替换策略。
- **单应用精细控制**：支持按应用切换图标来源（原图标 / ANIP / 自定义 / 算法）、导入自定义透明单色图标、加入白名单、独立配置横幅/卡片展开，并提供所见即所得的 Android 17 状态栏与通知栏实时预览及一键推送测试通知。

### 4. Material 3 Expressive (MD3E) 界面
- 基于 Kotlin + Jetpack Compose + Material 3 Expressive（`1.5.0`）打造，支持动态取色（Material You）、无实线框线的层次容器、左右滑动多页切换与大屏自适应导航（`NavigationSuiteScaffold`）。

---

## 安装与使用

1. 前往 [Releases](https://github.com/Suzuha08/Notifix/releases) 下载最新 `Notifix-v*-release.apk` 并安装。
2. 在 **LSPosed** 中启用 **Notifix**，勾选作用域：**系统界面（`com.android.systemui`）**。
3. 重启手机（或授予 Root 权限后在应用内点击「重启」）使模块生效。
4. 打开 **Notifix** 即可直接使用内置 ANIP 图标库；如需获取社区新增图标，可在「图标库」页点击 **同步**，或在「设置 → 远程更新源」中切换镜像代理。

> **兼容性**：最低支持 Android 10 (API 29)，针对 Android 16 / 17 (API 36–37) 重点适配与实机验证。

---

## 从源码构建

### 环境要求
- JDK 17+（推荐 JDK 21 / 25）
- Android SDK Platform 37.1 (`compileSdk = 37.1`, `targetSdk = 37`)

### 编译命令

```bash
# 运行单元测试并构建 Debug APK
./gradlew testDebugUnitTest assembleDebug

# 构建 Release APK（未配置 keystore.properties 时自动回退为 debug 签名）
./gradlew assembleRelease
```

如需正式发布签名，可在项目根目录创建 `keystore.properties`（已被 `.gitignore` 忽略，切勿提交到仓库）：

```properties
storeFile=keystore/notifix-release.jks
storePassword=your_store_password
keyAlias=notifix
keyPassword=your_key_password
```

---

## 开源协议与致谢

- 本项目延续原项目采用 [AGPL-3.0](LICENSE) 开源协议。
- 致谢原项目 [xudazhu1/NoticeFix](https://github.com/xudazhu1/NoticeFix) 奠定的核心思路。
- 规范单色通知图标资源与 SDK 来自 [BetterAndroid/android-notification-icon-project](https://github.com/BetterAndroid/android-notification-icon-project)（Apache-2.0）。
