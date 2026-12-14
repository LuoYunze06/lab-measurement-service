package io.github.luoyunze.labmeasurement.domain

import java.time.Duration
import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The rules of docs/api.md §4, one test per sentence of the table.
 *
 * Each case asserts the field name as well as the message, because the contract requires `field` on every
 * 400: a validation that reports the right sentence about the wrong field is still a wrong answer.
 */
class MeasurementValidationTest {

    private val experiment = ExperimentId("3f9a1c2e-8b47-4d19-9a55-0c6b1f2d7e44")
    private val now: Instant = Instant.parse("2026-12-13T09:00:00Z")

    private fun create(
        value: Double = 12.5,
        unit: MeasurementUnit = MeasurementUnit.CELSIUS,
        sensorId: String? = null,
        operator: String? = null,
        tags: List<String> = emptyList(),
        recordedAt: Instant? = null,
    ): Outcome<DomainError, Measurement> = Measurement.create(
        experimentId = experiment,
        value = value,
        unit = unit,
        sensorId = sensorId,
        operator = operator,
        tags = tags,
        recordedAt = recordedAt,
        now = now,
    )

    private fun rejected(outcome: Outcome<DomainError, Measurement>, field: String, message: String) {
        val failure = outcome as? Outcome.Failure ?: error("expected a rejection, got $outcome")
        val error = failure.error as? DomainError.Validation
            ?: error("expected a validation error, got ${failure.error}")
        assertEquals(field, error.field)
        assertEquals(message, error.message)
    }

    @Test
    fun `value at the upper bound is accepted`() {
        assertTrue(create(value = Measurement.MAX_ABS_VALUE) is Outcome.Success)
    }

    @Test
    fun `value at the lower bound is accepted`() {
        assertTrue(create(value = -Measurement.MAX_ABS_VALUE) is Outcome.Success)
    }

    @Test
    fun `value above the range is rejected with the message from the contract`() {
        rejected(create(value = 1_200_000.0), "value", "value 1200000.0 is outside -1000000..1000000")
    }

    @Test
    fun `value below the range is rejected`() {
        rejected(create(value = -1_200_000.0), "value", "value -1200000.0 is outside -1000000..1000000")
    }

    @Test
    fun `NaN is rejected rather than stored`() {
        rejected(create(value = Double.NaN), "value", "value must be a finite number")
    }

    @Test
    fun `infinity is rejected rather than stored`() {
        rejected(create(value = Double.POSITIVE_INFINITY), "value", "value must be a finite number")
    }

    @Test
    fun `absent sensor and operator are allowed`() {
        assertTrue(create() is Outcome.Success)
    }

    @Test
    fun `sensor identifier of 64 characters is accepted`() {
        assertTrue(create(sensorId = "s".repeat(Measurement.MAX_IDENTITY_LENGTH)) is Outcome.Success)
    }

    @Test
    fun `sensor identifier of 65 characters is rejected`() {
        rejected(
            create(sensorId = "s".repeat(Measurement.MAX_IDENTITY_LENGTH + 1)),
            "sensorId",
            "sensorId must be 1-64 characters",
        )
    }

    @Test
    fun `empty sensor identifier is rejected`() {
        rejected(create(sensorId = ""), "sensorId", "sensorId must be 1-64 characters")
    }

    @Test
    fun `sensor identifier with surrounding whitespace is rejected`() {
        rejected(
            create(sensorId = " t1 "),
            "sensorId",
            "sensorId must not start or end with whitespace",
        )
    }

    @Test
    fun `operator longer than 64 characters is rejected`() {
        rejected(
            create(operator = "o".repeat(Measurement.MAX_IDENTITY_LENGTH + 1)),
            "operator",
            "operator must be 1-64 characters",
        )
    }

    @Test
    fun `ten tags are accepted and duplicates are collapsed`() {
        val ten = (1..Measurement.MAX_TAGS).map { "tag$it" } + "tag1"
        val outcome = create(tags = ten)
        val measurement = (outcome as Outcome.Success).value
        assertEquals(Measurement.MAX_TAGS, measurement.tags.size)
        assertEquals(ten.take(Measurement.MAX_TAGS), measurement.tags)
    }

    @Test
    fun `eleven distinct tags are rejected`() {
        rejected(
            create(tags = (1..Measurement.MAX_TAGS + 1).map { "tag$it" }),
            "tags",
            "tags must contain at most 10 entries",
        )
    }

    @Test
    fun `a tag of 33 characters is rejected`() {
        rejected(
            create(tags = listOf("t".repeat(Measurement.MAX_TAG_LENGTH + 1))),
            "tags",
            "each tag must be 1-32 characters",
        )
    }

    @Test
    fun `an empty tag is rejected`() {
        rejected(create(tags = listOf("")), "tags", "each tag must be 1-32 characters")
    }

    @Test
    fun `a reading stamped 23 hours ahead is accepted`() {
        assertTrue(create(recordedAt = now.plus(Duration.ofHours(23))) is Outcome.Success)
    }

    @Test
    fun `a reading stamped 25 hours ahead is rejected`() {
        rejected(
            create(recordedAt = now.plus(Duration.ofHours(25))),
            "recordedAt",
            "recordedAt must not be more than 24 hours in the future",
        )
    }

    @Test
    fun `an omitted timestamp is stamped with the given clock`() {
        val measurement = (create() as Outcome.Success).value
        assertEquals(now, measurement.recordedAt)
    }

    @Test
    fun `two readings never share an identifier`() {
        val first = (create() as Outcome.Success).value
        val second = (create() as Outcome.Success).value
        assertNotNull(first.id)
        assertTrue(first.id != second.id)
    }
}
