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
 * Superizer from its sources: `SUPERIZER_DIR`, the `superizer` link in this directory (git ignores it),
 * or the `vendor/superizer` submodule (`git clone --recursive`). Build files name Maven coordinates (`cx.m42.superizer:core`), so with
 * `SUPERIZER_FROM_MAVEN=1` the same text resolves from mavenLocal instead — once 0.12.0 is published.
 */
val superizerFromMaven = System.getenv("SUPERIZER_FROM_MAVEN") == "1"
val superizerDir = listOfNotNull(System.getenv("SUPERIZER_DIR")?.let { file(it) }, file("superizer"), file("vendor/superizer"))
    .firstOrNull { it.resolve("settings.gradle.kts").exists() }
if (!superizerFromMaven && superizerDir != null) includeBuild(superizerDir)

dependencyResolutionManagement {
    repositories {
        mavenLocal { mavenContent { includeGroupAndSubgroups("cx.m42.superizer") } }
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
