import java.util.Properties
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import org.gradle.api.tasks.testing.Test
import groovy.json.JsonOutput

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sfcompose)
}

// 签名接线跟 PearWall 同一套：MOMENTO_SIGNING_* 四个属性（gradle.properties 或环境变量），
// 配齐了 release/debug 都用签名构建；一个都没配则静默跳过（出未签名包）。配置一半会直接报错。
fun signingProperty(name: String) =
    providers.gradleProperty(name).orElse(providers.environmentVariable(name))

val signingStoreFile = signingProperty("MOMENTO_SIGNING_STORE_FILE")
val signingStorePassword = signingProperty("MOMENTO_SIGNING_STORE_PASSWORD")
val signingKeyAlias = signingProperty("MOMENTO_SIGNING_KEY_ALIAS")
val signingKeyPassword = signingProperty("MOMENTO_SIGNING_KEY_PASSWORD")
val signingProperties = listOf(
    signingStoreFile,
    signingStorePassword,
    signingKeyAlias,
    signingKeyPassword,
)
val hasSigningProperties = signingProperties.any { it.isPresent }
val isSigningConfigured = signingProperties.all { it.isPresent }

check(!hasSigningProperties || isSigningConfigured) {
    "Cirro signing requires all MOMENTO_SIGNING_* properties to be configured"
}

val classicNdkVersion = "28.2.13676358"
val generatingBaselineProfile = providers.gradleProperty("baselineProfile")
    .map(String::toBooleanStrict).getOrElse(false)
val nativeAbis = if (generatingBaselineProfile) listOf("x86_64") else listOf("arm64-v8a")
val nativeBuildMode = providers.gradleProperty("cirro.nativeBuild").getOrElse("source")
check(nativeBuildMode in setOf("source", "prebuilt")) {
    "cirro.nativeBuild must be source or prebuilt"
}
val buildNativeFromSource = nativeBuildMode == "source"
val versionCodeFile = rootProject.layout.projectDirectory.file("gradle/version-code.txt")
val appVersionCode = providers.fileContents(versionCodeFile).asText.get().trim().toInt()

android {
    namespace = "com.nevoit.cirro"
    ndkVersion = classicNdkVersion
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        buildConfigField(
            "String", "NATIVE_SOURCE_CONFIGURATION",
            JsonOutput.toJson(rootProject.file("API/ncm-android/resources/source_configuration.json").readText(Charsets.UTF_8)),
        )
        applicationId = "com.nevoit.cirro"
        minSdk = 28
        targetSdk = 37
        versionCode = appVersionCode
        versionName = "1.0"

        // 模拟器采集显式启用 x86_64，日常构建仍只打包 ARM64 原生库。
        ndk {
            abiFilters += nativeAbis
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (isSigningConfigured) {
            create("nev") {
                storeFile = file(signingStoreFile.get())
                storePassword = signingStorePassword.get()
                keyAlias = signingKeyAlias.get()
                keyPassword = signingKeyPassword.get()
            }
        }
    }
    buildTypes {
        debug {
            if (isSigningConfigured) {
                signingConfig = signingConfigs.getByName("nev")
            }
        }
        release {
            if (isSigningConfigured) {
                signingConfig = signingConfigs.getByName("nev")
            }
            optimization {
                enable = true
            }
        }
        create("benchmark") {
            initWith(getByName("release"))
            // 采集源符号规则，交给正式构建的 R8 重写，避免复用采集 APK 的混淆名称。
            if (generatingBaselineProfile) {
                optimization {
                    enable = false
                }
            }
            matchingFallbacks += "release"
            isDebuggable = false
            signingConfig = signingConfig ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        jniLibs.useLegacyPackaging = true
    }
}

class AdvanceReleaseVersionCode(private val file: File, private val builtVersionCode: Int) : Action<Task> {
    override fun execute(task: Task) {
        // assembleRelease and bundleRelease can both finish with the same build number.
        if (file.readText(Charsets.UTF_8).trim().toInt() != builtVersionCode) return

        val next = Math.incrementExact(builtVersionCode)
        val pending = Files.createTempFile(file.toPath().parent, "version-code-", ".tmp")
        try {
            Files.writeString(pending, "$next\n", Charsets.UTF_8)
            Files.move(pending, file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(pending)
        }
        task.logger.lifecycle("Release versionCode: $builtVersionCode. Next versionCode: $next.")
    }
}

tasks.configureEach {
    if (name == "assembleRelease" || name == "bundleRelease") {
        doLast("advanceReleaseVersionCode", AdvanceReleaseVersionCode(versionCodeFile.asFile, appVersionCode))
    }
}

dependencies {
    implementation(project(":reorderable"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.text)
    implementation(libs.androidx.compose.ui.util)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.animation.core)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.graphics.shapes)
    implementation(project(":shapes"))
    implementation(libs.kyant.backdrop)
    implementation(libs.material.color.utilities)
    implementation(libs.serialization.json)
    implementation(libs.zxing.core)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.effect)
    implementation(libs.media3.session)
    implementation(libs.media3.datasource)
    implementation(libs.media3.database)
    implementation(libs.onnxruntime.android)
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)
    implementation(libs.koin.compose.viewmodel)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    "benchmarkImplementation"(libs.androidx.compose.runtime.tracing)
    // Newer Android versions reject the writable native library injected by the test process.
    "benchmarkImplementation"(libs.androidx.tracing.perfetto.binary)
}

