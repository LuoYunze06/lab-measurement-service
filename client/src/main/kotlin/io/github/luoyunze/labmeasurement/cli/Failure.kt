package io.github.luoyunze.labmeasurement.cli

/**
 * The two failures the client itself is responsible for.
 *
 * Both carry their own exit code and their own finished message, because the message is part of the
 * contract: §4 requires exactly one line, no stack trace, and the address that was actually tried.
 * [Main] prints the message and returns the code; nothing else in the program prints an error.
 */
sealed class Failure(message: String) : Exception(message) {

    abstract val outcome: Outcome

    /** The arguments were wrong. Nothing was sent anywhere. */
    class Usage(detail: String) : Failure("error: $detail") {
        override val outcome: Outcome = Outcome.UsageError
    }

    /** The service did not answer within the timeout, or answered something that was not `/health`. */
    class Unreachable(val address: String) : Failure("service unavailable at $address") {
        override val outcome: Outcome = Outcome.Unreachable
    }
}
