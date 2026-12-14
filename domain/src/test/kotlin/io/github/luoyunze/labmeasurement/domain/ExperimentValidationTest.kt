package io.github.luoyunze.labmeasurement.domain

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The two experiment rules in §4, plus the whitespace case the contract implies by "1–120 characters". */
class ExperimentValidationTest {

    private val now: Instant = Instant.parse("2026-12-13T09:00:00Z")

    private fun rejected(outcome: Outcome<DomainError, Experiment>, field: String, message: String) {
        val failure = outcome as? Outcome.Failure ?: error("expected a rejection, got $outcome")
        val error = failure.error as? DomainError.Validation
            ?: error("expected a validation error, got ${failure.error}")
        assertEquals(field, error.field)
        assertEquals(message, error.message)
    }

    @Test
    fun `a normal name and description are accepted`() {
        val experiment = (Experiment.create("Tensile run 4", "strain to failure", now) as Outcome.Success).value
        assertEquals("Tensile run 4", experiment.name)
        assertEquals("strain to failure", experiment.description)
        assertEquals(now, experiment.createdAt)
    }

    @Test
    fun `a missing name is rejected`() {
        rejected(Experiment.create(null, null, now), "name", "name is required")
    }

    @Test
    fun `an empty name is rejected`() {
        rejected(Experiment.create("", null, now), "name", "name must be 1-120 characters")
    }

    @Test
    fun `a name of 120 characters is accepted`() {
        assertTrue(Experiment.create("n".repeat(Experiment.MAX_NAME_LENGTH), null, now) is Outcome.Success)
    }

    @Test
    fun `a name of 121 characters is rejected`() {
        rejected(
            Experiment.create("n".repeat(Experiment.MAX_NAME_LENGTH + 1), null, now),
            "name",
            "name must be 1-120 characters",
        )
    }

    @Test
    fun `a name padded with whitespace is rejected`() {
        rejected(Experiment.create(" Calibration ", null, now), "name", "name must not start or end with whitespace")
    }

    @Test
    fun `a description of 500 characters is accepted`() {
        val outcome = Experiment.create("Calibration", "d".repeat(Experiment.MAX_DESCRIPTION_LENGTH), now)
        assertTrue(outcome is Outcome.Success)
    }

    @Test
    fun `a description of 501 characters is rejected`() {
        rejected(
            Experiment.create("Calibration", "d".repeat(Experiment.MAX_DESCRIPTION_LENGTH + 1), now),
            "description",
            "description must be at most 500 characters",
        )
    }

    @Test
    fun `an absent description is allowed`() {
        assertTrue(Experiment.create("Calibration", null, now) is Outcome.Success)
    }
}
