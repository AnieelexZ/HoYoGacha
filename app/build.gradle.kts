import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.hoyogacha.app"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.hoyogacha.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 235
        versionName = "2.4.1-rc1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    androidResources {
        localeFilters += listOf("zh")
    }

    packaging {
        resources {
            excludes += listOf(
                "DebugProbesKt.bin",
                "META-INF/*.version",
                "META-INF/{AL2.0,LGPL2.1}",
                "META-INF/**/LICENSE.txt",
                "META-INF/version-control-info.textproto",
                "META-INF/**/verification.properties",
                "kotlin/**/*.kotlin_builtins",
                "kotlin-tooling-metadata.json"
            )
        }
    }

    val requireReleaseSigning = System.getenv("REQUIRE_RELEASE_SIGNING")
        ?.equals("true", ignoreCase = true) == true
    val releaseStoreFilePath = System.getenv("RELEASE_STORE_FILE")
    val hasReleaseKeystore = !releaseStoreFilePath.isNullOrBlank() && file(releaseStoreFilePath).exists()

    if (requireReleaseSigning && !hasReleaseKeystore) {
        throw GradleException("REQUIRE_RELEASE_SIGNING=true, but RELEASE_STORE_FILE is missing or unreadable.")
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            val releaseStorePassword = System.getenv("RELEASE_STORE_PASSWORD")
                ?.takeIf { it.isNotBlank() }
                ?: throw GradleException("RELEASE_STORE_PASSWORD is required when RELEASE_STORE_FILE is set.")
            val releaseKeyAlias = System.getenv("RELEASE_KEY_ALIAS")
                ?.takeIf { it.isNotBlank() }
                ?: throw GradleException("RELEASE_KEY_ALIAS is required when RELEASE_STORE_FILE is set.")
            val releaseKeyPassword = System.getenv("RELEASE_KEY_PASSWORD")
                ?.takeIf { it.isNotBlank() }
                ?: throw GradleException("RELEASE_KEY_PASSWORD is required when RELEASE_STORE_FILE is set.")
            create("release") {
                storeFile = file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".rc"
        }
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

val appVersionName = android.defaultConfig.versionName ?: "1.0.0"

tasks.register("copyVersionedDebugApk") {
    val srcApk = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk")
    val dstApk = layout.buildDirectory.file("outputs/apk/debug/app-debug-v$appVersionName.apk")
    doLast {
        val src = srcApk.get().asFile
        if (src.exists()) {
            src.copyTo(dstApk.get().asFile, overwrite = true)
        }
    }
}

tasks.register("copyVersionedReleaseApk") {
    val srcApk = layout.buildDirectory.file("outputs/apk/release/app-release.apk")
    val dstApk = layout.buildDirectory.file("outputs/apk/release/app-release-v$appVersionName.apk")
    doLast {
        val src = srcApk.get().asFile
        if (src.exists()) {
            src.copyTo(dstApk.get().asFile, overwrite = true)
        }
    }
}

afterEvaluate {
    tasks.named("assembleDebug").configure {
        finalizedBy("copyVersionedDebugApk")
    }
    tasks.named("assembleRelease").configure {
        finalizedBy("copyVersionedReleaseApk")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigationevent.compose)

    // HyperOS / 澎湃OS UI (compose-miuix-ui/miuix 0.9.5-rc06) — Liquid Glass + Blur + Preference
    implementation(libs.miuix.ui)
    implementation(libs.miuix.preference)
    implementation(libs.miuix.blur)
    implementation(libs.miuix.glass)
    implementation(libs.miuix.material)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.zxing.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
