![Cirro](docs/header.png)

# Cirro

一款融合 **Material 3** 与 **iOS 视觉语言** 的 Android 网易云音乐客户端，主打沉浸式播放体验、动态歌词与随封面流动的视觉质感。

---

## 界面预览

### 歌词与沉浸播放

![双语歌词、全屏封面与艺人详情](docs/screenshots/screenshot-1.jpg)

### 彩胶唱片与主页浏览

![主页推荐、两种彩胶唱片与暖调封面播放页](docs/screenshots/screenshot-2.jpg)

---

## 核心体验

* **随曲流动的流体渐变**：播放页背景结合当前封面色调动态变化，在不同明暗与色系下保持柔和层次与良好可读性。
* **苹果风双语歌词**：支持逐行高亮、平滑滚动与译文对照排版，听歌看词更专注。
* **彩胶唱片模式**：可切换彩胶唱片视图，随封面色彩呈现不同盘面质感，兼顾仪式感与视觉辨识度。
* **波形进度与悬浮交互**：配备波形样式进度条、无损/高解析度音质标识，以及圆润的 Material 3 控件与底部悬浮导航/迷你播控栏。
* **网易云账号与曲库体验**：支持日常听歌、主页推荐、最近播放与歌单/专辑浏览。

---

## 原生能力与构建说明

Cirro 前端基于 **Kotlin**、**Jetpack Compose** 与 **Media3** 构建；网易云服务适配、歌词获取以及音频 FFT 等底层能力通过预编译动态库（位于 `app/src/main/jniLibs/<abi>/`）提供，不随仓库开放底层源码。

### 本地构建

1. 使用仓库自带的 Gradle Wrapper 在 Android Studio 中打开项目，并配置好 Android SDK。
2. 具体 Gradle、Android SDK、JDK、依赖与默认 ABI 要求请参考：
   * `gradle/wrapper/gradle-wrapper.properties`
   * `app/build.gradle.kts`
   * `gradle/gradle-daemon-jvm.properties`
   * `gradle/libs.versions.toml`
3. 公开快照默认启用 `cirro.nativeBuild=prebuilt`，无需在本地配置 Rust、Cargo 或 NDK 即可直接运行 `:app:assembleDebug`；请保留 `app/src/main/jniLibs/<abi>/` 中的配套动态库，且保持 JNI 类包名与方法签名不变。
4. 调试包可使用默认调试签名；正式发行签名由维护者在本机维护，不包含在仓库中。

### 测试与设备验证

* **纯 Kotlin/JVM 测试**：可直接按类运行。
* **涉及 JNI 的 JVM 测试**：需通过 Gradle 属性 `cirro.hostNativeDirectory` 指定与当前主机系统（Windows / macOS / Linux）匹配的动态库目录，Android 的 `.so` 无法直接在主机侧替代；公开快照不会自动构建私有 Rust 测试依赖。
* **真机验证**：涉及原生调用、账号登录、实际播放与音频表现的内容建议在真机上验证。安装前请确认设备上已有包体与签名状态，避免影响现有安装与数据。

---

## 许可证与使用范围

本项目以**源码公开、仅限非商业使用**的方式发布，不属于 OSI 定义的开源项目：

* **前端源码**：原创前端代码采用 [PolyForm Noncommercial License 1.0.0](LICENSE)，可在许可允许的非商业范围内使用、修改与分发；商业用途需另行取得著作权人书面授权。详见 [授权说明](LICENSING.md)。
* **网易云适配库（`libncm_android.so`）**：采用 [独立受限许可](LICENSE-NCM.md)，仅限**仅修改前端 UI、未修改后端**的非商业 Cirro fork 使用。新增音源、修改后端逻辑或用于非 Cirro 衍生项目均不得使用该库（即使 `.so` 文件本身未作修改）。
* **图标与品牌标识**：自带应用图标不授权衍生应用使用；独立 Cirro Logo 遵循 [Logo 授权](LICENSE-LOGO.md)（非商业使用下允许改色、等比缩放与格式转换，禁止改变几何形状）。Fork 命名与品牌边界见 [品牌使用规则](BRANDING.md)。
* **第三方组件与发布说明**：第三方依赖许可见 [第三方声明](THIRD_PARTY_NOTICES.md)；维护者发布流程见 [发布说明](docs/open-source-publishing.md)。
