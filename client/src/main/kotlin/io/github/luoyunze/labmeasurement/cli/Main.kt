package io.github.luoyunze.labmeasurement.cli

import java.io.PrintStream
import kotlin.system.exitProcess

/**
 * The whole of the client's control flow, in one file on purpose.
 *
 * `docs/cli.md` §3 says the exit code decision is made in one place, never in scattered `exit` calls. This is
 * that place: [execute] returns the code, [main] exits with it, and no command can short-circuit the process
 * behind the dispatcher's back. Building the command table beside the dispatcher also keeps `help` honest -
 * it is printed from the same list that routes the calls.
 *
 * Day 4 moved the eight data commands from "refuses to run" to their real actions, which live in [Actions].
 * The dispatcher itself did not change: the stub and the real command have the same shape, so the day the
 * transport arrived nothing here had to be rethought.
 */
fun main(args: Array<String>) {
    exitProcess(execute(args.toList(), System.out, System.err))
}

/**
 * Runs one invocation and returns the exit code §3 promises.
 *
 * The two streams are parameters, not globals, so a test can capture both without redirecting the process's
 * real output. Every write in the program goes through one of them.
 */
fun execute(tokens: List<String>, out: PrintStream, err: PrintStream): Int {
    if (tokens.isEmpty()) {
        out.print(Usage.overview(COMMANDS))
        return Outcome.UsageError.code
    }
    val command = COMMANDS.firstOrNull { it.name == tokens[0] } ?: run {
        err.println("error: unknown command ${tokens[0]}")
        err.println("run \"client help\" for the list of commands")
        return Outcome.UsageError.code
    }
    if (HELP_FLAG in tokens.drop(1)) {
        out.print(Usage.detailed(command))
        return Outcome.Success.code
    }
    return try {
        command.action(Options.parse(tokens.drop(1), command.allowed), out).code
    } catch (failure: Failure) {
        err.println(failure.message)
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

private val COMMANDS: List<Command> = listOf(
    Command(
        "new-experiment",
        "create an experiment, print its id",
        listOf(NAME, DESC, Command.BASE_OPTION),
        Actions::newExperiment,
    ),
    Command(
        "experiments",
        "list experiments",
        listOf(Command.BASE_OPTION),
        Actions::experiments,
    ),
    Command(
        "record",
        "record one measurement",
        listOf(EXPERIMENT_REQUIRED, VALUE_REQUIRED, UNIT_REQUIRED, SENSOR, OPERATOR, TAGS, AT, Command.BASE_OPTION),
        Actions::record,
    ),
    Command(
        "batch",
        "record many measurements from a JSON file",
        listOf(FILE, Command.BASE_OPTION),
        Actions::batch,
    ),
    Command(
        "list",
        "query measurements",
        listOf(EXPERIMENT, FROM, TO, TAG, LIMIT, Command.BASE_OPTION),
        Actions::list,
    ),
    Command(
        "stats",
        "show the aggregate for one experiment",
        listOf(EXPERIMENT_REQUIRED, Command.BASE_OPTION),
        Actions::stats,
    ),
    Command(
        "remove",
        "delete one measurement",
        listOf(ID, Command.BASE_OPTION),
        Actions::remove,
    ),
    Command(
        "health",
        "check that the service is up",
        listOf(Command.BASE_OPTION),
        Actions::health,
    ),
    Command(
        "help",
        "print this text",
        listOf(Command.HELP_OPTION),
    ) { _, out ->
        printOverview(out)
        Outcome.Success
    },
)

/**
 * Reads the table lazily so the `help` entry inside it does not refer to itself while being built.
 *
 * Taking [out] rather than printing to `System.out` keeps the one rule that the dispatcher owns the streams:
 * nothing in the program writes to a global.
 */
private fun printOverview(out: PrintStream) {
    out.print(Usage.overview(COMMANDS))
}
