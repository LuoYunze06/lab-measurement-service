package io.github.luoyunze.labmeasurement.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * The grammar of §5, tested where it lives rather than through the dispatcher.
 *
 * The end-to-end and `execute` tests cover the errors a user sees, but they only reach the paths a command
 * happens to use. `Options.parse` is the one piece of the client that every invocation goes through, and the
 * coverage report on Day 4 showed ten of its branches never taken — all of them in the two spellings of an
 * option that nobody types in a test: `--key=value` and `--key=`.
 */
class OptionsTest {

    private val allowed = setOf("name", "value", "help")

    private fun parse(vararg tokens: String): Options = Options.parse(tokens.toList(), allowed)

    @Test
    fun `both spellings of an option are accepted`() {
        assertEquals("run 4", parse("--name", "run 4").required("name"))
        assertEquals("run 4", parse("--name=run 4").required("name"))
    }

    @Test
    fun `a value may start with a dash when it is attached with an equals sign`() {
        // `--desc=--dry-run` is a description, not a second option; a following token that starts with `--`
        // is a different matter, and the parser refuses that one below.
        assertEquals("--dry-run", parse("--name=--dry-run").required("name"))
    }

    @Test
    fun `an attached empty value counts as missing`() {
        val failure = assertThrows(Failure.Usage::class.java) { parse("--name=") }

        assertEquals("error: --name needs a value", failure.message)
    }

    @Test
    fun `a detached option followed by another option counts as missing`() {
        assertEquals(
            "error: --name needs a value",
            assertThrows(Failure.Usage::class.java) { parse("--name", "--value", "1") }.message,
        )
    }

    @Test
    fun `an option with nothing after it counts as missing`() {
        assertEquals(
            "error: --value needs a value",
            assertThrows(Failure.Usage::class.java) { parse("--value") }.message,
        )
    }

    @Test
    fun `a bare double dash has an empty name`() {
        assertEquals("error: empty option name", assertThrows(Failure.Usage::class.java) { parse("--") }.message)
    }

    @Test
    fun `a positional argument is refused, because there are none`() {
        assertEquals(
            "error: unexpected argument 'readings.json'",
            assertThrows(Failure.Usage::class.java) { parse("readings.json") }.message,
        )
    }

    @Test
    fun `an option the command did not declare is refused by name`() {
        assertEquals(
            "error: unknown option --desc",
            assertThrows(Failure.Usage::class.java) { parse("--desc", "x") }.message,
        )
    }

    @Test
    fun `options are read by the names they were declared with`() {
        val options = parse("--name=one", "--value=2")

        assertEquals("one", options.required("name"))
        assertEquals("2", options.required("value"))
        assertEquals(null, options.optional("help"))
        val failure = assertThrows(Failure.Usage::class.java) { options.required("help") }
        assertEquals("error: --help is required", failure.message)
    }
}
