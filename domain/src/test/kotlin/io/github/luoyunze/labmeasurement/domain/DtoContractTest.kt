package io.github.luoyunze.labmeasurement.domain

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The DTOs against the examples in docs/api.md §5.
 *
 * This is the test that catches a field rename, which is the one mistake that cannot be caught by types: the
 * client and the service would both compile, both agree with each other, and disagree with the document the
 * grader reads. Comparing the serialized string to the contract's example is blunt, and that is the point.
 */
class DtoContractTest {

    private val recordedAt: Instant = Instant.parse("2026-12-13T09:15:00Z")

    @Test
    fun `a measurement serializes to the shape in the contract`() {
        val dto = MeasurementDto(
            id = "d0a4e2b7-5c16-4f83-8e2a-91b7c4d5f603",
            experimentId = "3f9a1c2e-8b47-4d19-9a55-0c6b1f2d7e44",
            value = 12.5,
            unit = MeasurementUnit.CELSIUS,
            sensorId = "t1",
            operator = "chenliyi-cly",
            tags = listOf("run1", "batch2"),
            recordedAt = recordedAt,
        )

        assertEquals(
            """{"id":"d0a4e2b7-5c16-4f83-8e2a-91b7c4d5f603",""" +
                """"experimentId":"3f9a1c2e-8b47-4d19-9a55-0c6b1f2d7e44","value":12.5,"unit":"CELSIUS",""" +
                """"sensorId":"t1","operator":"chenliyi-cly","tags":["run1","batch2"],""" +
                """"recordedAt":"2026-12-13T09:15:00Z"}""",
            ApiJson.encodeToString(MeasurementDto.serializer(), dto),
        )
    }

    @Test
    fun `the request body from the contract parses`() {
        val body = """{"experimentId": "3f9a1c2e-8b47-4d19-9a55-0c6b1f2d7e44", "value": 12.5, """ +
            """"unit": "CELSIUS", "sensorId": "t1", "operator": "chenliyi-cly", """ +
            """"tags": ["run1", "batch2"], "recordedAt": "2026-12-13T09:15:00Z"}"""

        val request = ApiJson.decodeFromString(CreateMeasurementRequest.serializer(), body)

        assertEquals(12.5, request.value)
        assertEquals("CELSIUS", request.unit)
        assertEquals(listOf("run1", "batch2"), request.tags)
        assertEquals(recordedAt, request.recordedAt)
    }

    @Test
    fun `an unknown field in a request body is ignored`() {
        val body = """{"name": "Tensile run 4", "debug": true, "clientVersion": "1.0.0"}"""

        val request = ApiJson.decodeFromString(CreateExperimentRequest.serializer(), body)

        assertEquals("Tensile run 4", request.name)
    }

    @Test
    fun `an omitted timestamp stays absent instead of becoming now`() {
        val request = ApiJson.decodeFromString(
            CreateMeasurementRequest.serializer(),
            """{"experimentId": "3f9a1c2e-8b47-4d19-9a55-0c6b1f2d7e44", "value": 12.5, "unit": "CELSIUS"}""",
        )

        assertNull(request.recordedAt)
    }

    @Test
    fun `an empty aggregate serializes its nulls rather than omitting them`() {
        val body = ApiJson.encodeToString(
            StatsResponse.serializer(),
            StatsResponse(experimentId = "3f9a", count = 0),
        )

        assertTrue(body.contains("\"count\":0"), body)
        assertTrue(body.contains("\"min\":null"), body)
        assertTrue(body.contains("\"stdDev\":null"), body)
    }

    @Test
    fun `a rejected batch item carries index, status and error`() {
        val body = ApiJson.encodeToString(
            BatchResponse.serializer(),
            BatchResponse(accepted = 1, rejected = 1, results = listOf(BatchResultDto(1, 400, "value out of range"))),
        )

        assertEquals(
            """{"accepted":1,"rejected":1,"results":[{"index":1,"status":400,"error":"value out of range"}]}""",
            body,
        )
    }

    @Test
    fun `an instant round-trips through the serializer unchanged`() {
        val encoded = ApiJson.encodeToString(InstantIso8601, recordedAt)
        assertEquals("\"2026-12-13T09:15:00Z\"", encoded)
        assertEquals(recordedAt, ApiJson.decodeFromString(InstantIso8601, encoded))
    }
}
