package io.github.luoyunze.labmeasurement.cli

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.net.ServerSocket
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * §4: what the user sees when the service is not there.
 *
 * Measured against an address that is genuinely closed rather than a mocked refusal, because the promise is
 * about the whole path — socket, two-second budget, one line on stderr, exit 2, no stack trace — and a mock
 * would only prove the branch was reached.
 */
class DegradationTest {

    private val out = ByteArrayOutputStream()
    private val err = ByteArrayOutputStream()

    private fun run(vararg tokens: String): Int =
        execute(tokens.toList(), PrintStream(out, true, Charsets.UTF_8), PrintStream(err, true, Charsets.UTF_8))

    // println writes CRLF on Windows. The contract fixes the line, not the platform's line ending.
    private fun stderr(): String = err.toString(Charsets.UTF_8).replace("\r\n", "\n")

    private fun stdout(): String = out.toString(Charsets.UTF_8).replace("\r\n", "\n")

    @Test
    fun `a closed port is exit 2, one line, no stack trace`() {
        val address = "http://127.0.0.1:${closedPort()}"

        assertEquals(2, run("experiments", "--base", address))
        assertEquals("service unavailable at $address\n", stderr())
        assertEquals("", stdout())
    }

    @Test
    fun `a trailing slash is stripped from the address, so the message matches what was tried`() {
        val address = "http://127.0.0.1:${closedPort()}"

        assertEquals(2, run("health", "--base", "$address/"))
        assertEquals("service unavailable at $address\n", stderr())
    }

    @Test
    fun `every command that reaches the service degrades the same way`() {
        val address = "http://127.0.0.1:${closedPort()}"

        assertEquals(2, run("experiments", "--base", address))
        assertEquals(2, run("record", "--base", address, "--experiment", "e", "--value", "1", "--unit", "VOLT"))
        assertEquals(2, run("list", "--base", address))
        assertEquals(2, run("stats", "--base", address, "--experiment", "e"))
        assertEquals(2, run("remove", "--base", address, "--id", "e"))
        assertEquals(2, run("health", "--base", address))
    }

    @Test
    fun `the message names no exception class`() {
        val address = "http://127.0.0.1:${closedPort()}"

        run("experiments", "--base", address)
        val message = stderr()

        assertFalse(message.contains("Exception"), "the message leaked an exception class: $message")
        assertFalse(message.contains("\tat "), "the message leaked a stack trace: $message")
        assertEquals(1, message.lines().count { it.isNotBlank() }, "expected exactly one line: $message")
    }

    /** A port nothing is listening on: bind, read the number, release it. */
    private fun closedPort(): Int = ServerSocket(0).use { it.localPort }
}
