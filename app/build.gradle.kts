import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// 正式签名材料不入库（见 .gitignore / docs/设计方案.md 13.2）：
// 根目录存在 keystore.properties 时读取并给 release 签名，缺失时 release 仍产出未签名包（供编译校验）。
val keystorePropertiesFile = rootProject.file("keystore.properties")
val releaseKeystore = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}
val hasReleaseKeystore = keystorePropertiesFile.exists() &&
    !releaseKeystore.getProperty("storeFile").isNullOrBlank()

android {
    namespace = "com.iwip.qingci"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.iwip.qingci"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "1.0.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = rootProject.file(releaseKeystore.getProperty("storeFile"))
                storePassword = releaseKeystore.getProperty("storePassword")
                keyAlias = releaseKeystore.getProperty("keyAlias")
                keyPassword = releaseKeystore.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // 有 keystore.properties 时用正式签名；没有则保持未签名（不可直接安装，仅用于编译校验）
            signingConfig = signingConfigs.findByName("release")
        }
        // 仅用于 Macrobenchmark（:benchmark 模块），不被常规打包使用
        create("benchmark") {
            initWith(getByName("release"))
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            versionNameSuffix = "-benchmark"
        }
    }

    // 风味：standard 主包；voice 预留给 v2.0 内置离线语音模型
    flavorDimensions += "edition"
    productFlavors {
        create("standard") {
            dimension = "edition"
        }
        create("voice") {
            dimension = "edition"
            applicationIdSuffix = ".voice"
            versionNameSuffix = "-voice"
            // sherpa-onnx 2.0.1 只取 arm64-v8a（方案 6.14.2）；同时裁掉 sqlcipher 等其他 ABI
            ndk {
                abiFilters += "arm64-v8a"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        // 导出的 Room schema 作为 androidTest 的 assets，供迁移/结构测试读取
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    androidResources {
        // voice 风味：sherpa-onnx 通过 AAsset_getBuffer 直接映射资产，模型（onnx）与词表（txt）必须不压缩打包；
        // standard 风味不含此类资产，无影响
        noCompress += listOf("onnx", "txt")
    }

    lint {
        // voice 风味为控制体积只打包 arm64-v8a（方案 6.14.2），ChromeOS x86_64 不在支持范围；
        // 此告警由 voice 的 abiFilters 触发，对 standard 无实际影响，按已知设计决策关闭
        disable += "ChromeOsAbiSupport"
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

dependencies {
    // Android 基础
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // 导航 / 序列化 / 协程
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    // 数据
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.sqlcipher.android)
    implementation(libs.androidx.sqlite.ktx)
    implementation(libs.androidx.datastore.preferences)

    // 依赖注入
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // 后台任务（M3 周期补记每日兜底；Worker 通过 EntryPointAccessors 取 Hilt 依赖，不引入 hilt-work）
    implementation(libs.androidx.work.runtime.ktx)

    // 应用锁生物识别（方案 6.13）：BiometricPrompt；合并清单带入 USE_BIOMETRIC / USE_FINGERPRINT
    implementation(libs.androidx.biometric)

    // 语音记账 voice 风味（方案 6.14.2）：sherpa-onnx 2.0.1 官方 AAR 与中文小模型由
    // `python tools/fetch_voice_assets.py` 下载并校验；standard 风味不依赖这些资产
    "voiceImplementation"(files("libs/voice/sherpa-onnx-2.0.1.aar"))

    // 以下依赖已在 gradle/libs.versions.toml 锁定版本，按里程碑接入：
    // - M1：coil-compose（收据缩略图）
    // - M2：paging-runtime / paging-compose（单月 >2000 条时分页）
    // 注意：WorkManager 合并清单会带入 ACCESS_NETWORK_STATE / WAKE_LOCK / RECEIVE_BOOT_COMPLETED /
    // FOREGROUND_SERVICE 等普通权限，biometric 会带入 USE_BIOMETRIC / USE_FINGERPRINT；
    // 接入时同步更新 docs/设计方案.md 9.6 权限矩阵。

    // 单元测试（JVM）
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)

    // 设备测试
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
