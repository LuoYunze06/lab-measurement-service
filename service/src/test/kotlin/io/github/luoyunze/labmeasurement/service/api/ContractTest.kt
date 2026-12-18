package io.github.luoyunze.labmeasurement.service.api

import io.github.luoyunze.labmeasurement.domain.ApiJson
import io.github.luoyunze.labmeasurement.domain.BatchResponse
import io.github.luoyunze.labmeasurement.domain.ErrorResponse
import io.github.luoyunze.labmeasurement.domain.ExperimentDto
import io.github.luoyunze.labmeasurement.domain.HealthResponse
import io.github.luoyunze.labmeasurement.domain.MeasurementDto
import io.github.luoyunze.labmeasurement.domain.StatsResponse
import io.github.luoyunze.labmeasurement.service.db.Database
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.serialization.decodeFromString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * docs/api.md, asserted.
 *
 * Every test drives the real [ApiServer] through Ktor's test host against its own in-memory database, so the
 * routes, the JSON and the SQL are exercised together — the same wiring `main` builds, minus the port. A test
 * that called the repositories directly would stay green while an endpoint answered 500.
 *
 * Assertions are on status codes and on §3's error object, not on message wording. Prose is allowed to
 * improve; `error` and `field` are what the client switches on, so those are what a test may not let drift.
 *
 * Numbers live in constants or in ranges because detekt counts bare literals as magic numbers in tests too —
 * which is the arrangement that keeps this file inside the gate it is meant to protect.
 */
class ContractTest {

    private lateinit var database: Database

    @BeforeEach
    fun freshDatabase() {
        // One database per test, distinct name. DB_CLOSE_DELAY keeps an in-memory database alive after its last
        // connection closes, so a shared name would hand each test the rows of the one before it.
        database = Database.inMemory("contract-${UUID.randomUUID()}")
        database.migrate()
    }

    // ------------------------------------------------------------------ §5.8 /health

    @Test
    fun `health answers 200 with the status and version the contract names`() = api {
        val answer = get("/health")

        assertEquals(HttpStatusCode.OK, answer.status)
        val health = ApiJson.decodeFromString<HealthResponse>(answer.body)
        assertEquals("ok", health.status)
        assertEquals("1.1.0", health.version)
    }

    // ------------------------------------------------------------------ §5.1 POST /experiments

    @Test
    fun `creating an experiment answers 201 and echoes what it stored`() = api {
        val answer = post("/experiments", """{"name":"Tensile run 4","description":"strain to failure"}""")

        assertEquals(HttpStatusCode.Created, answer.status)
        val stored = ApiJson.decodeFromString<ExperimentDto>(answer.body)
        assertEquals("Tensile run 4", stored.name)
        assertEquals("strain to failure", stored.description)
        assertTrue(stored.id.isNotBlank())
    }

    @Test
    fun `a missing name is a 400 naming the field`() = api {
        val answer = post("/experiments", """{"description":"no name here"}""")

        assertEquals(HttpStatusCode.BadRequest, answer.status)
        val error = ApiJson.decodeFromString<ErrorResponse>(answer.body)
        assertEquals(ErrorResponse.VALIDATION_FAILED, error.error)
        assertEquals("name", error.field)
    }

    @Test
    fun `a name padded with whitespace is refused rather than trimmed`() = api {
        val answer = post("/experiments", """{"name":"  run  "}""")

        assertEquals(HttpStatusCode.BadRequest, answer.status)
        assertEquals("name", ApiJson.decodeFromString<ErrorResponse>(answer.body).field)
    }

    @Test
    fun `a field the contract does not know is ignored, not refused`() = api {
        val answer = post("/experiments", """{"name":"Run","debug":true}""")

        assertEquals(HttpStatusCode.Created, answer.status)
    }

    @Test
    fun `a body that does not parse is a 400, not a 500`() = api {
        val answer = post("/experiments", """{"name":""")

        assertEquals(HttpStatusCode.BadRequest, answer.status)
        assertEquals(ErrorResponse.VALIDATION_FAILED, ApiJson.decodeFromString<ErrorResponse>(answer.body).error)
    }

    // ------------------------------------------------------------------ §5.2 GET /experiments

    @Test
    fun `no experiments is an empty list, not an error`() = api {
        val answer = get("/experiments")

        assertEquals(HttpStatusCode.OK, answer.status)
        assertEquals(emptyList<ExperimentDto>(), ApiJson.decodeFromString<List<ExperimentDto>>(answer.body))
    }

