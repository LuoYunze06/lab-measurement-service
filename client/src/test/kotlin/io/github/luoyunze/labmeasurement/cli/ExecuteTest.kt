package io.github.luoyunze.labmeasurement.cli

import io.github.luoyunze.labmeasurement.domain.MeasurementUnit
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The half of the client that can be checked without a service: the dispatcher, the parser, the local checks.
 *
 * Every case here is exit 1 or `help`, which is exactly the set that must never touch the network. That is
 * not a limitation of the test, it is the property being tested: a script that mistypes an argument has to
 * get "you typed it wrong" even when the service is down, so nothing on these paths may open a socket.
 */
class ExecuteTest {

    private val out = ByteArrayOutputStream()
    private val err = ByteArrayOutputStream()

    private fun run(vararg tokens: String): Int =
        execute(tokens.toList(), PrintStream(out, true, Charsets.UTF_8), PrintStream(err, true, Charsets.UTF_8))

    // The client writes through println, which is CRLF on Windows and LF elsewhere. The contract fixes the
    // text, not the platform's line ending, so the comparison normalises it rather than asserting one OS.
    private fun stdout(): String = out.toString(Charsets.UTF_8).replace("\r\n", "\n")
    private fun stderr(): String = err.toString(Charsets.UTF_8).replace("\r\n", "\n")

    @Test
    fun `no arguments prints the table and exits 1`() {
        assertEquals(1, run())
        assertTrue(stdout().contains("usage: client <command> [options]"))
        assertEquals("", stderr())
    }

    @Test
    fun `help exits 0 and lists every command`() {
        assertEquals(0, run("help"))
        listOf("new-experiment", "experiments", "record", "batch", "list", "stats", "remove", "health", "help")
            .forEach { assertTrue(stdout().contains(it), "help does not mention $it") }
    }

    @Test
    fun `an unknown command is exit 1 with a pointer to help`() {
        assertEquals(1, run("delete-everything"))
        assertEquals(
            "error: unknown command delete-everything\nrun \"client help\" for the list of commands\n",
            stderr(),
        )
    }

    @Test
    fun `a command's own help exits 0`() {
        assertEquals(0, run("record", "--help"))
        assertTrue(stdout().contains("--experiment <uuid>"))
        assertTrue(stdout().contains("(required)"))
    }

    @Test
    fun `an unknown option is exit 1`() {
        assertEquals(1, run("experiments", "--colour", "red"))
        assertEquals("error: unknown option --colour\n", stderr())
    }

    @Test
    fun `a repeated option is exit 1`() {
        assertEquals(1, run("stats", "--experiment", "a", "--experiment", "b"))
        assertEquals("error: --experiment given twice\n", stderr())
    }

    @Test
    fun `an option with no value is exit 1`() {
        assertEquals(1, run("stats", "--experiment"))
        assertEquals("error: --experiment needs a value\n", stderr())
    }

    @Test
    fun `a missing required option is exit 1`() {
        assertEquals(1, run("stats"))
        assertEquals("error: --experiment is required\n", stderr())
    }

    @Test
    fun `a value that is not a number is exit 1`() {
        assertEquals(1, run("record", "--experiment", "e", "--value", "twelve", "--unit", "CELSIUS"))
        assertEquals("error: --value must be a number, not 'twelve'\n", stderr())
    }

    @Test
    fun `a unit outside the four is exit 1`() {
        assertEquals(1, run("record", "--experiment", "e", "--value", "1", "--unit", "KELVIN"))
        assertEquals("error: --unit must be one of CELSIUS, PASCAL, VOLT, COUNT, not 'KELVIN'\n", stderr())
    }

    @Test
    fun `a timestamp that is not an instant is exit 1`() {
        assertEquals(1, run("record", "--experiment", "e", "--value", "1", "--unit", "VOLT", "--at", "yesterday"))
        assertEquals("error: --at must be an ISO-8601 instant, not 'yesterday'\n", stderr())
    }

    @Test
    fun `a limit that is not a whole number is exit 1`() {
        assertEquals(1, run("list", "--limit", "many"))
        assertEquals("error: --limit must be a whole number, not 'many'\n", stderr())
    }

    @Test
    fun `a batch file that does not exist is exit 1`() {
        assertEquals(1, run("batch", "--file", "no-such-file.json"))
        assertEquals("error: --file does not exist: no-such-file.json\n", stderr())
    }

    @Test
    fun `nothing is written to stdout when an argument is wrong`() {
        assertEquals(1, run("stats"))
        assertEquals("", stdout())
    }

    @Test
    fun `unit names are the four the service accepts, and the check is case sensitive`() {
        assertEquals(listOf("CELSIUS", "PASCAL", "VOLT", "COUNT"), MeasurementUnit.NAMES)
        assertThrows(Failure.Usage::class.java) { Arguments.unit("celsius") }
        assertEquals("CELSIUS", Arguments.unit("CELSIUS"))
    }

    @Test
    fun `tags are split, trimmed and stripped of empty pieces`() {
        assertEquals(emptyList<String>(), Arguments.tags(null))
        assertEquals(listOf("run1", "batch2"), Arguments.tags("run1,batch2"))
        assertEquals(listOf("run1", "batch2"), Arguments.tags(" run1 , batch2 "))
        assertEquals(listOf("run1"), Arguments.tags("run1,,"))
    }

    @Test
    fun `an instant is parsed strictly`() {
        assertEquals(Instant.parse("2026-12-13T09:00:00Z"), Arguments.instant("2026-12-13T09:00:00Z", "from"))
        assertThrows(Failure.Usage::class.java) { Arguments.instant("2026-12-13", "from") }
    }
}
