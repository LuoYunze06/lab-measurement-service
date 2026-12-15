package io.github.luoyunze.labmeasurement.cli

import io.github.luoyunze.labmeasurement.domain.ApiJson
import io.github.luoyunze.labmeasurement.domain.ErrorResponse
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.runBlocking

/**
 * The client's only exit to the network.
 *
 * One class rather than HTTP calls written inside each command, for reasons §4 and §7 make obvious once
 * there are eight commands: the status-to-exit-code mapping and the five-second timeout have to be the same
 * everywhere, and eight copies of `if (status == 400)` is eight chances to disagree.
 *
 * [open] probes `GET /health` first, as §4 requires, and keeps the version it read. Two consequences worth
 * knowing: a command cannot run against a service that accepts a socket but cannot answer `/health`, and
 * `health` itself costs one request rather than two because it prints the version the probe already read.
 *
 * The `engine` parameter exists so the mapping can be tested against canned answers; production code never
 * passes it and gets CIO.
 */
class ApiClient internal constructor(
    private val base: String,
    private val http: HttpClient,
    val version: String,
) : AutoCloseable {

    fun get(path: String): String = runBlocking { answer(http.get("$base$path")) }

    fun post(path: String, body: String): String = runBlocking {
        answer(
            http.post("$base$path") {
                contentType(ContentType.Application.Json)
                setBody(body)
            },
        )
    }

    fun delete(path: String): String = runBlocking { answer(http.delete("$base$path")) }

    private suspend fun answer(response: HttpResponse): String {
        val body = response.bodyAsText()
        val status = response.status
        return when {
            status.isSuccess() -> body
            // §7: 400 and 404 carry a §3 error object whose `message` is written for the person who typed
            // the command, so it is printed as-is. Everything else - a 500, or a body that is not JSON at
            // all - has no message worth trusting, and the status is the only honest thing to report.
            status == HttpStatusCode.BadRequest || status == HttpStatusCode.NotFound ->
                throw Failure.Rejected(messageIn(body) ?: "service error ${status.value}")
            else -> throw Failure.Rejected("service error ${status.value}")
        }
    }

    private fun messageIn(body: String): String? =
        runCatching { ApiJson.decodeFromString<ErrorResponse>(body).message }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }

    override fun close() {
        http.close()
    }

    companion object {

        /** §4: two seconds for the probe, five for real requests. */
        private const val REQUEST_TIMEOUT_MILLIS = 5_000L

        /**
         * A probed client for [base], or [Failure.Unreachable] if `/health` does not answer.
         *
         * The probe happens here rather than in each command, so that "before any command that reaches the
         * service" is a property of reaching the service instead of a line eight commands remember to write.
         */
        fun open(base: String, engine: HttpClientEngine? = null): ApiClient {
            val version = HealthCheck(base).version()
            val http = HttpClient(engine ?: CIO.create()) {
                install(HttpTimeout) {
                    requestTimeoutMillis = REQUEST_TIMEOUT_MILLIS
                    connectTimeoutMillis = REQUEST_TIMEOUT_MILLIS
                    socketTimeoutMillis = REQUEST_TIMEOUT_MILLIS
                }
            }
            return ApiClient(base, http, version)
        }
    }
}
