package io.github.luoyunze.labmeasurement.cli

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * `batch --file`, the part that decides what to send before sending it.
 *
 * Written a day late, and the reason is worth keeping: the coverage report on Day 4 showed `BatchFile` with
 * 19 uncovered branches — the whole class, because the end-to-end test only ever exercised the happy path with
 * three readings. Every refusal in §2.4 lives in the branches nobody ran, which is exactly the code a user hits
 * by accident.
 */
class BatchFileTest {

    private fun file(contents: String): String {
        val file = File.createTempFile("readings", ".json")
        file.deleteOnExit()
        file.writeText(contents)
        return file.absolutePath
    }

    @Test
    fun `an array of readings is read as it stands`() {
        val path = file(
            """
            [
              {"experimentId":"e","value":1.0,"unit":"VOLT","sensorId":"s1","tags":["a"]},
              {"experimentId":"e","value":2.0,"unit":"CELSIUS"}
            ]
            """.trimIndent(),
        )

        val readings = BatchFile.read(path)

        assertEquals(2, readings.size)
        assertEquals(1.0, readings[0].value)
        assertEquals("VOLT", readings[0].unit)
        assertEquals(listOf("a"), readings[0].tags)
        assertEquals(null, readings[1].sensorId)
    }

    @Test
    fun `an object with a measurements array is accepted too`() {
        val path = file("""{"measurements":[{"experimentId":"e","value":3.5,"unit":"PASCAL"}]}""")

        val readings = BatchFile.read(path)

        assertEquals(1, readings.size)
        assertEquals(3.5, readings[0].value)
    }

    @Test
    fun `an unknown field is ignored rather than refused`() {
        // §1: an unknown field in a request body is ignored, so a file written against a later draft still works.
        val path = file("""[{"experimentId":"e","value":1.0,"unit":"VOLT","debug":true}]""")

        assertEquals(1, BatchFile.read(path).size)
    }

    @Test
    fun `a file that is not JSON is exit 1`() {
        val failure = assertThrows(Failure.Usage::class.java) { BatchFile.read(file("not json at all")) }

        assertTrue(failure.message!!.contains("is not JSON"), failure.message)
        assertEquals(Outcome.UsageError, failure.outcome)
    }

    @Test
    fun `a JSON value that is neither an array nor an object is exit 1`() {
        val failure = assertThrows(Failure.Usage::class.java) { BatchFile.read(file("42")) }

        assertTrue(failure.message!!.contains("array of readings"), failure.message)
    }

    @Test
    fun `an object with no measurements array is exit 1`() {
        val failure = assertThrows(Failure.Usage::class.java) { BatchFile.read(file("""{"readings":[]}""")) }

        // `measurements` defaults to an empty list, and §1 tells the JSON reader to ignore unknown keys, so an
        // object that never had the array is indistinguishable from one that had it empty. Both are "no
        // readings", which is the honest thing to say.
        assertTrue(failure.message!!.contains("no readings"), failure.message)
    }

    @Test
    fun `an object whose measurements is not an array is exit 1`() {
        val failure = assertThrows(Failure.Usage::class.java) { BatchFile.read(file("""{"measurements":5}""")) }

        assertTrue(failure.message!!.contains("does not hold readings"), failure.message)
    }

    @Test
    fun `an item missing every field is still a reading, and the service decides`() {
        // §7: the client checks what it must to avoid sending nonsense, and "is this a valid reading" is not on
        // that list. An all-null item is a request the service answers with a 400 naming the field.
        val readings = BatchFile.read(file("""[{"nope":1}]"""))

        assertEquals(1, readings.size)
        assertEquals(null, readings[0].experimentId)
        assertEquals(null, readings[0].value)
    }

    @Test
    fun `an empty file of readings is exit 1, not a request the service has to refuse`() {
        val failure = assertThrows(Failure.Usage::class.java) { BatchFile.read(file("[]")) }

        assertTrue(failure.message!!.contains("no readings"), failure.message)
    }

    @Test
    fun `more than 1000 readings is refused locally`() {
        val one = """{"experimentId":"e","value":1.0,"unit":"VOLT"}"""
        val path = file((1..1_001).joinToString(prefix = "[", postfix = "]", separator = ",") { one })

        val failure = assertThrows(Failure.Usage::class.java) { BatchFile.read(path) }

        assertTrue(failure.message!!.contains("1001 readings"), failure.message)
        assertTrue(failure.message!!.contains("nothing was sent"), failure.message)
    }

    @Test
    fun `exactly 1000 readings is allowed`() {
        val one = """{"experimentId":"e","value":1.0,"unit":"VOLT"}"""
        val path = file((1..1_000).joinToString(prefix = "[", postfix = "]", separator = ",") { one })

        assertEquals(1_000, BatchFile.read(path).size)
    }

    @Test
    fun `a path that does not exist is exit 1 and says which path`() {
        val failure = assertThrows(Failure.Usage::class.java) { BatchFile.read("no-such-file.json") }

        assertEquals("error: --file does not exist: no-such-file.json", failure.message)
    }
}
