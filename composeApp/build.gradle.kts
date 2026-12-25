import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import java.util.Properties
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

/**
 * Firebase config is a per-deployment file and is not in the repository (`.gitignore`; CI writes it from the
 * `GOOGLE_SERVICES_JSON_BASE64` secret). Applying the plugin without it fails the Android build outright, so it is
 * applied only when the file is there: a clone with no Firebase project still builds, installs and runs — it just
 * never receives a push. Superizer's host carries the FCM service; this file only gives it a project to register with.
 */
if (layout.projectDirectory.file("google-services.json").asFile.exists()) {
    apply(plugin = libs.plugins.googleServices.get().pluginId)
} else {
    logger.lifecycle("composeApp: no google-services.json — push notifications will be inert in this build")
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
        // Self-update (Superizer `updates`) in the `github` build type alone, so the release build carries
        // none of its code. Lazily: the build type's Kotlin source set exists only after `android {}`.
        matching { it.name == "androidGithub" }.configureEach {
            dependencies { implementation(libs.superizer.updates) }
        }
    }
}

/**
 * The upload key: from the environment (CI, `.github/workflows/android.yml`) or `keystore.properties`
 * next to this file (git ignores it: storeFile, storePassword, keyAlias, keyPassword). Without it
 * `release` and `github` build unsigned.
 */
val keystoreProperties = file("keystore.properties").takeIf { it.exists() }
    ?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }

fun signingValue(env: String, property: String): String? =
    providers.environmentVariable(env).orNull?.ifEmpty { null }
        ?: keystoreProperties?.getProperty(property)?.ifEmpty { null }

val keystorePath = signingValue("ANDROID_KEYSTORE_FILE", "storeFile")

android {
    namespace = "app.openpost"
    compileSdk = libs.versions.androidCompileSdk.get().toInt()
    defaultConfig {
        applicationId = "app.openpost"
        minSdk = libs.versions.androidMinSdk.get().toInt()
        targetSdk = libs.versions.androidTargetSdk.get().toInt()
        // CI sets it (1000 + run number): only ever grows, so every published APK is newer than the
        // last. The tag `android-<versionCode>` is what installed `github` builds compare. Local builds: 1.
        versionCode = providers.environmentVariable("ANDROID_VERSION_CODE").orNull?.toIntOrNull() ?: 1
        versionName = "0.1.0"
        manifestPlaceholders["appLinkHost"] =
            providers.gradleProperty("APP_LINK_HOST").orNull?.takeIf { it.isNotBlank() }
                ?: providers.environmentVariable("APP_LINK_HOST").orNull?.takeIf { it.isNotBlank() }
                ?: "openpost.m42.cx"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures { buildConfig = true }

    signingConfigs {
        // Declared only when the key is there: a signingConfig whose storeFile is missing fails the build.
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = signingValue("ANDROID_KEYSTORE_PASSWORD", "storePassword")
                keyAlias = signingValue("ANDROID_KEY_ALIAS", "keyAlias")
                keyPassword = signingValue("ANDROID_KEY_PASSWORD", "keyPassword")
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
        // The APK published to GitHub Releases (`android.yml`, tag `android-<versionCode>`) that updates
        // itself: `release` plus `src/androidGithub` — the code, and the manifest adding
        // REQUEST_INSTALL_PACKAGES and Superizer's receivers. A build type and not a runtime switch:
        // Google Play forbids an app it distributes to update itself, so a future Play build (`release`)
        // must carry neither the permission nor the code. Same applicationId; a phone holding a
        // Play-signed install has to uninstall once to move to this channel — the app says so.
        create("github") {
            initWith(getByName("release"))
            // Libraries (:op-*, :apps:*, Superizer) have no `github` variant.
            matchingFallbacks += "release"
        }
    }

    sourceSets {
        // Named explicitly: the Kotlin plugin's `src/androidGithub` path is applied after AGP collects the
        // variant's manifests, and without this line the APK silently lacks the permission and receivers.
        getByName("github").manifest.srcFile("src/androidGithub/AndroidManifest.xml")
    }
}
