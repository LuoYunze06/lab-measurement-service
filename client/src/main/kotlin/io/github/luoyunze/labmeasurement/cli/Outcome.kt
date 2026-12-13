package io.github.luoyunze.labmeasurement.cli

/**
 * The four ways a run can end, as promised to callers in `docs/cli.md` §3.
 *
 * A pipeline needs to tell "I typed it wrong" from "the service is down" from "the service said no",
 * so there are three non-zero codes rather than one. Keeping them in an enum rather than in scattered
 * `exitProcess` calls is what stops the four cases from drifting apart as commands get added.
 */
enum class Outcome(val code: Int) {
    Success(0),
    UsageError(1),
    Unreachable(2),
    Rejected(3),
}