    @Test
    fun `experiments come back newest first`() = api {
        createExperiment("older")
        createExperiment("newer")

        assertEquals(listOf("newer", "older"), listExperiments().map { it.name })
    }

    @Test
    fun `a description that was never given comes back as an explicit null`() = api {
        createExperiment("Calibration")

        assertTrue(get("/experiments").body.contains(""""description":null"""))
    }

    // ------------------------------------------------------------------ §5.3 POST /measurements

    @Test
    fun `recording a reading answers 201 with the tags it stored`() = api {
        val experiment = createExperiment("Tensile")

        val answer = post(
            "/measurements",
            """{"experimentId":"${experiment.id}","value":12.5,"unit":"CELSIUS","sensorId":"probe-1",
               "operator":"chenliyi-cly","tags":["run1","batch2"],"recordedAt":"2026-12-13T09:15:00Z"}""",
        )

        assertEquals(HttpStatusCode.Created, answer.status)
        val stored = ApiJson.decodeFromString<MeasurementDto>(answer.body)
        assertEquals(12.5, stored.value)
        assertEquals("CELSIUS", stored.unit.name)
        assertEquals("probe-1", stored.sensorId)
        assertEquals(listOf("run1", "batch2"), stored.tags)
        assertEquals("2026-12-13T09:15:00Z", stored.recordedAt.toString())
    }

    @Test
    fun `duplicate tags are collapsed, not rejected`() = api {
        val experiment = createExperiment("Tensile")

        val answer = recordMeasurement(experiment.id, 1.0, tags = """["a","b","a"]""")

        assertEquals(HttpStatusCode.Created, answer.status)
        assertEquals(listOf("a", "b"), ApiJson.decodeFromString<MeasurementDto>(answer.body).tags)
    }

    @Test
    fun `an omitted recordedAt is stamped by the service`() = api {
        val experiment = createExperiment("Tensile")
        val before = Instant.now()

        val stored = ApiJson.decodeFromString<MeasurementDto>(
            recordMeasurement(experiment.id, 1.0, recordedAt = null).body,
        )

        assertTrue(!stored.recordedAt.isBefore(before.minus(SLACK)))
        assertTrue(!stored.recordedAt.isAfter(Instant.now().plus(SLACK)))
    }

    @Test
    fun `an unknown experiment is a 404 rather than a 400`() = api {
        val answer = recordMeasurement(MISSING_ID, 1.0)

        assertEquals(HttpStatusCode.NotFound, answer.status)
        assertEquals(ErrorResponse.NOT_FOUND, ApiJson.decodeFromString<ErrorResponse>(answer.body).error)
    }

    @Test
    fun `an id that is not a UUID is a 404 rather than a 500`() = api {
        assertEquals(HttpStatusCode.NotFound, recordMeasurement("not-a-uuid", 1.0).status)
    }

    @Test
    fun `a missing value is a 400 naming value`() = api {
        val experiment = createExperiment("Tensile")

        val answer = post("/measurements", """{"experimentId":"${experiment.id}","unit":"CELSIUS"}""")

        assertEquals(HttpStatusCode.BadRequest, answer.status)
        assertEquals("value", ApiJson.decodeFromString<ErrorResponse>(answer.body).field)
    }

    @Test
    fun `a value outside the contract range is a 400 naming value`() = api {
        val experiment = createExperiment("Tensile")

        val answer = recordMeasurement(experiment.id, OVER_RANGE)

        assertEquals(HttpStatusCode.BadRequest, answer.status)
        assertEquals("value", ApiJson.decodeFromString<ErrorResponse>(answer.body).field)
    }

    @Test
    fun `a unit the contract does not list is a 400 naming unit`() = api {
        val experiment = createExperiment("Tensile")

        val answer = post(
            "/measurements",
            """{"experimentId":"${experiment.id}","value":1,"unit":"celsius"}""",
        )

        assertEquals(HttpStatusCode.BadRequest, answer.status)
        assertEquals("unit", ApiJson.decodeFromString<ErrorResponse>(answer.body).field)
    }

    @Test
    fun `a timestamp more than a day ahead is refused`() = api {
        val experiment = createExperiment("Tensile")
        val farAhead = Instant.now().plus(Duration.ofDays(2)).toString()

        val answer = recordMeasurement(experiment.id, 1.0, recordedAt = farAhead)

        assertEquals(HttpStatusCode.BadRequest, answer.status)
        assertEquals("recordedAt", ApiJson.decodeFromString<ErrorResponse>(answer.body).field)
    }

