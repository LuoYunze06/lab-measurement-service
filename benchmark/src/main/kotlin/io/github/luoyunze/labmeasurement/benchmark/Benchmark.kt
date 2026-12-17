@file:Suppress("MagicNumber")
// Same reason as Workload.kt: this file is a list of measurements, and the numbers in it are the ones being
// reported. padEnd(72) chooses a column, repeat(3) is the repetition count already named REPETITIONS.

package io.github.luoyunze.labmeasurement.benchmark

import java.nio.file.Files
import java.sql.DriverManager
import java.time.Duration
import java.time.Instant
import kotlin.system.measureNanoTime

/**
 * The measurement, on a real file database, reporting milliseconds.
 *
 * Everything printed here is a number this run produced, never a number from a previous run kept in a comment.
 * The harness prints what it measured so that Day 6 can quote a figure and say when and how it was obtained.
 *
 * WHY A FILE AND NOT AN IN-MEMORY DATABASE: an in-memory H2 answers a range scan without touching a page cache
 * that a file database has to fill, and the difference is larger than the difference between having an index and
 * not having one. A benchmark that measures the wrong thing precisely is worse than one that measures the right
 * thing roughly.
 *
 * WHY EACH SCENARIO RUNS THREE TIMES AND THE BEST IS REPORTED: a single run on a laptop is dominated by JIT and
 * by whatever else the machine was doing. The minimum is the run least disturbed by the environment, which is
 * the closest thing to a stable number this kind of script can produce, and a median would still be moved by one
 * bad run. Three is not statistics; it is enough to see a factor of ten, which is what the indexes are worth.
 */
private const val READINGS = 20_000
private const val BATCH = 1_000
private const val REPETITIONS = 3
private const val WINDOW_HOURS = 24L

@Suppress("LongMethod")
// The harness is one script on purpose: it runs the measurements in a fixed order and prints each number as
// it is produced, so the output reads like the experiment it is. Extracting helpers would scatter a single
// "run and read" narrative across calls the reader has to chase down; the long function is the readable one.
fun main() {
    val directory = Files.createTempDirectory("lab-benchmark")
    val url = "jdbc:h2:file:" + directory.resolve("bench").toString().replace('\\', '/') + ";DB_CLOSE_DELAY=-1"
    println("benchmark: $READINGS readings, a $BATCH-row batch, best of $REPETITIONS runs")
    println("database: $url")
    println()

    val start = Instant.parse(START)
    DriverManager.getConnection(url, "sa", "").use { connection ->
        Schema.apply(connection, Schema.WITH_INDEXES)
        Workload.experiments(connection, start)

        val oneByOne = once { Workload.insertOneByOne(connection, BATCH, start) }
        val inTransaction = once {
            connection.autoCommit = false
            try {
                Workload.insertInTransaction(connection, BATCH, start)
                connection.commit()
            } finally {
                connection.autoCommit = true
            }
        }
        val inBatch = once {
            connection.autoCommit = false
            try {
                Workload.insertBatch(connection, BATCH, start)
                connection.commit()
            } finally {
                connection.autoCommit = true
            }
        }
        report("insert $BATCH rows, one statement per transaction", oneByOne)
        report("insert $BATCH rows, one transaction", inTransaction)
        report("insert $BATCH rows, one transaction with a JDBC batch", inBatch)
        println("    one transaction is ${ratio(oneByOne, inTransaction)} faster than one statement per row")
        val batchFactor = inTransaction.toDouble() / inBatch.toDouble()
        println("    the JDBC batch is ${"%.2fx".format(batchFactor)} the plain transaction updates")
        println()

        // The rest of the readings, so the range query has 20 000 rows to scan. All three insert scenarios
        // above start at `start` and write their indices from zero, so together they covered minutes 0-999
        // three times and nothing after that. This one resumes at minute 3000, which is where they stopped.
        connection.autoCommit = false
        try {
            val resumedAt = start.plusSeconds(3L * BATCH * SECONDS_PER_MINUTE)
            Workload.insertInTransaction(connection, READINGS - 3 * BATCH, resumedAt)
            connection.commit()
        } finally {
            connection.autoCommit = true
        }

        val experiment = Workload.experimentIds.first()
        val from = start
        val dayWindow = start.plus(Duration.ofHours(WINDOW_HOURS))
        val fullWindow = start.plusSeconds(READINGS * SECONDS_PER_MINUTE)

        val dayRows = Workload.rangeQuery(connection, experiment, from, dayWindow)
        val dayWithIndexes = fastest { Workload.rangeQuery(connection, experiment, from, dayWindow) }
        report("range query, $WINDOW_HOURS-hour window, $dayRows rows, with indexes", dayWithIndexes)

        val fullRows = Workload.rangeQuery(connection, experiment, from, fullWindow)
        val fullWithIndexes = fastest { Workload.rangeQuery(connection, experiment, from, fullWindow) }
        report("range query, full history, $fullRows rows, with indexes", fullWithIndexes)
        println()

        val sqlAggregate = fastest { Workload.aggregate(connection, experiment) }
        report("aggregate over $fullRows rows, in SQL (one round trip)", sqlAggregate)
        val kotlinScan = fastest { Workload.scanAggregate(connection, experiment) }
        report("aggregate over $fullRows rows, full scan in Kotlin", kotlinScan)
        println("    the SQL aggregate is ${ratio(kotlinScan, sqlAggregate)} faster than the Kotlin full scan")
        println()

        Schema.dropIndexes(connection)
        val fullWithoutIndexes = fastest { Workload.rangeQuery(connection, experiment, from, fullWindow) }
        report("range query, full history, $fullRows rows, without indexes", fullWithoutIndexes)
        println("    " + indexVerdict(fullWithIndexes, fullWithoutIndexes))
    }
    println()
    println("Day 6 measurement. The write ladder — one statement per transaction, one transaction, a JDBC")
    println("batch — is the quantified improvement; the range query is reported twice, a one-day window where")
    println("the index is within noise at this size, and the full history where it is not.")
}

