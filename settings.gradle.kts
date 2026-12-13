rootProject.name = "openpost-app"

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

/**
 * Superizer is the published release from GitHub Packages (`gradle/libs.versions.toml`, `superizer`).
 * To build against a Superizer checkout instead, point `SUPERIZER_DIR` at it: the build files name Maven
 * coordinates (`cx.m42.superizer:core`), and the included build substitutes them.
 */
val superizerDir = System.getenv("SUPERIZER_DIR")?.let { file(it) }?.takeIf { it.resolve("settings.gradle.kts").exists() }
if (superizerDir != null) includeBuild(superizerDir)

dependencyResolutionManagement {
    repositories {
        mavenLocal { mavenContent { includeGroupAndSubgroups("cx.m42.superizer") } }
        // GitHub Packages asks for a token even to read a public package: a token with `read:packages` as
        // SuperizerPackagesUsername / SuperizerPackagesPassword in ~/.gradle/gradle.properties, or
        // ORG_GRADLE_PROJECT_* in the environment (CI: the workflow's GITHUB_TOKEN).
        if (superizerDir == null) {
            fun property(name: String) = providers.gradleProperty(name)
                .orElse(providers.environmentVariable("ORG_GRADLE_PROJECT_$name"))
            maven {
                name = "SuperizerPackages"
                url = uri("https://maven.pkg.github.com/adminization/superizer")
                credentials {
                    username = property("SuperizerPackagesUsername").orNull
                    password = property("SuperizerPackagesPassword").orNull
                }
                mavenContent { includeGroupAndSubgroups("cx.m42.superizer") }
            }
        }
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

// The shell: registers the apps and opens OpenPost. No screens of its own.
include(":composeApp")
// App ids and the configs of the jumps between apps. The only thing apps share.
include(":op-contract")
// The client of the servers: mobile API, GraphQL v2, live updates, models, the session.
include(":op-data")
// Theme, components, strings (RU + EN), the media player.
include(":op-kit")
// The apps. Each sees op-contract and its AppRuntime — never the shell, never another app.
include(":apps:openpost")
include(":apps:video-editor")
include(":apps:photo-editor")
include(":apps:assistant")
