package io.github.luoyunze.labmeasurement.e2e

import io.github.luoyunze.labmeasurement.cli.execute
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.TestMethodOrder

/**
 * The client and the service, over a real socket, in the order a user would use them.
 *
 * What is being proven here is not any single command — the contract tests cover the endpoints and the client's
 * own tests cover the rendering. It is the seam: that the two halves agree about field names, that a 201 becomes
 * exit 0 and a 400 becomes exit 3, that the CLI's JSON is the service's JSON. Every bug found on Day 3 lived in
 * that seam and none of them was visible from either side alone.
 *
 * The class is ordered and shares state on purpose. A create, a read, an aggregate and a delete in the order a
 * person would type them is the thing worth testing; four independent tests against a shared running service
 * would each need their own experiment and would not check that the delete removed what the create made.
 *
 * `PER_CLASS` is what lets [startService] be an instance method and the ids below be plain fields: the fixture
 * outlives a single test, so the class is the fixture.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
class ServiceEndToEndTest {

    private var experimentId: String = ""
    private var readingId: String = ""

    @Test
    @Order(1)
    fun `health answers with the service version`() {
        val run = run("health")

        assertEquals(0, run.code, run.err)
        assertEquals("ok 1.1.0", run.out.trim())
        assertEquals("", run.err)
    }

    @Test
    @Order(2)
    fun `new-experiment prints the id and the name`() {
        val run = run("new-experiment", "--name", "Tensile run 4", "--desc", "strain to failure")

        assertEquals(0, run.code, run.err)
        val columns = run.out.trim().split("  ")
        assertEquals(2, columns.size, "expected id and name, got: ${run.out}")
        assertTrue(columns[0].isNotBlank())
        assertEquals("Tensile run 4", columns[1])
        experimentId = columns[0]
    }

    @Test
    @Order(3)
    fun `experiments shows what was just created`() {
        val run = run("experiments")

        assertEquals(0, run.code, run.err)
        assertTrue(run.out.contains(experimentId), "the new experiment is missing: ${run.out}")
        assertTrue(run.out.contains("Tensile run 4"))
    }

    @Test
    @Order(4)
    fun `record prints the reading id and the time the service stamped`() {
        val run = run(
            "record",
            "--experiment", experimentId,
            "--value", "12.5",
            "--unit", "CELSIUS",
            "--sensor", "t1",
            "--operator", "Luo Yunze",
            "--tags", "run1,batch2",
        )

        assertEquals(0, run.code, run.err)
        val columns = run.out.trim().split("  ")
        assertEquals(2, columns.size, "expected id and recordedAt, got: ${run.out}")
        assertTrue(columns[1].endsWith("Z"), "recordedAt is not an ISO-8601 instant: ${columns[1]}")
        readingId = columns[0]
    }

    @Test
    @Order(5)
    fun `list prints the reading in the contract's five columns`() {
        val run = run("list", "--experiment", experimentId)

        assertEquals(0, run.code, run.err)
        val row = run.out.trim().lines().single().split("  ")
        assertEquals(5, row.size, "expected five columns, got: ${run.out}")
        assertEquals(readingId, row[0])
        assertTrue(row[1].endsWith("Z"))
        assertEquals("12.5 CELSIUS", row[2])
        assertEquals("t1", row[3])
        // Compared as a set: the service stores tags in a set and hands them back in its own order, which is
        // lexicographic. The contract fixes which tags a reading carries, not the order they come back in, and
        // this test found that out the hard way on Day 4.
        assertEquals(setOf("run1", "batch2"), row[4].split(",").toSet())
    }

    @Test
    @Order(6)
    fun `stats prints a count and four numbers for one reading`() {
        val run = run("stats", "--experiment", experimentId)

        assertEquals(0, run.code, run.err)
        // Population deviation of a single value is zero, not the sample formula's undefined.
        assertEquals("count   1\nmin     12.5\nmax     12.5\nmean    12.5\nstdDev  0.0", run.out.trim())
    }

    @Test
    @Order(7)
    fun `batch reports the rejected item by index and still exits 0`() {
        val file = File.createTempFile("batch", ".json")
        file.deleteOnExit()
        file.writeText(
            """
            [
              {"experimentId":"$experimentId","value":1.0,"unit":"VOLT","sensorId":"b1"},
              {"experimentId":"$experimentId","value":2.0,"unit":"VOLT","sensorId":"b1"},
              {"experimentId":"$experimentId","value":3.0,"unit":"KELVIN","sensorId":"b1"}
            ]
            """.trimIndent(),
        )

        val run = run("batch", "--file", file.absolutePath)

        assertEquals(0, run.code, run.err)
        val lines = run.out.trim().lines()
        assertEquals("accepted 2  rejected 1", lines[0])
        // The index is a three-character column, so a one-digit index carries four spaces before the status —
        // aligned with `index 17` and `index 402`, which is what §2.4's example shows.
        assertTrue(lines[1].startsWith("  index 2"), "unexpected rejection line: ${lines[1]}")
        assertTrue(
            lines[1].contains("400  unit must be one of CELSIUS, PASCAL, VOLT, COUNT"),
            "the service's own message should be passed through: ${lines[1]}",
        )
    }

    @Test
    @Order(8)
    fun `a reading the service refuses is exit 3 with the service's sentence`() {
        val run = run("record", "--experiment", experimentId, "--value", "1000001", "--unit", "CELSIUS")

        assertEquals(3, run.code, "expected the service's refusal to be exit 3")
        assertTrue(run.err.startsWith("error: "), "stderr must carry the error prefix: ${run.err}")
        assertTrue(run.err.contains("value"), "expected the service's message about value: ${run.err}")
        assertEquals("", run.out)
    }

    @Test
    @Order(9)
    fun `stats of an experiment that does not exist is exit 3`() {
        val run = run("stats", "--experiment", "00000000-0000-4000-8000-000000000000")

        assertEquals(3, run.code)
        assertTrue(run.err.startsWith("error: "), run.err)
    }

    @Test
    @Order(10)
    fun `remove deletes the reading and a second remove is exit 3`() {
        val first = run("remove", "--id", readingId)
        assertEquals(0, first.code, first.err)
        assertEquals("removed $readingId", first.out.trim())

        // §2.7: the client does not hide the difference between "it was there" and "it was not".
        val second = run("remove", "--id", readingId)
        assertEquals(3, second.code)
    }

    @Test
    @Order(11)
    fun `the batch readings are still there after the single reading was removed`() {
        val run = run("list", "--experiment", experimentId)

        assertEquals(0, run.code, run.err)
        assertEquals(2, run.out.trim().lines().size, "expected the two accepted batch readings: ${run.out}")
        assertTrue(run.out.contains("1.0 VOLT"))
    }

    @BeforeAll
    fun startService() {
        ServiceProcess.start()
    }

    @AfterAll
    fun stopService() {
        ServiceProcess.stop()
    }

    private fun run(vararg tokens: String): Run {
        val out = ByteArrayOutputStream()
        val err = ByteArrayOutputStream()
        val code = execute(
            tokens.toList() + listOf("--base", ServiceProcess.base),
            PrintStream(out, true, Charsets.UTF_8),
            PrintStream(err, true, Charsets.UTF_8),
        )
        return Run(
            code,
            out.toString(Charsets.UTF_8).replace("\r\n", "\n"),
            err.toString(Charsets.UTF_8).replace("\r\n", "\n"),
        )
    }

    private data class Run(val code: Int, val out: String, val err: String)
}
