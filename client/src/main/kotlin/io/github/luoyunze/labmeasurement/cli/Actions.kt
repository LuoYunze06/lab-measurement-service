package io.github.luoyunze.labmeasurement.cli

import io.github.luoyunze.labmeasurement.domain.ApiJson
import io.github.luoyunze.labmeasurement.domain.BatchRequest
import io.github.luoyunze.labmeasurement.domain.BatchResponse
import io.github.luoyunze.labmeasurement.domain.CreateExperimentRequest
import io.github.luoyunze.labmeasurement.domain.CreateMeasurementRequest
import io.github.luoyunze.labmeasurement.domain.ExperimentDto
import io.github.luoyunze.labmeasurement.domain.MeasurementDto
import io.github.luoyunze.labmeasurement.domain.StatsResponse
import java.io.PrintStream
import java.net.URLEncoder
import kotlinx.serialization.encodeToString

/**
 * What each command does, in the order `docs/cli.md` §2 lists them.
 *
 * Every action has the same shape, and it is the shape that makes the exit codes honest:
 *
 * 1. read the options and turn them into a typed request - this is where exit 1 comes from, and nothing
 *    has been sent yet;
 * 2. open a [ApiClient], which probes `/health` - this is where exit 2 comes from;
 * 3. send, then render the answer - this is where exit 3 comes from, thrown by the transport.
 *
 * The order matters and is not incidental. Validating after the probe would answer a broken command with
 * "service unavailable" whenever the service happened to be down, which is the one thing a script cannot
 * work around.
 *
 * Nothing is caught here. A [Failure] travels to [execute], which is the only place that prints an error and
 * decides a code.
 */
object Actions {

    fun newExperiment(options: Options, out: PrintStream): Outcome {
        val request = CreateExperimentRequest(
            name = options.required("name"),
            description = options.optional("desc"),
        )
        return render(options, out) { api ->
            Render.newExperiment(read<ExperimentDto>(api.post("/experiments", write(request))))
        }
    }

    fun experiments(options: Options, out: PrintStream): Outcome =
        render(options, out) { api ->
            Render.experiments(read<List<ExperimentDto>>(api.get("/experiments")))
        }

    fun record(options: Options, out: PrintStream): Outcome {
        val request = CreateMeasurementRequest(
            experimentId = options.required("experiment"),
            value = Arguments.decimal(options.required("value"), "value"),
            unit = Arguments.unit(options.required("unit")),
            sensorId = options.optional("sensor"),
            operator = options.optional("operator"),
            tags = Arguments.tags(options.optional("tags")),
            // §2.3: when `--at` is absent the client sends nothing and the service stamps the time. Sending
            // `null` explicitly would be the same request, but `encodeDefaults` is on and the field would
            // travel as `"recordedAt": null`, which the service has to treat as absent anyway. Both work; the
            // simpler story is "the client only sends what it was told".
            recordedAt = options.optional("at")?.let { Arguments.instant(it, "at") },
        )
        return render(options, out) { api ->
            Render.recorded(read<MeasurementDto>(api.post("/measurements", write(request))))
        }
    }

    fun batch(options: Options, out: PrintStream): Outcome {
        // Read and count the file before the probe: §2.4 requires "without sending anything", and a request
        // that never leaves is the only way to promise that.
        val readings = BatchFile.read(options.required("file"))
        return render(options, out) { api ->
            Render.batch(read<BatchResponse>(api.post("/measurements/batch", write(BatchRequest(readings)))))
        }
    }

    fun list(options: Options, out: PrintStream): Outcome {
        val query = query(options)
        return render(options, out) { api ->
            Render.measurements(read<List<MeasurementDto>>(api.get("/measurements$query")))
        }
    }

    fun stats(options: Options, out: PrintStream): Outcome {
        val experiment = options.required("experiment")
        return render(options, out) { api ->
            Render.stats(read<StatsResponse>(api.get("/experiments/$experiment/stats")))
        }
    }

    fun remove(options: Options, out: PrintStream): Outcome {
        val id = options.required("id")
        return render(options, out) { api ->
            api.delete("/measurements/$id")
            // §2.7: 204 has no body, so there is nothing to read. Rendering the id the user typed is honest -
            // the service confirmed the delete by answering 2xx, and a 404 would already have exited 3.
            Render.removed(id)
        }
    }

    /**
     * §2.8: `ok <version>`.
     *
     * One request, not two: [ApiClient.open] already asked `/health` and kept the version. A second call would
     * be the same question twice and could answer differently if the service died in between.
     */
    fun health(options: Options, out: PrintStream): Outcome {
        val version = ApiClient.open(HealthCheck.address(options)).use { it.version }
        out.println("ok $version")
        return Outcome.Success
    }

    private fun render(options: Options, out: PrintStream, block: (ApiClient) -> String): Outcome {
        val address = HealthCheck.address(options)
        val text = ApiClient.open(address).use(block)
        out.println(text)
        return Outcome.Success
    }

    /**
     * §2.5's filter options into a query string, in the order the contract lists them.
     *
     * Only the options that were given are sent, so the service applies its own defaults - `limit` 100 among
     * them - instead of the client inventing a value and taking the decision away from it.
     */
    private fun query(options: Options): String {
        val parts = buildList {
            options.optional("experiment")?.let { add("experimentId=" + encode(it)) }
            options.optional("from")?.let { add("from=" + encode(Arguments.instant(it, "from").toString())) }
            options.optional("to")?.let { add("to=" + encode(Arguments.instant(it, "to").toString())) }
            options.optional("tag")?.let { add("tag=" + encode(it)) }
            options.optional("limit")?.let { add("limit=" + Arguments.whole(it, "limit")) }
        }
        return if (parts.isEmpty()) "" else "?" + parts.joinToString("&")
    }

    /**
     * Percent-encoding for query values, with `+` rewritten to `%20`.
     *
     * `URLEncoder` is form encoding: it turns a space into `+`, which a query parser decodes back but a
     * service that splits on `+` does not. A tag with a space in it is the case that makes this matter, and
     * `%20` is unambiguous everywhere.
     */
    private fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8).replace("+", "%20")

    private inline fun <reified T> read(body: String): T =
        runCatching { ApiJson.decodeFromString<T>(body) }.getOrElse {
            throw Failure.Rejected("service error 200 - the body is not a ${T::class.simpleName}")
        }

    private inline fun <reified T> write(value: T): String = ApiJson.encodeToString(value)
}
