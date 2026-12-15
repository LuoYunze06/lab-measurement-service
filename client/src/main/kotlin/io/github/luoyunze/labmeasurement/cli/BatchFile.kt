package io.github.luoyunze.labmeasurement.cli

import io.github.luoyunze.labmeasurement.domain.ApiJson
import io.github.luoyunze.labmeasurement.domain.BatchRequest
import io.github.luoyunze.labmeasurement.domain.CreateMeasurementRequest
import java.io.File
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * `batch --file`, read and checked before anything is sent.
 *
 * §2.4 allows two shapes - an array of readings, or an object with a `measurements` array - and requires the
 * client to refuse more than 1000 items locally, "without sending anything". That refusal is why this is a
 * separate step rather than a few lines inside the command: a file of 20 000 readings should cost the user a
 * second and no network traffic, not a request the service has to reject.
 *
 * A file that does not parse is exit 1 as well. The alternative - send it and report the service's 400 -
 * would blame the service for a typo in a local file.
 */
object BatchFile {

    /** §2.4: at most 1000 readings per batch. The service enforces the same number. */
    const val MAX_READINGS: Int = 1_000

    fun read(path: String): List<CreateMeasurementRequest> {
        val file = File(path)
        if (!file.isFile) throw Failure.Usage("--file does not exist: $path")
        val readings = parse(text(file), path)
        if (readings.isEmpty()) throw Failure.Usage("--file holds no readings: $path")
        if (readings.size > MAX_READINGS) {
            throw Failure.Usage(
                "--file holds ${readings.size} readings; the limit is $MAX_READINGS, so nothing was sent",
            )
        }
        return readings
    }

    private fun text(file: File): String =
        runCatching { file.readText() }.getOrElse { throw Failure.Usage("--file cannot be read: ${file.path}") }

    /**
     * Either shape, decided by the top-level JSON type rather than by trying one and falling back: a fallback
     * reports the failure of the second attempt for a file that was neither, and the message then names a
     * field the user never wrote.
     */
    private fun parse(text: String, path: String): List<CreateMeasurementRequest> =
        when (val element = json(text, path)) {
            is JsonArray -> decodeArray(element, path)
            is JsonObject -> decodeObject(element, path)
            else -> throw Failure.Usage(
                "--file must hold an array of readings or an object with \"measurements\": $path",
            )
        }

    private fun json(text: String, path: String): JsonElement =
        runCatching { ApiJson.parseToJsonElement(text) }.getOrNull()
            ?: throw Failure.Usage("--file is not JSON: $path")

    private fun decodeArray(array: JsonArray, path: String): List<CreateMeasurementRequest> =
        runCatching { ApiJson.decodeFromString<List<CreateMeasurementRequest>>(array.toString()) }
            .getOrElse { throw Failure.Usage("--file does not hold readings: $path - ${it.message}") }

    private fun decodeObject(body: JsonObject, path: String): List<CreateMeasurementRequest> =
        runCatching { ApiJson.decodeFromString<BatchRequest>(body.toString()).measurements }
            .getOrElse {
                throw Failure.Usage("--file has no \"measurements\" array: $path - ${it.message}")
            }
}