    @Test
    fun `a timestamp that does not parse is a 400 rather than a 500`() = api {
        val experiment = createExperiment("Tensile")

        assertEquals(HttpStatusCode.BadRequest, recordMeasurement(experiment.id, 1.0, "yesterday").status)
    }

    // ------------------------------------------------------------------ §5.4 POST /measurements/batch

    @Test
    fun `a batch stores the valid readings and reports only the rejected ones`() = api {
        val experiment = createExperiment("Tensile")

        val answer = post(
            "/measurements/batch",
            """{"measurements":[
                 {"experimentId":"${experiment.id}","value":1,"unit":"VOLT"},
                 {"experimentId":"${experiment.id}","value":$MORE_THAN_RANGE,"unit":"CELSIUS"},
                 {"experimentId":"${experiment.id}","value":3,"unit":"COUNT"}]}""",
        )

        assertEquals(HttpStatusCode.OK, answer.status)
        val batch = ApiJson.decodeFromString<BatchResponse>(answer.body)
        assertEquals(TWO, batch.accepted)
        assertEquals(ONE, batch.rejected)
        assertEquals(ONE, batch.results.single().index)
        assertEquals(HttpStatusCode.BadRequest.value, batch.results.single().status)
    }

    @Test
    fun `a batch that rejects one item still stores the accepted ones`() = api {
        val experiment = createExperiment("Tensile")

        val answer = post(
            "/measurements/batch",
            """{"measurements":[
                 {"experimentId":"${experiment.id}","value":1,"unit":"VOLT"},
                 {"experimentId":"${experiment.id}","value":-${MORE_THAN_RANGE},"unit":"VOLT"}]}""",
        )

        // The status is asserted as well as the row count: a request the service refuses outright would also
        // leave the table empty, and the point of this test is the reading that survived, not the one that did
        // not.
        assertEquals(HttpStatusCode.OK, answer.status)
        val stats = ApiJson.decodeFromString<StatsResponse>(
            get("/experiments/${experiment.id}/stats").body,
        )
        assertEquals(ONE, stats.count)
    }

    @Test
    fun `an empty batch is a 400 for the whole request`() = api {
        val answer = post("/measurements/batch", """{"measurements":[]}""")

        assertEquals(HttpStatusCode.BadRequest, answer.status)
        assertEquals(
            ErrorResponse.VALIDATION_FAILED,
            ApiJson.decodeFromString<ErrorResponse>(answer.body).error,
        )
    }

    @Test
    fun `a batch over the cap is a 400 for the whole request`() = api {
        val experiment = createExperiment("Tensile")
        val items = (1..OVER_THE_CAP).joinToString(",") {
            """{"experimentId":"${experiment.id}","value":1,"unit":"COUNT"}"""
        }

        assertEquals(HttpStatusCode.BadRequest, post("/measurements/batch", """{"measurements":[$items]}""").status)
    }

    // ------------------------------------------------------------------ §5.5 GET /measurements

    @Test
    fun `the list is ordered by time and stable across calls`() = api {
        val experiment = createExperiment("Tensile")
        recordMeasurement(experiment.id, 3.0, "2026-12-13T09:00:03Z")
        recordMeasurement(experiment.id, 1.0, "2026-12-13T09:00:01Z")
        recordMeasurement(experiment.id, 2.0, "2026-12-13T09:00:02Z")

        val first = listReadings("")
        val second = listReadings("")

        assertEquals(listOf(1.0, 2.0, 3.0), first.map { it.value })
        assertEquals(first.map { it.id }, second.map { it.id })
    }

    @Test
    fun `from is inclusive and to is exclusive`() = api {
        val experiment = createExperiment("Tensile")
        recordMeasurement(experiment.id, 1.0, "2026-12-13T09:00:00Z")
        recordMeasurement(experiment.id, 2.0, "2026-12-13T09:00:01Z")

        val window = listReadings("from=2026-12-13T09:00:00Z&to=2026-12-13T09:00:01Z")

        assertEquals(listOf(1.0), window.map { it.value })
    }

    @Test
    fun `the experiment filter isolates one experiment from another`() = api {
        val first = createExperiment("Tensile")
        val second = createExperiment("Compliance")
        recordMeasurement(first.id, 1.0, "2026-12-13T09:00:01Z")
        recordMeasurement(second.id, 2.0, "2026-12-13T09:00:02Z")

        val isolated = listReadings("experimentId=${first.id}")

        assertEquals(listOf(1.0), isolated.map { it.value })
        assertEquals(listOf(first.id), isolated.map { it.experimentId })
    }

