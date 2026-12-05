package op.i18n

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Every Russian text the apps pass to `tr` has its English: a new screen cannot ship half translated. */
class EveryStringHasEnglishTest {
    @Test
    fun everyStringHasEnglish() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val sources = listOf("apps", "op-kit/src/commonMain", "op-data/src/commonMain")
            .flatMap { File(root, it).walk().filter { f -> f.isFile && f.extension == "kt" && "/commonMain/" in f.path && f.name != "En.kt" }.toList() }
        val call = Regex("""\btr\(\s*"((?:[^"\\]|\\.)*)"""")
        val used = sources.flatMap { f -> call.findAll(f.readText()).map { it.groupValues[1].replace("\\\"", "\"") } }.toSortedSet()
        assertEquals(emptyList(), used.filter { it !in En }, "no English for these")
    }
}
