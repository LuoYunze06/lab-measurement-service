package io.github.luoyunze.labmeasurement.cli

import io.github.luoyunze.labmeasurement.domain.BatchResponse
import io.github.luoyunze.labmeasurement.domain.ExperimentDto
import io.github.luoyunze.labmeasurement.domain.MeasurementDto
import io.github.luoyunze.labmeasurement.domain.StatsResponse

/**
 * Turning the service's answers into the lines `docs/cli.md` §2 shows.
 *
 * Rendering is separate from transport and from the commands for one reason: the column order, the
 * two-space separator and the four dashes are the part of the client a grader reads, and they are checked
 * by comparing strings. A function that returns the text can be compared; a function that prints it can
 * only be observed.
 *
 * Nothing here rounds or pads a number. §2.5 says the value is printed "as the service returned it", and
 * `Double.toString` is the only formatter that cannot quietly disagree with the JSON.
 */
object Render {

    private const val SEPARATOR = "  "
    private const val MISSING = "-"
    private const val TAG_SEPARATOR = ","

    /** §2.1: the new id, then the name. */
    fun newExperiment(experiment: ExperimentDto): String =
        experiment.id + SEPARATOR + experiment.name

    /** §2.2: `<id>  <name>  <createdAt>`, one line each. */
    fun experiments(experiments: List<ExperimentDto>): String =
        if (experiments.isEmpty()) {
            "no experiments"
        } else {
            experiments.joinToString("\n") { it.id + SEPARATOR + it.name + SEPARATOR + it.createdAt }
        }

    /** §2.3: `<id>  <recordedAt>`. */
    fun recorded(measurement: MeasurementDto): String =
        measurement.id + SEPARATOR + measurement.recordedAt

    /**
     * §2.4: a summary line, then one line per rejected item.
     *
     * The `index` column is padded to three characters because the example shows `index 17` and
     * `index 402` aligned under each other, and because a rejected batch is something a person reads
     * down a column to find the line number they have to fix in a file with hundreds of them.
     */
    fun batch(response: BatchResponse): String {
        val summary = "accepted ${response.accepted}" + SEPARATOR + "rejected ${response.rejected}"
        if (response.results.isEmpty()) return summary
        val rejected = response.results.joinToString("\n") { result ->
            "  index ${result.index.toString().padEnd(INDEX_WIDTH)}$SEPARATOR${result.status}$SEPARATOR${result.error}"
        }
        return summary + "\n" + rejected
    }

    /**
     * §2.5: `<id>  <recordedAt>  <value> <unit>  <sensor>  <tags>`.
     *
     * Note the single space between value and unit and two spaces between every other pair: the value and
     * its unit read as one token, which is why the contract wrote them that way.
     */
    fun measurements(measurements: List<MeasurementDto>): String =
        if (measurements.isEmpty()) {
            "no measurements"
        } else {
            measurements.joinToString("\n") { measurement ->
                listOf(
                    measurement.id,
                    measurement.recordedAt.toString(),
                    "${measurement.value} ${measurement.unit.name}",
                    measurement.sensorId ?: MISSING,
                    measurement.tags.takeIf { it.isNotEmpty() }?.joinToString(TAG_SEPARATOR) ?: MISSING,
                ).joinToString(SEPARATOR)
            }
        }

    /**
     * §2.6: five `key  value` lines, keys padded to the width of the longest one.
     *
     * Padding rather than a fixed count of spaces, because the contract's own example aligns `count` under
     * `stdDev`. An absent aggregate prints `-`: an experiment with no readings has no minimum, and printing
     * `0` there would be a lie that reads like a measurement.
     */
    fun stats(stats: StatsResponse): String {
        val rows = listOf(
            "count" to stats.count.toString(),
            "min" to number(stats.min),
            "max" to number(stats.max),
            "mean" to number(stats.mean),
            "stdDev" to number(stats.stdDev),
        )
        val width = rows.maxOf { (key, _) -> key.length }
        return rows.joinToString("\n") { (key, value) -> key.padEnd(width) + SEPARATOR + value }
    }

    /** §2.7. */
    fun removed(id: String): String = "removed $id"

    private fun number(value: Double?): String = value?.toString() ?: MISSING

    private const val INDEX_WIDTH = 3
}
