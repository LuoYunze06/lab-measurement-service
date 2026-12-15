package io.github.luoyunze.labmeasurement.cli

import java.io.PrintStream

/** One option a command accepts, with the text `--help` prints for it. */
data class OptionSpec(
    val name: String,
    val placeholder: String,
    val help: String,
    val required: Boolean = false,
)

/**
 * A command: its name, the one-line summary that goes in the command table, the options it accepts,
 * and what it does.
 *
 * The option list is not decoration. [allowed] is derived from it, so an option cannot be silently
 * accepted by the parser and then never read by the action — the parser rejects anything not declared
 * here, and `--help` prints exactly what is declared.
 *
 * The action takes the output stream rather than printing to `System.out` directly. That is what lets the
 * same code be driven from a test: the integration tests call [execute] with two captured streams and
 * compare the text, which is the only way to check a column layout without parsing a subprocess's console.
 */
class Command(
    val name: String,
    val summary: String,
    val options: List<OptionSpec>,
    val action: (Options, PrintStream) -> Outcome,
) {
    val allowed: Set<String> = options.map { it.name }.toSet() + HELP

    companion object {
        const val HELP = "help"
        const val BASE = "base"

        /** Every command that talks to the service accepts `--base`; `help` does not. */
        val BASE_OPTION = OptionSpec(BASE, "url", "service address, overrides \$LAB_BASE_URL", required = false)
        val HELP_OPTION = OptionSpec(HELP, "", "print the options of this command", required = false)
    }
}