    @Test
    fun `an experimentId that is not a UUID is an empty list rather than a 404`() = api {
        val experiment = createExperiment("Tensile")
        recordMeasurement(experiment.id, 1.0)

        val answer = get("/measurements?experimentId=not-a-uuid")

        // §5.5 makes the id a filter, not a lookup: a filter that cannot match answers an empty list, and a
        // 404 here would be the same mistake as a 404 for a well-formed id that happens to have no readings.
        assertEquals(HttpStatusCode.OK, answer.status)
        assertEquals(emptyList<MeasurementDto>(), ApiJson.decodeFromString<List<MeasurementDto>>(answer.body))
    }

    @Test
    fun `the tag filter finds the reading that carries it`() = api {
        val experiment = createExperiment("Tensile")
        recordMeasurement(experiment.id, 1.0, tags = """["run1"]""")
        recordMeasurement(experiment.id, 2.0)

        assertEquals(1, listReadings("tag=run1").size)
        assertEquals(0, listReadings("tag=absent").size)
    }

    @Test
    fun `limit is applied after ordering, so it keeps the earliest readings`() = api {
        val experiment = createExperiment("Tensile")
        (1..FIVE_READINGS).forEach { index ->
            recordMeasurement(experiment.id, index.toDouble(), "2026-12-13T09:00:0${index}Z")
        }

        assertEquals(listOf(1.0, 2.0), listReadings("limit=2").map { it.value })
    }

    @Test
    fun `a limit outside the contract range is a 400`() = api {
        assertEquals(HttpStatusCode.BadRequest, get("/measurements?limit=0").status)
        assertEquals(HttpStatusCode.BadRequest, get("/measurements?limit=$OVER_THE_CAP").status)
        assertEquals(HttpStatusCode.BadRequest, get("/measurements?limit=ten").status)
    }

    @Test
    fun `a from that does not parse is a 400 naming from`() = api {
        val answer = get("/measurements?from=yesterday")

        assertEquals(HttpStatusCode.BadRequest, answer.status)
        assertEquals("from", ApiJson.decodeFromString<ErrorResponse>(answer.body).field)
    }

    @Test
    fun `from later than to is a 400 rather than an empty list`() = api {
        val answer = get("/measurements?from=2026-12-14T00:00:00Z&to=2026-12-13T00:00:00Z")

        assertEquals(HttpStatusCode.BadRequest, answer.status)
    }

    @Test
    fun `a query parameter the contract does not know is ignored`() = api {
        assertEquals(HttpStatusCode.OK, get("/measurements?debug=1").status)
    }

    // ------------------------------------------------------------------ §5.6 GET /experiments/{id}/stats

    @Test
    fun `stats reports count, extremes, mean and the population deviation`() = api {
        val experiment = createExperiment("Tensile")
        recordMeasurement(experiment.id, 1.0, "2026-12-13T09:00:01Z")
        recordMeasurement(experiment.id, 2.0, "2026-12-13T09:00:02Z")
        recordMeasurement(experiment.id, 3.0, "2026-12-13T09:00:03Z")

        val stats = ApiJson.decodeFromString<StatsResponse>(
            get("/experiments/${experiment.id}/stats").body,
        )

        assertEquals(3, stats.count)
        assertEquals(1.0, stats.min)
        assertEquals(3.0, stats.max)
        assertEquals(2.0, stats.mean)
        // Population deviation of 1, 2, 3 is sqrt(2/3); the sample formula would answer 1.0, so this assertion
        // is the one that tells the two apart.
        assertTrue(abs(stats.stdDev!! - sqrt(TWO_THIRDS)) < TOLERANCE, "stdDev was ${stats.stdDev}")
    }

    @Test
    fun `stats over no readings answers nulls rather than zeros`() = api {
        val experiment = createExperiment("Empty")

        val stats = ApiJson.decodeFromString<StatsResponse>(
            get("/experiments/${experiment.id}/stats").body,
        )

        assertEquals(0, stats.count)
        assertEquals(null, stats.min)
        assertEquals(null, stats.mean)
        assertEquals(null, stats.stdDev)
    }

    @Test
    fun `stats for an experiment that does not exist is a 404`() = api {
        val answer = get("/experiments/$MISSING_ID/stats")

        assertEquals(HttpStatusCode.NotFound, answer.status)
        assertEquals(ErrorResponse.NOT_FOUND, ApiJson.decodeFromString<ErrorResponse>(answer.body).error)
    }

    // ------------------------------------------------------------------ §5.7 DELETE /measurements/{id}

