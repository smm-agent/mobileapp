package openpost.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The captcha solver of iOS against real tasks of crypto-puzzle 5 and the JVM's solver. */
class PortablePuzzleTest {
    @Test
    fun bothSolversOpenTheRealTasks(): Unit = runBlocking {
        val tasks = Json.parseToJsonElement(javaClass.getResource("/pow-testdata.json")!!.readText())
            .jsonObject.getValue("tasks").jsonArray.map { it.jsonObject }
        var checked = 0
        tasks.forEach { t ->
            val bytes = t.getValue("task").jsonArray.map { it.jsonPrimitive.int.toByte() }.toByteArray()
            val message = t.getValue("message").jsonPrimitive.content
            assertEquals(message, PortablePuzzle.solve(bytes))
            // The JVM's solver reads the 32-byte form only, which is what the server sends.
            if (t.getValue("keyLength").jsonPrimitive.int >= 32) assertEquals(message, solveCaptcha(bytes))
            checked++
        }
        assertEquals(tasks.size, checked)
    }
}
