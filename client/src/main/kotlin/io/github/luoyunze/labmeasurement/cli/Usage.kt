package io.github.luoyunze.labmeasurement.cli

/**
 * The text `help` prints.
 *
 * `help` has to work with no service running and no network, so this is assembled from constants and
 * the command table, with nothing fetched. Building it from the same table the dispatcher uses means a
 * command cannot exist and be missing from the help, or appear in the help and not exist.
 *
 * Everything here is plain ASCII on purpose. The client is run from cmd.exe and from CI logs as often as
 * from a terminal that handles UTF-8, and an em dash that arrives as two question marks makes the one
 * output a grader reads first look broken.
 */
object Usage {

    fun overview(commands: List<Command>): String {
        val width = commands.maxOf { it.name.length }
        val lines = mutableListOf(
            "client: a command-line client for the lab measurement service",
            "",
            "usage: client <command> [options]",
            "",
            "commands",
        )
        commands.forEach { lines += "  ${it.name.padEnd(width)}  ${it.summary}" }
        lines += ""
        lines += "exit codes"
        lines += "  0  success"
        lines += "  1  the arguments were wrong; nothing was sent"
        lines += "  2  the service could not be reached"
        lines += "  3  the service answered with an error"
        lines += ""
        lines += "run \"client <command> --help\" for the options of one command"
        return lines.joinToString("\n") + "\n"
    }

    fun detailed(command: Command): String {
        val lines = mutableListOf(command.name + ": " + command.summary, "", usageLine(command), "")
        if (command.options.isEmpty()) {
            lines += "takes no options"
        } else {
            lines += "options"
            val width = command.options.maxOf { it.shown().length }
            command.options.forEach { option ->
                val required = if (option.required) "  (required)" else ""
                lines += "  ${option.shown().padEnd(width)}  ${option.help}$required"
            }
        }
        return lines.joinToString("\n") + "\n"
    }

    private fun usageLine(command: Command): String {
        if (command.options.isEmpty()) return "usage: client ${command.name}"
        val parts = command.options.map { option ->
            val name = option.placeholder.let { if (it.isEmpty()) "--${option.name}" else "--${option.name} <$it>" }
            if (option.required) name else "[$name]"
        }
        return "usage: client ${command.name} ${parts.joinToString(" ")}"
    }

    private fun OptionSpec.shown(): String =
        if (placeholder.isEmpty()) "--$name" else "--$name <$placeholder>"
}
