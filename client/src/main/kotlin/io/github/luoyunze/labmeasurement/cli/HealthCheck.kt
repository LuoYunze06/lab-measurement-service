package io.github.luoyunze.labmeasurement.cli

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * The one place `GET /health` is implemented.
 *
 * Day 4 will call this before every command that reaches the service, so it lives on its own from the
 * start rather than inside the `health` command: the degradation rule in §4 and the `health` command
 * are the same request with the same two-second budget, and two copies of it would eventually
 * disagree about the address printed or the timeout used.
 *
 * Deliberately not installed here: ContentNegotiation. The body is one field; parsing it with the JSON
 * tree costs less than adding a converter whose failure mode is an exception whose text ends up in a
 * message the contract requires to be one line.
 */
class HealthCheck(private val base: String) {

    @Suppress("TooGenericExceptionCaught")
    // Catching broadly is the point of this function: a refused connection, a timeout, a DNS failure and
    // a body that is not JSON are one failure to the caller, and the contract gives them one message.
    // Enumerating exception types here would be a list that grows every time a transport invents a new way
    // to fail.
    fun version(): String = runBlocking {
        val client = HttpClient(CIO) {
            install(HttpTimeout) {
                requestTimeoutMillis = TIMEOUT_MILLIS
                connectTimeoutMillis = TIMEOUT_MILLIS
                socketTimeoutMillis = TIMEOUT_MILLIS
            }
        }
        try {
            client.use {
                val response = it.get("$base/health")
                if (!response.status.isSuccess()) {
                    throw Failure.Unreachable(base)
                }
                versionOf(response.bodyAsText())
            }
        } catch (alreadyReported: Failure) {
            throw alreadyReported
        } catch (expected: Exception) {
            // Connection refused, timeout, DNS failure, a body that is not JSON: from the caller's
            // point of view these are one thing, and §4 gives them one message.
            throw Failure.Unreachable(base)
        }
    }

    private fun versionOf(body: String): String {
        val field = runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject
        val version = (field?.get("version") as? JsonPrimitive)?.contentOrNull
        return version?.takeIf { it.isNotBlank() } ?: throw Failure.Unreachable(base)
    }

    companion object {
        /** §4: two seconds for the probe, five for real requests. Only the probe exists today. */
        const val TIMEOUT_MILLIS = 2_000L
        const val DEFAULT_BASE = "http://127.0.0.1:8080"

        /**
         * §1: `--base`, then `$LAB_BASE_URL`, then localhost. A trailing slash is stripped so that
         * `/health` is never sent to `//health`, which some proxies answer and others do not.
         */
        fun address(options: Options): String {
            val raw = options.optional(Command.BASE) ?: System.getenv("LAB_BASE_URL") ?: DEFAULT_BASE
            return raw.trimEnd('/').ifEmpty { throw Failure.Usage("--base needs a value") }
        }
    }
}
