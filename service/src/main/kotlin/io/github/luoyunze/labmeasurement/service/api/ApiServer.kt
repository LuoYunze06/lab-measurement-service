package io.github.luoyunze.labmeasurement.service.api

import io.github.luoyunze.labmeasurement.domain.ApiJson
import io.github.luoyunze.labmeasurement.domain.BatchRequest
import io.github.luoyunze.labmeasurement.domain.BatchResponse
import io.github.luoyunze.labmeasurement.domain.BatchResultDto
import io.github.luoyunze.labmeasurement.domain.CreateExperimentRequest
import io.github.luoyunze.labmeasurement.domain.CreateMeasurementRequest
import io.github.luoyunze.labmeasurement.domain.DomainError
import io.github.luoyunze.labmeasurement.domain.ErrorResponse
import io.github.luoyunze.labmeasurement.domain.Experiment
import io.github.luoyunze.labmeasurement.domain.ExperimentDto
import io.github.luoyunze.labmeasurement.domain.ExperimentId
import io.github.luoyunze.labmeasurement.domain.HealthResponse
import io.github.luoyunze.labmeasurement.domain.Measurement
import io.github.luoyunze.labmeasurement.domain.MeasurementDto
import io.github.luoyunze.labmeasurement.domain.MeasurementId
import io.github.luoyunze.labmeasurement.domain.Outcome
import io.github.luoyunze.labmeasurement.domain.StatsResponse
import io.github.luoyunze.labmeasurement.service.db.Database
import io.github.luoyunze.labmeasurement.service.repository.ExperimentRepository
import io.github.luoyunze.labmeasurement.service.repository.MeasurementRepository
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.JsonConvertException
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.SerializationException

/**
 * The eight endpoints of docs/api.md §2, and the wiring that makes their failures look alike.
 *
 * Three things are settled once here rather than per route:
 *
 * - **One JSON.** `ApiJson`, the same instance the client writes requests with. A second `Json { }` in this
 *   module would be a second opinion about `explicitNulls`, and the two would disagree on the one response
 *   where it matters (`count: 0`, §5.6).
 * - **One error shape.** Every refusal leaves through [RequestProblem] and is written by [failure], so a 400
 *   from `/measurements` and a 400 from `/experiments` are the same object with different words.
 * - **One clock read per request.** `Instant.now()` is taken at the top of each write and passed down, so
 *   the `24 hours in the future` rule and the default `recordedAt` compare against the same instant. Two
 *   reads a millisecond apart are harmless today and impossible to reason about in a test tomorrow.
 */
class ApiServer(private val database: Database) {

    private val experiments = ExperimentRepository(database)
    private val measurements = MeasurementRepository(database)

    fun install(app: Application) {
        app.install(ContentNegotiation) { json(ApiJson) }
        app.install(StatusPages) {
            exception<Throwable> { call, cause -> call.failure(cause) }
        }

        app.routing {
            route("/experiments") {
                post { createExperiment(call) }
                get { call.respond(experiments.findAll().map(Experiment::toDto)) }
            }
            get("/experiments/{id}/stats") { statistics(call) }

            route("/measurements") {
                post { recordOne(call) }
                post("/batch") { recordBatch(call) }
                get { listMeasurements(call) }
                delete("/{id}") { deleteMeasurement(call) }
            }

            get("/health") { call.respond(HealthResponse(version = SERVICE_VERSION)) }

            // §3 says every failure returns that object, and Ktor's own 404 has an empty body. A reviewer
            // asked whether the sentence means the eight endpoints or the whole server; this answers "the
            // whole server", because a client parsing one error shape should not need a second branch for a
            // typo in a path. Registered last: the routing tree prefers the specific routes above it.
            route("{...}") {
                handle {
                    throw RequestProblem.notFound("no endpoint ${call.request.httpMethod.value} ${call.request.path()}")
                }
            }
        }
    }

