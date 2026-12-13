package io.github.luoyunze.labmeasurement.domain

import java.time.Instant
import kotlinx.serialization.Serializable

/**
 * The JSON the service speaks, shared with the client so both halves use one class per shape.
 *
 * Field names are copied from docs/api.md §5 and are not to be "improved": the client is written against
 * that file, and a renamed field is a bug that only shows up as an empty column in the CLI. Where the
 * domain type and the wire type differ is intentional — the wire carries ids as plain strings and stamps as
 * ISO-8601 text, the domain carries value classes and `Instant`.
 *
 * The request types accept nulls for required fields. That looks weak, but it is how the contract
 * distinguishes "missing" from "wrong": a missing `value` has to become a 400 with `field: "value"`, and a
 * non-null `Double` in the DTO would turn it into a deserialization failure with no field to report.
 */

@Serializable
data class ExperimentDto(
    val id: String,
    val name: String,
    val description: String? = null,
    @Serializable(with = InstantIso8601::class) val createdAt: Instant,
)

@Serializable
data class MeasurementDto(
    val id: String,
    val experimentId: String,
    val value: Double,
    val unit: MeasurementUnit,
    val sensorId: String? = null,
    val operator: String? = null,
    val tags: List<String> = emptyList(),
    @Serializable(with = InstantIso8601::class) val recordedAt: Instant,
)

@Serializable
data class CreateExperimentRequest(
    val name: String? = null,
    val description: String? = null,
)

@Serializable
data class CreateMeasurementRequest(
    val experimentId: String? = null,
    val value: Double? = null,
    val unit: String? = null,
    val sensorId: String? = null,
    val operator: String? = null,
    val tags: List<String> = emptyList(),
    @Serializable(with = MaybeInstantIso8601::class) val recordedAt: Instant? = null,
)

@Serializable
data class BatchRequest(
    val measurements: List<CreateMeasurementRequest> = emptyList(),
)

/** One rejected item of a batch. §5.4: present only for the items that failed, in input order. */
@Serializable
data class BatchResultDto(
    val index: Int,
    val status: Int,
    val error: String,
)

@Serializable
data class BatchResponse(
    val accepted: Int,
    val rejected: Int,
    val results: List<BatchResultDto> = emptyList(),
)

/**
 * The single error shape of §3. One class, so there is one producer of it and no endpoint invents its own
 * wording for the same mistake.
 */
@Serializable
data class ErrorResponse(
    val error: String,
    val message: String,
    val field: String? = null,
) {
    companion object {
        const val VALIDATION_FAILED = "validation_failed"
        const val NOT_FOUND = "not_found"
        const val INTERNAL_ERROR = "internal_error"

        fun validation(error: DomainError.Validation): ErrorResponse =
            ErrorResponse(VALIDATION_FAILED, error.message, error.field)

        fun notFound(error: DomainError.NotFound): ErrorResponse =
            ErrorResponse(NOT_FOUND, error.message)

        fun internal(message: String): ErrorResponse = ErrorResponse(INTERNAL_ERROR, message)
    }
}

/**
 * §5.6. Nullable statistics rather than zeros: the contract asks for `null` when there are no readings,
 * and `stdDev` of a single reading is genuinely zero, so the two cases must not look alike.
 */
@Serializable
data class StatsResponse(
    val experimentId: String,
    val count: Int,
    val min: Double? = null,
    val max: Double? = null,
    val mean: Double? = null,
    val stdDev: Double? = null,
)

/** §5.8. `status` is always `ok` when this is returned at all; it exists so the body is an object. */
@Serializable
data class HealthResponse(
    val status: String = "ok",
    val version: String,
)