    @Test
    fun `deleting a reading answers 204 with no body`() = api {
        val experiment = createExperiment("Tensile")
        val reading = ApiJson.decodeFromString<MeasurementDto>(recordMeasurement(experiment.id, 1.0).body)

        val answer = delete("/measurements/${reading.id}")

        assertEquals(HttpStatusCode.NoContent, answer.status)
        assertEquals("", answer.body)
    }

    @Test
    fun `deleting the same reading twice is a 404 the second time`() = api {
        val experiment = createExperiment("Tensile")
        val reading = ApiJson.decodeFromString<MeasurementDto>(recordMeasurement(experiment.id, 1.0).body)
        delete("/measurements/${reading.id}")

        val second = delete("/measurements/${reading.id}")

        assertEquals(HttpStatusCode.NotFound, second.status)
        assertEquals(ErrorResponse.NOT_FOUND, ApiJson.decodeFromString<ErrorResponse>(second.body).error)
    }

    @Test
    fun `deleting a reading takes it out of the list`() = api {
        val experiment = createExperiment("Tensile")
        val reading = ApiJson.decodeFromString<MeasurementDto>(recordMeasurement(experiment.id, 1.0).body)

        delete("/measurements/${reading.id}")

        assertEquals(0, listReadings("").size)
    }

    @Test
    fun `deleting an id that is not a UUID is a 404 rather than a 500`() = api {
        assertEquals(HttpStatusCode.NotFound, delete("/measurements/nope").status)
    }

    // ------------------------------------------------------------------ §3 on every path

    @Test
    fun `a path that does not exist answers the same error object as any other 404`() = api {
        val answer = get("/nonsense")

        assertEquals(HttpStatusCode.NotFound, answer.status)
        assertEquals(ErrorResponse.NOT_FOUND, ApiJson.decodeFromString<ErrorResponse>(answer.body).error)
    }

    // ------------------------------------------------------------------ helpers

    private fun api(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application { ApiServer(database).install(this) }
        block()
    }

    private fun HttpRequestBuilder.jsonBody(payload: String) {
        contentType(ContentType.Application.Json)
        setBody(payload)
    }

    private suspend fun ApplicationTestBuilder.get(path: String): Answer {
        val response = client.get(path)
        return Answer(response.status, response.bodyAsText())
    }

    private suspend fun ApplicationTestBuilder.post(path: String, payload: String): Answer {
        val response = client.post(path) { jsonBody(payload) }
        return Answer(response.status, response.bodyAsText())
    }

    private suspend fun ApplicationTestBuilder.delete(path: String): Answer {
        val response = client.delete(path)
        return Answer(response.status, response.bodyAsText())
    }

    private suspend fun ApplicationTestBuilder.createExperiment(name: String): ExperimentDto {
        val answer = post("/experiments", """{"name":"$name"}""")
        assertEquals(HttpStatusCode.Created, answer.status)
        return ApiJson.decodeFromString(answer.body)
    }

    /**
     * A reading with the fields a test does not care about filled in. `recordedAt` is nullable so a test can
     * leave the stamp out and assert the service supplies one; `tags` arrives as raw JSON so a test can send
     * duplicates, which is the whole point of that test.
     */
    private suspend fun ApplicationTestBuilder.recordMeasurement(
        experimentId: String,
        value: Double,
        recordedAt: String? = "2026-12-13T09:00:00Z",
        tags: String = "[]",
    ): Answer {
        val stamp = recordedAt?.let { ""","recordedAt":"$it"""" }.orEmpty()
        return post(
            "/measurements",
            """{"experimentId":"$experimentId","value":$value,"unit":"COUNT","tags":$tags$stamp}""",
        )
    }

    private suspend fun ApplicationTestBuilder.listExperiments(): List<ExperimentDto> =
        ApiJson.decodeFromString(get("/experiments").body)

    private suspend fun ApplicationTestBuilder.listReadings(query: String): List<MeasurementDto> =
        ApiJson.decodeFromString(get("/measurements?$query").body)

    /** A status and the body that came with it, read once so an assertion cannot consume the body twice. */
    private data class Answer(val status: HttpStatusCode, val body: String)

    private companion object {
        const val MISSING_ID: String = "00000000-0000-4000-8000-000000000000"
        const val OVER_RANGE: Double = 2_000_000.0
        const val MORE_THAN_RANGE: Int = 2_000_000
        const val TWO: Int = 2
        const val ONE: Int = 1
        const val FIVE_READINGS: Int = 5
        const val OVER_THE_CAP: Int = 1_001
        const val TWO_THIRDS: Double = 2.0 / 3.0
        const val TOLERANCE: Double = 1e-9
        val SLACK: Duration = Duration.ofSeconds(5)
    }
}
