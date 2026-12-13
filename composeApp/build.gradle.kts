import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpackConfig

/** The shell: registers OpenPost and its editors, gives them the connections. No screens of its own. */
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinxSerialization)
}

kotlin {
    androidTarget { compilerOptions { jvmTarget.set(JvmTarget.JVM_11) } }
    // JVM for the tests only: no desktop app is built.
    jvm("desktop")
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            // What `import ComposeApp` of iosApp links.
            baseName = "ComposeApp"
            isStatic = true
            // The video editor's native screen API (NativeEditor, NativeEditorRegistry) is for Swift to see.
            export(project(":apps:video-editor"))
        }
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            commonWebpackConfig {
                outputFileName = "composeApp.js"
                devServer = (devServer ?: KotlinWebpackConfig.DevServer()).apply { port = 8090 }
            }
        }
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":op-contract"))
            implementation(project(":op-data"))
            implementation(project(":op-kit"))
            implementation(project(":apps:openpost"))
            implementation(project(":apps:video-editor"))
            implementation(project(":apps:photo-editor"))
            implementation(project(":apps:assistant"))
            implementation(libs.superizer.core)
            implementation(libs.superizer.ui)
            implementation(libs.superizer.host)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.compose.foundation)
            implementation(libs.androidx.fragment)
        }
        // api: a framework exports only what it depends on as api.
        iosMain.dependencies { api(project(":apps:video-editor")) }
        wasmJsMain.dependencies { implementation(libs.kotlinx.browser) }
        val desktopTest by getting
        desktopTest.dependencies {
            implementation(kotlin("test"))
            implementation(compose.desktop.currentOs)
            implementation(libs.compose.ui.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.superizer.testing)
        }
    }
}

android {
    namespace = "app.openpost"
    compileSdk = libs.versions.androidCompileSdk.get().toInt()
    defaultConfig {
        applicationId = "app.openpost"
        minSdk = libs.versions.androidMinSdk.get().toInt()
        targetSdk = libs.versions.androidTargetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures { buildConfig = true }
}
