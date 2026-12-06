import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/** Theme, components, strings (RU + EN), the video player and pictures — what every OpenPost app is drawn with. */
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    androidTarget { compilerOptions { jvmTarget.set(JvmTarget.JVM_11) } }
    jvm("desktop")
    iosArm64()
    iosSimulatorArm64()
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs { browser() }

    sourceSets {
        commonMain.dependencies {
            api(libs.compose.runtime)
            api(libs.compose.foundation)
            api(libs.compose.ui)
            api("org.jetbrains.compose.components:components-resources:1.11.1")
            api(libs.superizer.ui.kit)
            api(libs.superizer.ui)
            api(libs.coil.compose)
            api(libs.coil.network.ktor3)
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.datetime)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.zxing.android)
            implementation(libs.media3.exoplayer)
            implementation(libs.media3.ui)
        }
        wasmJsMain.dependencies { implementation(libs.kotlinx.browser) }
        val desktopTest by getting
        desktopTest.dependencies { implementation(kotlin("test")) }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "op.res"
}

android {
    namespace = "app.openpost.kit"
    compileSdk = libs.versions.androidCompileSdk.get().toInt()
    defaultConfig { minSdk = libs.versions.androidMinSdk.get().toInt() }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
