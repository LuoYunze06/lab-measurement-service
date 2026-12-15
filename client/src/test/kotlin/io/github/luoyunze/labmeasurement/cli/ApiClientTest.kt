package io.github.luoyunze.labmeasurement.cli

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * §7: which service answer becomes which exit code.
 *
 * Driven through [MockEngine] rather than a real server because most of these answers are ones a healthy
 * service will never give: a 500, and a 200 whose body is not the JSON it promised. A test that had to
 * arrange those against a real service would be testing the arrangement.
 *
 * The engine is injected by constructing [ApiClient] directly, which skips the `/health` probe — the probe has
 * its own test ([DegradationTest]) and repeating it here would mean every case in this file had to answer two
 * requests.
 */
class ApiClientTest {

    private fun clientAnswering(status: HttpStatusCode, body: String): ApiClient {
        val engine = MockEngine {
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        return ApiClient("http://service.test", HttpClient(engine), "1.0.0")
    }

    @Test
    fun `a 400 prints the service's own message`() {
        val client = clientAnswering(
            HttpStatusCode.BadRequest,
            """{"error":"validation_failed","message":"value must be between -1000000 and 1000000","field":"value"}""",
        )

        val failure = assertThrows(Failure.Rejected::class.java) { client.get("/measurements") }
        assertEquals("error: value must be between -1000000 and 1000000", failure.message)
        assertEquals(Outcome.Rejected, failure.outcome)
    }

    @Test
    fun `a 404 prints the service's own message`() {
        val client = clientAnswering(
            HttpStatusCode.NotFound,
            """{"error":"not_found","message":"measurement 7 not found"}""",
        )

        val failure = assertThrows(Failure.Rejected::class.java) { client.delete("/measurements/7") }
        assertEquals("error: measurement 7 not found", failure.message)
    }

    @Test
    fun `a 500 reports the status, not the body`() {
        val client = clientAnswering(HttpStatusCode.InternalServerError, "<html>proxy error</html>")

        val failure = assertThrows(Failure.Rejected::class.java) { client.get("/measurements") }
        assertEquals("error: service error 500", failure.message)
    }

    @Test
    fun `a 400 whose body is not the error object still names the status`() {
        val client = clientAnswering(HttpStatusCode.BadRequest, "Bad Request")

        val failure = assertThrows(Failure.Rejected::class.java) { client.get("/measurements") }
        assertEquals("error: service error 400", failure.message)
    }

    @Test
    fun `a 200 body is passed through untouched`() {
        val client = clientAnswering(HttpStatusCode.OK, """[{"id":"a"}]""")

        assertEquals("""[{"id":"a"}]""", client.get("/measurements"))
    }

    @Test
    fun `a 204 with no body is a success, not an empty message`() {
        val client = clientAnswering(HttpStatusCode.NoContent, "")

        assertEquals("", client.delete("/measurements/7"))
    }
}
