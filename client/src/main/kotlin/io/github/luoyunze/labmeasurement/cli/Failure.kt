package io.github.luoyunze.labmeasurement.cli

/**
 * The three failures the client itself is responsible for.
 *
 * All carry their own exit code and their own finished message, because the message is part of the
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

    /**
     * The service answered, and the answer was an error.
     *
     * The message is carried verbatim from §3's error object where there is one, so the person who typed
     * the command reads the service's own sentence — "value must be between -1000000 and 1000000" — and
     * not a summary of it written here. When there is no usable body, the caller passes
     * `service error <status>` and §7 requires the same `error: ` prefix a usage mistake gets, which is
     * why the prefix is added here rather than at each throw site.
     */
    class Rejected(detail: String) : Failure("error: $detail") {
        override val outcome: Outcome = Outcome.Rejected
    }
}