    /** §5.1. `201` with the stored experiment. */
    private suspend fun createExperiment(call: ApplicationCall) {
        val request = call.receive<CreateExperimentRequest>()
        val experiment = when (val outcome = Experiment.create(request.name, request.description)) {
            is Outcome.Success -> outcome.value
            is Outcome.Failure -> throw RequestProblem.of(outcome.error)
        }
        experiments.insert(experiment)
        call.respond(HttpStatusCode.Created, experiment.toDto())
    }

    /** §5.3. `201` with the stored reading; an unknown experiment is a 404, not a 400 (§3). */
    private suspend fun recordOne(call: ApplicationCall) {
        val request = call.receive<CreateMeasurementRequest>()
        val reading = when (val outcome = request.toMeasurement(experimentExists = { experiments.contains(it) })) {
            is Outcome.Success -> outcome.value
            is Outcome.Failure -> throw RequestProblem.of(outcome.error)
        }
        measurements.insert(reading)
        call.respond(HttpStatusCode.Created, reading.toDto())
    }

    /**
     * §5.4. A batch is a `200` whatever happens inside it, except when nothing could be accepted.
     *
     * The accepted readings go in through one transaction (§5.4's "the valid ones are stored"), and the
     * rejected ones come back in input order with their index — not their id, because a rejected reading
     * never got one.
     *
     * The experiment lookup is memoised per request: a batch names one or two experiments a thousand times,
     * and asking the database a thousand times is the difference this PR's review was about.
     */
    private suspend fun recordBatch(call: ApplicationCall) {
        val request = call.receive<BatchRequest>()
        if (request.measurements.size !in 1..MAX_BATCH) {
            throw RequestProblem.validation(
                "measurements",
                "measurements must contain 1-$MAX_BATCH readings",
            )
        }

        val now = java.time.Instant.now()
        val known = mutableMapOf<String, Boolean>()
        val experimentExists: (String) -> Boolean = { id -> known.getOrPut(id) { experiments.contains(id) } }

        val accepted = mutableListOf<Measurement>()
        val rejected = mutableListOf<BatchResultDto>()

        request.measurements.forEachIndexed { index, item ->
            when (val outcome = item.toMeasurement(experimentExists, now)) {
                is Outcome.Success -> accepted += outcome.value
                is Outcome.Failure -> rejected += BatchResultDto(
                    index = index,
                    status = statusOf(outcome.error).value,
                    error = outcome.error.message,
                )
            }
        }

        measurements.insertAll(accepted)
        call.respond(
            BatchResponse(accepted = accepted.size, rejected = rejected.size, results = rejected),
        )
    }

    /**
     * §5.5. Five optional filters, any combination.
     *
     * An `experimentId` that is not a UUID cannot match anything, so it answers `[]` rather than a 404: the
     * parameter restricts a list, and the contract does not make filtering by an unknown experiment an
     * error. A 404 here would also be inconsistent with the same parameter on a well-formed id that happens
     * to be unknown, which necessarily answers `[]`.
     */
    private suspend fun listMeasurements(call: ApplicationCall) {
        val from = call.parameters["from"]?.let { call.instantParameter("from", it) }
        val to = call.parameters["to"]?.let { call.instantParameter("to", it) }
        if (from != null && to != null && !from.isBefore(to)) {
            throw RequestProblem.validation("from", "from must be earlier than to")
        }

        val tag = call.parameters["tag"]?.takeIf { it.isNotBlank() }
        val limit = call.limitParameter()
        val experimentFilter = call.parameters["experimentId"]

        val experimentId = if (experimentFilter == null) {
            null
        } else {
            val parsed = parseUuid(experimentFilter)
                ?: return call.respond(emptyList<MeasurementDto>())
            ExperimentId(parsed.toString())
        }

        val readings = measurements.query(
            experimentId = experimentId,
            from = from,
            to = to,
            tag = tag,
            limit = limit,
        )
        call.respond(readings.map(Measurement::toDto))
    }

