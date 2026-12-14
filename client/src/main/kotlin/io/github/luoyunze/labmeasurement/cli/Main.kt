package io.github.luoyunze.labmeasurement.cli

import kotlin.system.exitProcess

/**
 * The whole of the client's control flow, in one file on purpose.
 *
 * `docs/cli.md` §3 says the exit code decision is made in one place, never in scattered `exit` calls.
 * This is that place: [execute] returns the code, [main] exits with it, and no command can short-circuit
 * the process behind the dispatcher's back. Building the command table beside the dispatcher also keeps
 * `help` honest — it is printed from the same list that routes the calls.
 *
 * Day 2 scope: the parser, `help`, and `health`. The eight data commands are registered with their real
 * options so that `--help` and argument errors already behave, but their actions refuse to run until the
 * transport lands on Day 4. A stub that exits 1 is honest; a stub that pretends to succeed would hide a
 * missing feature behind a green exit code.
 */
fun main(args: Array<String>) {
    exitProcess(execute(args.toList()))
}

internal fun execute(tokens: List<String>): Int {
    if (tokens.isEmpty()) {
        print(Usage.overview(COMMANDS))
        return Outcome.UsageError.code
    }
    val command = COMMANDS.firstOrNull { it.name == tokens[0] } ?: run {
        System.err.println("error: unknown command ${tokens[0]}")
        System.err.println("run \"client help\" for the list of commands")
        return Outcome.UsageError.code
    }
    if (HELP_FLAG in tokens.drop(1)) {
        print(Usage.detailed(command))
        return Outcome.Success.code
    }
    return try {
        command.action(Options.parse(tokens.drop(1), command.allowed)).code
    } catch (failure: Failure) {
        System.err.println(failure.message)
        failure.outcome.code
    }
}

private const val HELP_FLAG = "--help"

private val NAME = OptionSpec("name", "text", "experiment name, 1-120 characters", required = true)
private val DESC = OptionSpec("desc", "text", "free text, up to 500 characters")
private val EXPERIMENT = OptionSpec("experiment", "uuid", "experiment the reading belongs to")
private val VALUE = OptionSpec("value", "decimal", "the reading, -1000000 to 1000000")
private val UNIT = OptionSpec("unit", "unit", "CELSIUS, PASCAL, VOLT or COUNT")
private val SENSOR = OptionSpec("sensor", "text", "sensor identifier, 1-64 characters")
private val OPERATOR = OptionSpec("operator", "text", "who took the reading, 1-64 characters")
private val TAGS = OptionSpec("tags", "a,b,c", "comma separated, at most 10 tags")
private val AT = OptionSpec("at", "timestamp", "ISO-8601 instant; the service stamps it when omitted")
private val FILE = OptionSpec("file", "path", "JSON file holding the readings to record", required = true)
private val FROM = OptionSpec("from", "timestamp", "inclusive lower bound on recordedAt")
private val TO = OptionSpec("to", "timestamp", "exclusive upper bound on recordedAt")
private val TAG = OptionSpec("tag", "text", "restrict to readings carrying this tag")
private val LIMIT = OptionSpec("limit", "n", "1-1000, default 100")
private val ID = OptionSpec("id", "uuid", "reading to delete", required = true)

private val EXPERIMENT_REQUIRED = EXPERIMENT.copy(required = true)
private val VALUE_REQUIRED = VALUE.copy(required = true)
private val UNIT_REQUIRED = UNIT.copy(required = true)

private fun notYetImplemented(name: String): (Options) -> Outcome = {
    throw Failure.Usage("$name is not implemented yet; it arrives on Day 4")
}

private val COMMANDS: List<Command> = listOf(
    Command(
        "new-experiment",
        "create an experiment, print its id",
        listOf(NAME, DESC, Command.BASE_OPTION),
        notYetImplemented("new-experiment"),
    ),
    Command(
        "experiments",
        "list experiments",
        listOf(Command.BASE_OPTION),
        notYetImplemented("experiments"),
    ),
    Command(
        "record",
        "record one measurement",
        listOf(EXPERIMENT_REQUIRED, VALUE_REQUIRED, UNIT_REQUIRED, SENSOR, OPERATOR, TAGS, AT, Command.BASE_OPTION),
        notYetImplemented("record"),
    ),
    Command(
        "batch",
        "record many measurements from a JSON file",
        listOf(FILE, Command.BASE_OPTION),
        notYetImplemented("batch"),
    ),
    Command(
        "list",
        "query measurements",
        listOf(EXPERIMENT, FROM, TO, TAG, LIMIT, Command.BASE_OPTION),
        notYetImplemented("list"),
    ),
    Command(
        "stats",
        "show the aggregate for one experiment",
        listOf(EXPERIMENT_REQUIRED, Command.BASE_OPTION),
        notYetImplemented("stats"),
    ),
    Command(
        "remove",
        "delete one measurement",
        listOf(ID, Command.BASE_OPTION),
        notYetImplemented("remove"),
    ),
    Command(
        "health",
        "check that the service is up",
        listOf(Command.BASE_OPTION),
    ) { options ->
        println("ok ${HealthCheck(HealthCheck.address(options)).version()}")
        Outcome.Success
    },
    Command(
        "help",
        "print this text",
        listOf(Command.HELP_OPTION),
    ) {
        printOverview()
        Outcome.Success
    },
)

/** Reads the table lazily so the `help` entry inside it does not refer to itself while being built. */
private fun printOverview() {
    print(Usage.overview(COMMANDS))
}
