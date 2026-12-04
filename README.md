![Cirro](docs/header.png)

# Cirro

Cirro 是使用 Kotlin、Jetpack Compose 和 Media3 开发的 Android 音乐客户端。

公开范围为 Android 前端及其 JNI 接口。音乐服务、歌词服务和音频处理的原生实现不公开源码，以配套的预编译动态库提供。该项目不是完整源码开放的应用。

## 构建

使用仓库自带的 Gradle wrapper。Gradle、Android SDK、JDK、依赖和默认 ABI 要求分别以 `gradle/wrapper/gradle-wrapper.properties`、`app/build.gradle.kts`、`gradle/gradle-daemon-jvm.properties` 和 `gradle/libs.versions.toml` 为准。

在 Android Studio 中打开项目并配置 Android SDK 后，运行 `:app:assembleDebug`。公开快照已设置 `cirro.nativeBuild=prebuilt`，无需 Rust、Cargo 或 NDK 编译原生库。必须同时保留 `app/src/main/jniLibs/<abi>/` 中的三套配套库，JNI 类的包名及方法签名必须与二进制匹配。

调试构建可使用默认调试签名。正式发行签名由维护者在本机提供，不随仓库分发。

## 测试

纯 Kotlin/JVM 测试可以按类运行。调用 JNI 的 JVM 测试还需要与当前主机系统匹配的动态库，通过 Gradle 属性 `cirro.hostNativeDirectory` 指定目录；Android 的 `.so` 不能替代 Windows/macOS/Linux 主机库。公开快照不会自动构建私有 Rust 测试依赖。

Android 原生调用、登录、播放和音效仍需设备验证。运行安装类任务前，应确认设备上的包与签名，避免影响已有安装和数据。

## 许可证与分发

本项目以“源码公开、仅限非商业使用”的方式发布，不属于 OSI 定义的开源项目。原创前端源码采用 [PolyForm Noncommercial License 1.0.0](LICENSE)，允许在许可规定的用途下使用、修改和分发；商业使用须另行取得相应著作权人的书面授权。具体许可范围见 [授权说明](LICENSING.md)。

网易云适配库 `libncm_android.so` 采用 [独立受限许可](LICENSE-NCM.md)：仅限只改前端 UI、未修改后端的非商业 Cirro fork 使用。新增音源或修改后端的版本，以及非 Cirro 衍生项目，不得使用该库；即使库文件本身未修改也适用此限制。

Cirro 自带应用图标不授权衍生应用使用。独立 Cirro logo 图形采用单独的非商业许可：允许改色、等比例缩放和格式转换，禁止改变几何形状，具体范围见 [Logo 授权](LICENSE-LOGO.md)。Fork 命名规则和许可边界见 [品牌使用规则](BRANDING.md)。第三方组件保留原许可证，见 [第三方声明](THIRD_PARTY_NOTICES.md)。

维护者准备公开仓库的步骤见 [发布说明](docs/open-source-publishing.md)。
