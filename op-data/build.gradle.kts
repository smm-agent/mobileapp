import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/** The client of an OpenPost server: the mobile API, GraphQL v2, the live stream, the models, the session. */
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.kotlinxSerialization)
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
            api(project(":op-contract"))
            api(libs.ktor.client.core)
            api(libs.kotlinx.coroutines.core)
        }
        // Android and the JVM of the tests share the platform's BigInteger and ciphers.
        androidMain { kotlin.srcDir("src/jvmShared/kotlin") }
        androidMain.dependencies { implementation(libs.ktor.client.okhttp) }
        val desktopMain by getting
        desktopMain.kotlin.srcDir("src/jvmShared/kotlin")
        desktopMain.dependencies { implementation(libs.ktor.client.okhttp) }
        wasmJsMain.dependencies { implementation(libs.ktor.client.js) }
        iosMain.dependencies { implementation(libs.ktor.client.darwin) }
        val desktopTest by getting
        desktopTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
    }
}

android {
    namespace = "app.openpost.data"
    compileSdk = libs.versions.androidCompileSdk.get().toInt()
    defaultConfig { minSdk = libs.versions.androidMinSdk.get().toInt() }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
