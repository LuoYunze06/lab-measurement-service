package io.github.luoyunze.labmeasurement.service.api

import io.github.luoyunze.labmeasurement.domain.CreateMeasurementRequest
import io.github.luoyunze.labmeasurement.domain.DomainError
import io.github.luoyunze.labmeasurement.domain.ExperimentId
import io.github.luoyunze.labmeasurement.domain.Measurement
import io.github.luoyunze.labmeasurement.domain.MeasurementUnit
import io.github.luoyunze.labmeasurement.domain.Outcome
import io.github.luoyunze.labmeasurement.service.repository.ExperimentRepository
import java.time.Instant
import java.util.UUID

/** §5.4: one request carries 1–1000 readings. Both ends of that range are refusals, not clamps. */
internal const val MAX_BATCH: Int = 1_000

/**
 * A request body turned into a reading that is allowed to be stored, or the reason it is not.
 *
 * The order of the checks is the order §5.3 lists the fields, with one deliberate exception: the existence
 * of the experiment is checked **after** the reading itself validates. A caller who sent an unknown
 * experiment *and* `value: 2000000` made two mistakes; naming the value first is the more useful answer,
 * and it is also the one a test can produce without setting up an experiment at all.
 *
 * Existence arrives as a predicate rather than as the repository, and that is a review finding. Taking the
 * repository meant one `withConnection` per reading — a thousand-item batch opened a thousand connections to
 * ask the same question about the same experiment. A predicate lets the caller answer it once per distinct
 * id, which is what [io.github.luoyunze.labmeasurement.service.api.ApiServer] now does.
 *
 * Shared by `POST /measurements` and by each item of a batch on purpose: a single reading and an item of a
 * batch are the same request, and if two functions validated them they would disagree within a week — §5.4's
 * whole point is that a batch is the single write, repeated.
 */
internal fun CreateMeasurementRequest.toMeasurement(
    experimentExists: (String) -> Boolean,
    now: Instant = Instant.now(),
): Outcome<DomainError, Measurement> {
    val reading = value ?: return Outcome.Failure(DomainError.Validation("value", "value is required"))

    val parsedUnit = when (val unitOutcome = MeasurementUnit.parse(unit)) {
        is Outcome.Success -> unitOutcome.value
        is Outcome.Failure -> return unitOutcome
    }

    val experimentRef = experimentId
        ?: return Outcome.Failure(DomainError.Validation("experimentId", "experimentId is required"))

    val created = Measurement.create(
        experimentId = ExperimentId(experimentRef),
        value = reading,
        unit = parsedUnit,
        sensorId = sensorId,
        operator = operator,
        tags = tags,
        recordedAt = recordedAt,
        now = now,
    )

    return when (created) {
        is Outcome.Failure -> created
        is Outcome.Success ->
            if (experimentExists(experimentRef)) {
                created
            } else {
                Outcome.Failure(DomainError.NotFound("no experiment $experimentRef"))
            }
    }
}

/**
 * Does this raw string name a stored experiment?
 *
 * The id arrives as text and the domain type will not refuse it (§1: the service generates ids, the caller
 * only echoes them), so a malformed id has to become a `404` like any other unknown one. Without this the
 * `UUID.fromString` inside the repository would throw, and a typo in a URL would be answered with a 500 —
 * the one status §3 reserves for faults the caller cannot fix.
 */
internal fun ExperimentRepository.contains(rawId: String): Boolean {
    val parsed = parseUuid(rawId) ?: return false
    return exists(ExperimentId(parsed.toString()))
}

/**
 * Lenient on purpose: `UUID.fromString` pads short segments (`1-1-1-1-1` becomes a real UUID), which is
 * fine here because the result is only used to look a row up. A padded id matches nothing and answers 404,
 * exactly like any other id that was never stored.
 */
internal fun parseUuid(raw: String): UUID? =
    try {
        UUID.fromString(raw)
    } catch (expected: IllegalArgumentException) {
        null
    }