configurations.configureEach {
    exclude(group = "androidx.compose.material3")
    // backdrop 传递依赖了 com.kyant0/shapes，这里由本地 :shapes 源码提供
    exclude(group = "io.github.kyant0", module = "shapes")
    exclude(group = "io.github.kyant0", module = "shapes-android")
}

if (buildNativeFromSource) {
    val localSdkDirectory = rootProject.file("local.properties")
        .takeIf { it.exists() }
        ?.let { propertiesFile ->
            Properties().apply { propertiesFile.inputStream().use(::load) }
                .getProperty("sdk.dir")
        }
    val sdkDirectory = file(
        (localSdkDirectory
            ?: System.getenv("ANDROID_HOME")
            ?: System.getenv("ANDROID_SDK_ROOT")
            ?: error("Android SDK not found: set sdk.dir in local.properties or ANDROID_HOME"))
            .replace("\\:", ":")
    )
    val nativeOutputDirectory = layout.buildDirectory.dir("generated/rust-jniLibs")
    val buildClassicNative = tasks.register<Exec>("buildClassicNative") {
        val ndkDirectory = sdkDirectory.resolve("ndk/$classicNdkVersion")
        workingDir(rootProject.file("classic"))
        inputs.file(rootProject.file("classic/Cargo.toml"))
        inputs.file(rootProject.file("classic/Cargo.lock"))
        inputs.dir(rootProject.file("classic/src"))
        inputs.property("abis", nativeAbis)
        outputs.dir(nativeOutputDirectory)
        environment("ANDROID_NDK_HOME", ndkDirectory.absolutePath)
        commandLine(
            listOf("cargo", "ndk") + nativeAbis.flatMap { listOf("-t", it) } + listOf(
                "-o", nativeOutputDirectory.get().asFile.absolutePath,
                "build", "--release",
            )
        )
    }
    android.sourceSets["main"].jniLibs.directories.add(nativeOutputDirectory.get().asFile.absolutePath)
    tasks.named("preBuild").configure { dependsOn(buildClassicNative) }

    val hostLyricsTarget = rootProject.layout.projectDirectory.dir("API/cirro-lyrics/target")
    val hostMusicTarget = rootProject.layout.projectDirectory.dir("API/ncm-android/target")
    val buildHostMusic = tasks.register<Exec>("buildHostMusic") {
        workingDir(rootProject.file("API/ncm-android"))
        inputs.files(
            rootProject.file("API/ncm-android/Cargo.toml"),
            rootProject.file("API/ncm-android/Cargo.lock"),
            rootProject.file("API/ncm-api-rs/Cargo.toml"),
            rootProject.file("API/ncm-api-rs/build.rs"),
        )
        inputs.dir(rootProject.file("API/ncm-android/src"))
        inputs.dir(rootProject.file("API/ncm-android/resources"))
        inputs.dir(rootProject.file("API/ncm-api-rs/src"))
        outputs.file(hostMusicTarget.file("debug/${System.mapLibraryName("ncm_android")}"))
        commandLine("cargo", "build", "--lib", "--locked", "--target-dir", hostMusicTarget.asFile.absolutePath)
    }
    val buildHostLyrics = tasks.register<Exec>("buildHostLyrics") {
        workingDir(rootProject.file("API/cirro-lyrics"))
        inputs.files(
            rootProject.file("API/cirro-lyrics/Cargo.toml"),
            rootProject.file("API/cirro-lyrics/Cargo.lock"),
            rootProject.file("API/ncm-api-rs/Cargo.toml"),
            rootProject.file("API/ncm-api-rs/build.rs"),
        )
        inputs.dir(rootProject.file("API/cirro-lyrics/src"))
        inputs.dir(rootProject.file("API/ncm-api-rs/src"))
        outputs.file(hostLyricsTarget.file("debug/${System.mapLibraryName("cirro_lyrics")}"))
        commandLine("cargo", "build", "--lib", "--locked", "--target-dir", hostLyricsTarget.asFile.absolutePath)
    }

    tasks.withType<Test>().configureEach {
        // Matching tests execute the same Rust implementation as Android, compiled for the test JVM's host.
        dependsOn(buildHostLyrics, buildHostMusic)
        systemProperty("java.library.path", listOf(hostLyricsTarget, hostMusicTarget)
            .joinToString(File.pathSeparator) { it.dir("debug").asFile.absolutePath })
    }
} else {
    val verifyPrebuiltNative = tasks.register("verifyPrebuiltNative") {
        val libraries = nativeAbis.flatMap { abi ->
            listOf("classic", "ncm_android", "cirro_lyrics").map { library ->
                layout.projectDirectory.file("src/main/jniLibs/$abi/lib$library.so").asFile
            }
        }
        inputs.files(libraries)
        doLast {
            check(libraries.all { it.isFile }) {
                "Missing prebuilt native libraries: ${libraries.filterNot { it.isFile }.joinToString()}"
            }
        }
    }
    tasks.named("preBuild").configure { dependsOn(verifyPrebuiltNative) }
    tasks.withType<Test>().configureEach {
        providers.gradleProperty("cirro.hostNativeDirectory").orNull?.let {
            systemProperty("java.library.path", it)
        }
    }
}

tasks.withType<Test>().configureEach {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
