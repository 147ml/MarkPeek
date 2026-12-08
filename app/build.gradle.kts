plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.markpeek"
    // AGP 9.x 的 minor SDK DSL：Compose 1.13 / backdrop 2.x 要求 android-37.2（不是 37.0）
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.markpeek"
        minSdk = 26
        targetSdk = 34
        versionCode = 20
        versionName = "2.1.1"
    }

    // 发布签名：keystore 与口令属隐私，不入库。
    // 本地构建在 ~/.gradle/gradle.properties（仓库外）配置 MARKPEEK_KEYSTORE_PATH /
    // MARKPEEK_STORE_PASSWORD / MARKPEEK_KEY_ALIAS / MARKPEEK_KEY_PASSWORD；
    // 开源克隆没有 keystore 时不注册 release 签名：debug 用系统 debug 签名、release 产出 unsigned，开箱可构建。
    val releaseKeystore = providers.gradleProperty("MARKPEEK_KEYSTORE_PATH")
        .orElse(providers.environmentVariable("MARKPEEK_KEYSTORE_PATH"))
        .orElse("release.keystore")
        .map { file(it) }
        .get()
    val hasReleaseKeystore = releaseKeystore.exists()

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = providers.gradleProperty("MARKPEEK_STORE_PASSWORD")
                    .orElse(providers.environmentVariable("MARKPEEK_STORE_PASSWORD"))
                    .get()
                keyAlias = providers.gradleProperty("MARKPEEK_KEY_ALIAS")
                    .orElse(providers.environmentVariable("MARKPEEK_KEY_ALIAS"))
                    .get()
                keyPassword = providers.gradleProperty("MARKPEEK_KEY_PASSWORD")
                    .orElse(providers.environmentVariable("MARKPEEK_KEY_PASSWORD"))
                    .get()
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 有 keystore 时用自己的签名；没有（如开源克隆）时保持 AGP 默认，产出 unsigned APK
            if (hasReleaseKeystore) signingConfig = signingConfigs.getByName("release")
        }
        debug {
            // 有 keystore 时统一用自己的签名；没有时保持 AGP 默认的 debug 签名，装得上
            if (hasReleaseKeystore) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

base {
    archivesName = "MarkPeek-${android.defaultConfig.versionName}"
}

dependencies {
    // AndroidX Core（View 栈保留）
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("com.google.android.material:material:1.14.0")

    // Compose（2026-10-17 界面重写）
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // 液态玻璃（统一玻璃设计）
    implementation("io.github.kyant0:backdrop:2.0.2")

    // Markwon - Markdown 渲染（核心库）
    val markwonVersion = "4.6.2"
    implementation("io.noties.markwon:core:$markwonVersion")
    implementation("io.noties.markwon:ext-tables:$markwonVersion")
    implementation("io.noties.markwon:ext-strikethrough:$markwonVersion")
    implementation("io.noties.markwon:html:$markwonVersion")
    implementation("io.noties.markwon:image:$markwonVersion")
}
