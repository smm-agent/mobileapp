plugins {
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinxSerialization) apply false
    alias(libs.plugins.googleServices) apply false
}

/**
 * The layering, checked as text: an app never names the shell, superizer:host or another app;
 * op-contract names no app. `./gradlew checkDependencyRules`.
 */
val checkDependencyRules by tasks.registering {
    val appDirs = file("apps").listFiles()?.filter { it.resolve("build.gradle.kts").exists() }.orEmpty()
    val scripts = appDirs.associate { it.name to it.resolve("build.gradle.kts").readText() }
    val contract = file("op-contract/build.gradle.kts").readText()
    doLast {
        val problems = buildList {
            scripts.forEach { (name, text) ->
                if ("superizer.host" in text || "superizer:host" in text) add("apps/$name uses superizer host")
                if (":composeApp" in text) add("apps/$name depends on the shell")
                scripts.keys.filter { it != name }.forEach { other ->
                    if (":apps:$other" in text) add("apps/$name depends on apps/$other")
                }
            }
            if (":apps:" in contract || ":composeApp" in contract) add("op-contract depends on an app or the shell")
        }
        if (problems.isNotEmpty()) throw GradleException(problems.joinToString("\n"))
        println("Dependency rules: OK (${scripts.size} apps)")
    }
}
