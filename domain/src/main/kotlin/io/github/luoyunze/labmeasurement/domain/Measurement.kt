package io.github.luoyunze.labmeasurement.domain

import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * One reading. Immutable, and only constructible through [create].
 *
 * The constructor is not private, because copy() and the repositories need to rebuild a stored row, but
 * every write path goes through [create]: that is where docs/api.md §4 is enforced. Validation never
 * throws and never lives in an `init` block — a rejected reading is an answer to give the caller, not an
 * exception to unwind, and an `init` check would let the second (unvalidated) constructor path exist.
 */
data class Measurement(
    val id: MeasurementId,
    val experimentId: ExperimentId,
    val recordedAt: Instant,
    val value: Double,
    val unit: MeasurementUnit,
    val sensorId: String?,
    val tags: List<String>,
    val operator: String?,
) {

    fun toDto(): MeasurementDto = MeasurementDto(
        id = id.value,
        experimentId = experimentId.value,
        value = value,
        unit = unit,
        sensorId = sensorId,
        operator = operator,
        tags = tags,
        recordedAt = recordedAt,
    )

    companion object {

        /** docs/api.md §4: `-1000000 ≤ value ≤ 1000000`. */
        const val MAX_ABS_VALUE: Double = 1_000_000.0

        /** §4: at most ten tags per reading. */
        const val MAX_TAGS: Int = 10

        /** §4: each tag is 1–32 characters. */
        const val MAX_TAG_LENGTH: Int = 32

        /** §4: `sensorId` and `operator` are 1–64 characters. */
        const val MAX_IDENTITY_LENGTH: Int = 64

        /**
         * §4: a timestamp more than 24 hours ahead is rejected. `Duration`, not a magic number of hours
         * buried in a comparison, because the sentence in the contract is about a day, not about 86 400.
         */
        val MAX_FUTURE: Duration = Duration.ofHours(24)

        /**
         * The only way to build a valid reading.
         *
         * Field order follows the order the contract lists the rules, so the first error a caller sees is
         * the first mistake in the document they were reading. [now] is a parameter rather than a call to
         * `Instant.now()` inside, so a test can put the clock where the rule is interesting.
         */
        fun create(
            experimentId: ExperimentId,
            value: Double,
            unit: MeasurementUnit,
            sensorId: String? = null,
            operator: String? = null,
            tags: List<String> = emptyList(),
            recordedAt: Instant? = null,
            now: Instant = Instant.now(),
        ): Outcome<DomainError, Measurement> {
            // §4 says duplicates are collapsed rather than rejected, and `distinct()` keeps the order of first
            // appearance, so `run1,batch2,run1` becomes `run1,batch2` and the client's echo still matches.
            val collapsed = tags.distinct()
            val stamp = recordedAt ?: now

            // One chain rather than five early returns: the first rule the caller broke is the one worth
            // naming, and `?:` says "the first problem, if any" without five statements whose order a later
            // edit could quietly change.
            val problem = valueProblem(value)
                ?: sensorProblem(sensorId)
                ?: operatorProblem(operator)
                ?: tagProblem(collapsed)
                ?: timeProblem(stamp, now)
            if (problem != null) {
                return Outcome.Failure(problem)
            }

            return Outcome.Success(
                Measurement(
                    id = MeasurementId(UUID.randomUUID().toString()),
                    experimentId = experimentId,
                    recordedAt = stamp,
                    value = value,
                    unit = unit,
                    sensorId = sensorId,
                    tags = collapsed,
                    operator = operator,
                ),
            )
        }

        private fun valueProblem(value: Double): DomainError? = when {
            !value.isFinite() -> DomainError.Validation("value", "value must be a finite number")
            value < -MAX_ABS_VALUE || value > MAX_ABS_VALUE ->
                DomainError.Validation("value", "value $value is outside -1000000..1000000")
            else -> null
        }

        private fun sensorProblem(sensorId: String?): DomainError? {
            if (sensorId == null) return null
            if (sensorId != sensorId.trim()) {
                return DomainError.Validation("sensorId", "sensorId must not start or end with whitespace")
            }
            return lengthProblem("sensorId", sensorId)
        }

        private fun operatorProblem(operator: String?): DomainError? {
            if (operator == null) return null
            return lengthProblem("operator", operator)
        }

        private fun tagProblem(tags: List<String>): DomainError? = when {
            tags.size > MAX_TAGS ->
                DomainError.Validation("tags", "tags must contain at most $MAX_TAGS entries")
            tags.any { it.isEmpty() || it.length > MAX_TAG_LENGTH } ->
                DomainError.Validation("tags", "each tag must be 1-$MAX_TAG_LENGTH characters")
            else -> null
        }

        private fun timeProblem(recordedAt: Instant, now: Instant): DomainError? =
            if (recordedAt.isAfter(now.plus(MAX_FUTURE))) {
                DomainError.Validation(
                    "recordedAt",
                    "recordedAt must not be more than ${MAX_FUTURE.toHours()} hours in the future",
                )
            } else {
                null
            }

        private fun lengthProblem(field: String, text: String): DomainError? =
            if (text.isEmpty() || text.length > MAX_IDENTITY_LENGTH) {
                DomainError.Validation(field, "$field must be 1-$MAX_IDENTITY_LENGTH characters")
            } else {
                null
            }
    }
}