    /** §5.6. The whole experiment, no window: the window belongs to `/measurements`. */
    private suspend fun statistics(call: ApplicationCall) {
        val rawId = call.parameters["id"] ?: throw RequestProblem.notFound("no experiment")
        val experimentId = canonicalExperimentId(rawId) ?: throw RequestProblem.notFound("no experiment $rawId")

        val stats = measurements.stats(experimentId)
        call.respond(
            StatsResponse(
                experimentId = experimentId.value,
                count = stats.count,
                min = stats.min,
                max = stats.max,
                mean = stats.mean,
                stdDev = stats.stdDev,
            ),
        )
    }

    /**
     * §5.7. `204`, or a 404 that survives being called twice.
     *
     * The repository reports whether a row was actually deleted, which is the only honest way to tell "the
     * caller deleted it" from "it was never there" — a `DELETE` that answers 204 unconditionally is a
     * client bug that stays hidden until someone counts rows.
     *
     * The id is parsed before it reaches the statement. The column is `UUID`, so H2 would try to coerce
     * `/measurements/nope` and throw — a 500 for a URL that is merely wrong, which is the one thing §3
     * reserves for faults the caller cannot fix.
     */
    private suspend fun deleteMeasurement(call: ApplicationCall) {
        val rawId = call.parameters["id"] ?: throw RequestProblem.notFound("no measurement")
        val parsedId = parseUuid(rawId) ?: throw RequestProblem.notFound("no measurement $rawId")
        if (measurements.delete(MeasurementId(parsedId.toString()))) {
            call.respond(HttpStatusCode.NoContent)
        } else {
            throw RequestProblem.notFound("no measurement $rawId")
        }
    }

    /** The id as the repository will store it, or null when nothing is stored under that name. */
    private fun canonicalExperimentId(rawId: String): ExperimentId? {
        val parsed = parseUuid(rawId) ?: return null
        val canonical = ExperimentId(parsed.toString())
        return if (experiments.exists(canonical)) canonical else null
    }

    /**
     * The single place a failure becomes JSON.
     *
     * A body that does not parse is a 400, not a 500 (§1), and Ktor reports it in one of three shapes
     * depending on how far the conversion got — hence the walk down the cause chain rather than one `is`
     * check. Everything else is a fault the caller cannot fix: it is logged with the stack trace and
     * answered with a message that names no internals, because §3 says so and because an H2 error message on
     * the wire is a description of our schema.
     */
    private suspend fun ApplicationCall.failure(cause: Throwable) {
        when {
            cause is RequestProblem -> respond(cause.status, cause.body)

            cause.isUnreadableBody() -> respond(
                HttpStatusCode.BadRequest,
                ErrorResponse(
                    ErrorResponse.VALIDATION_FAILED,
                    "request body is not readable JSON; see docs/api.md §5 for the expected shape",
                ),
            )

            else -> {
                application.log.error("unhandled failure on $request", cause)
                respond(
                    HttpStatusCode.InternalServerError,
                    ErrorResponse.internal("the service could not complete the request"),
                )
            }
        }
    }

    private companion object {

        /**
         * §5.8's `version`. Kept beside the routes it describes; Day 6 changes it in the same commit as the
         * release tag, because a version in two files is a version that will disagree with itself.
         */
        const val SERVICE_VERSION: String = "1.0.0"

        /** `-1000000`-style refusals are 400; a missing reference is 404. */
        fun statusOf(error: DomainError): HttpStatusCode = when (error) {
            is DomainError.Validation -> HttpStatusCode.BadRequest
            is DomainError.NotFound -> HttpStatusCode.NotFound
        }

        /** Walks the chain: Ktor wraps the converter's exception, and the wrapper is not the informative part. */
        fun Throwable.isUnreadableBody(): Boolean {
            var cursor: Throwable? = this
            while (cursor != null) {
                if (cursor is BadRequestException || cursor is SerializationException) return true
                if (cursor is JsonConvertException) return true
                cursor = cursor.cause
            }
            return false
        }
    }
}
