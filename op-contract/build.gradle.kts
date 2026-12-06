import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/** App ids and the configs of the jumps between apps. Names no app and no shell. */
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.kotlinxSerialization)
}

kotlin {
    explicitApi()
    androidTarget { compilerOptions { jvmTarget.set(JvmTarget.JVM_11) } }
    // JVM only for the tests of the modules above; no desktop app is built.
    jvm("desktop")
    iosArm64()
    iosSimulatorArm64()
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs { browser() }

    sourceSets {
        commonMain.dependencies {
            api(libs.superizer.core)
            api(libs.kotlinx.serialization.json)
        }
        val desktopTest by getting
        desktopTest.dependencies { implementation(kotlin("test")) }
    }
}

android {
    namespace = "app.openpost.contract"
    compileSdk = libs.versions.androidCompileSdk.get().toInt()
    defaultConfig { minSdk = libs.versions.androidMinSdk.get().toInt() }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