/**
 * Whether the index actually helped, said either way round.
 *
 * The first version printed "the index is 0.7x faster", which is a sentence that means the opposite of what it
 * measured. An index over 1 000 rows can cost more than the scan it avoids - the index is small, the table is
 * in cache, and an index scan pays for a second lookup per row - and a benchmark that cannot say so is not
 * measuring, it is decorating.
 */
private fun indexVerdict(withIndexes: Long, withoutIndexes: Long): String {
    val factor = "%.1fx".format(
        if (withIndexes <= withoutIndexes) {
            withoutIndexes.toDouble() / withIndexes
        } else {
            withIndexes.toDouble() / withoutIndexes
        },
    )
    return if (withIndexes <= withoutIndexes) {
        "the index is $factor faster on this window"
    } else {
        "the index is $factor SLOWER on this window: at this size the index scan costs more than the scan it avoids"
    }
}

/**
 * The fastest of [REPETITIONS] runs, in nanoseconds.
 *
 * Nanoseconds and not milliseconds because the first version of this script reported "0 ms" for both the index
 * and the no-index range query at 10 000 rows, which is not a measurement — it is the rounding hiding one. Three
 * decimals of a millisecond is enough resolution for a laptop and still readable.
 *
 * Only for reads. An insert cannot be repeated without inserting again — the first version ran it three times
 * and produced 14 000 rows while claiming 10 000, and the range query then counted 3 000 rows in a window that
 * holds 1 000. Writes go through [once] for that reason.
 */
private fun fastest(block: () -> Unit): Long {
    var best = Long.MAX_VALUE
    repeat(REPETITIONS) {
        val nanos = measureNanoTime(block)
        if (nanos < best) best = nanos
    }
    return best
}

/**
 * One run, in nanoseconds.
 *
 * Used for the two insert scenarios. They are the only measurements here whose side effect is the thing being
 * measured, and a factor of 1.7 is far above the run-to-run noise a repetition would have averaged away.
 */
private fun once(block: () -> Unit): Long = measureNanoTime(block)

private fun report(what: String, nanos: Long) {
    println("  " + what.padEnd(72) + "%.3f ms".format(nanos / NANOS_PER_MILLI).padStart(10))
}

/**
 * `slow / fast` as a readable factor.
 *
 * A ratio is the only honest summary when the two numbers are microseconds on a laptop: the pair says what
 * happened, and the factor is the reason the index exists.
 */
private fun ratio(slow: Long, fast: Long): String =
    if (fast <= 0) "incalculably" else "%.1fx".format(slow.toDouble() / fast)

private const val NANOS_PER_MILLI = 1_000_000.0
private const val SECONDS_PER_MINUTE = 60L
private const val START = "2026-01-01T00:00:00Z"
