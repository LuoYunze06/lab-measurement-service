package io.github.luoyunze.labmeasurement.service.api

import io.github.luoyunze.labmeasurement.domain.DomainError
import io.github.luoyunze.labmeasurement.domain.ErrorResponse
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import java.time.Instant
import java.time.format.DateTimeParseException

/**
 * A refusal that already knows what it looks like over the wire.
 *
 * Thrown from a route and answered in one place (StatusPages), so every endpoint produces §3's object from
 * the same lines of code. The alternative — each handler calling `call.respond(400, …)` and working out the
 * shape itself — is how one endpoint ends up with `field: ""` and another with no `field` at all.
 *
 * This is not a domain error. The domain says *what* is wrong (`DomainError`); this says *how to say it*
 * (status and body), and keeping the two apart is what lets the domain stay free of HTTP.
 */
internal class RequestProblem(
    val status: HttpStatusCode,
    val body: ErrorResponse,
) : Exception(body.message) {

    companion object {

        /** §4: a rule the caller can fix. Always carries the field, because §3 requires it here. */
        fun validation(field: String, message: String): RequestProblem = RequestProblem(
            HttpStatusCode.BadRequest,
            ErrorResponse(ErrorResponse.VALIDATION_FAILED, message, field),
        )

        /** §5.3, §5.6, §5.7: well-formed body, missing reference. */
        fun notFound(message: String): RequestProblem = RequestProblem(
            HttpStatusCode.NotFound,
            ErrorResponse(ErrorResponse.NOT_FOUND, message),
        )

        fun of(error: DomainError): RequestProblem = when (error) {
            is DomainError.Validation -> validation(error.field, error.message)
            is DomainError.NotFound -> notFound(error.message)
        }
    }
}

/**
 * `from` and `to`, parsed or refused.
 *
 * `Instant.parse` accepts what §1 promises (an explicit offset or `Z`) and rejects the rest, so a client
 * sending `2026-12-13` — a date, not an instant — gets a 400 naming the parameter instead of a query that
 * silently means midnight in whatever zone the JVM happens to use.
 */
internal fun ApplicationCall.instantParameter(name: String, value: String): Instant =
    try {
        Instant.parse(value)
    } catch (failure: DateTimeParseException) {
        throw RequestProblem.validation(
            name,
            "$name must be an ISO-8601 instant, for example 2026-12-13T09:15:00Z",
        )
    }

/**
 * `limit`, or 100.
 *
 * §4 allows 1–1000 and §5.5 says the default is 100. A `limit` of 0 is refused rather than treated as
 * "no limit": the contract has no way to ask for everything, and a caller who typed 0 meant something the
 * service cannot give them.
 */
internal fun ApplicationCall.limitParameter(): Int {
    val raw = parameters["limit"] ?: return JsonParameters.DEFAULT_LIMIT
    val limit = raw.toIntOrNull() ?: throw RequestProblem.validation(
        "limit",
        "limit must be an integer between 1 and ${JsonParameters.MAX_LIMIT}",
    )
    if (limit !in 1..JsonParameters.MAX_LIMIT) {
        throw RequestProblem.validation("limit", "limit must be between 1 and ${JsonParameters.MAX_LIMIT}")
    }
    return limit
}

/** The bounds §4 and §5.5 state, in one place so a message and a check cannot drift apart. */
internal object JsonParameters {
    const val DEFAULT_LIMIT: Int = 100
    const val MAX_LIMIT: Int = 1_000
}
