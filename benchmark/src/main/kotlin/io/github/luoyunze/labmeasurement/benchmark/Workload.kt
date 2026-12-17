@file:Suppress("MagicNumber")
// Numbers are the subject here, not an accident. A JDBC statement's parameter positions are 1 to 7 by the
// driver's own definition, the workload's 60 seconds and 10 sensors are the shape of the data being measured,
// and a reading is divided by 10 to get a plausible temperature. Naming each of them would produce
// JDBC_PARAM_EXPERIMENT_OF_ROW and make the SQL harder to check against the table it addresses. The service
// takes the same exception for the same reason, one helper at a time.

package io.github.luoyunze.labmeasurement.benchmark

import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/**
 * The six things worth timing, each as a plain JDBC loop.
 *
 * No abstraction over the driver, no connection pool and no service in the middle: the point is to change one
 * thing at a time (indexes, transaction boundaries) and read a number. Every function takes a [Connection] so
 * that the caller decides whether a transaction is open — which is precisely the difference between the first
 * two.
 */
object Workload {

    /** Two experiments over 10 000 readings is the 5 000-row aggregate the plan asks for. */
    const val EXPERIMENT_COUNT = 2

    /** One insert per statement, each one its own transaction. The naive shape. */
    fun insertOneByOne(connection: Connection, count: Int, start: Instant): Int {
        connection.prepareStatement(INSERT).use { statement ->
            repeat(count) { index ->
                bind(statement, start.plusSeconds(index.toLong() * SECONDS_BETWEEN_READINGS), index)
                statement.executeUpdate()
            }
        }
        return count
    }

    /**
     * The same inserts inside one transaction, committed by the caller.
     *
     * The caller owns `autoCommit` and the commit because that is exactly what is being measured: the inserts
     * are identical to [insertOneByOne] and only the transaction boundary moved.
     */
    fun insertInTransaction(connection: Connection, count: Int, start: Instant): Int {
        connection.prepareStatement(INSERT).use { statement ->
            repeat(count) { index ->
                bind(statement, start.plusSeconds(index.toLong() * SECONDS_BETWEEN_READINGS), index)
                statement.executeUpdate()
            }
        }
        return count
    }

    /**
     * The same inserts through `addBatch` / `executeBatch`, inside one transaction.
     *
     * This is the shape `MeasurementRepository.insertAll` actually uses, and the third rung of the write
     * ladder the harness reports: one statement per transaction, one transaction, one batch. Each step moves
     * one decision — commit timing, then statement round trips — so the numbers can say which decision bought
     * what, rather than bundling them into a single "fast because it is".
     */
    fun insertBatch(connection: Connection, count: Int, start: Instant): Int {
        connection.prepareStatement(INSERT).use { statement ->
            repeat(count) { index ->
                bind(statement, start.plusSeconds(index.toLong() * SECONDS_BETWEEN_READINGS), index)
                statement.addBatch()
            }
            statement.executeBatch()
        }
        return count
    }

    /** A one-day window over one experiment: the query `GET /measurements` becomes. */
    fun rangeQuery(connection: Connection, experimentId: String, from: Instant, to: Instant): Int {
        connection.prepareStatement(RANGE).use { statement ->
            statement.setString(1, experimentId)
            statement.setTimestamp(2, Timestamp.from(from))
            statement.setTimestamp(3, Timestamp.from(to))
            statement.executeQuery().use { rows ->
                var seen = 0
                while (rows.next()) seen += 1
                return seen
            }
        }
    }

    /** The aggregate `GET /experiments/{id}/stats` becomes. Population deviation, as the contract says. */
    fun aggregate(connection: Connection, experimentId: String): Double? {
        connection.prepareStatement(AGGREGATE).use { statement ->
            statement.setString(1, experimentId)
            statement.executeQuery().use { rows ->
                rows.next()
                return if (rows.getInt("n") == 0) null else rows.getDouble("mean")
            }
        }
    }

    /**
     * The same mean, computed the slow way: every reading of one experiment is pulled back and summed in
     * Kotlin. The SQL [aggregate] answers count, min, max, mean and deviation in one round trip; this one
     * ships the whole column and only works out the mean, so it is being given the easier job and still
     * expected to lose. The comparison is about the data movement, not the arithmetic.
     */
    fun scanAggregate(connection: Connection, experimentId: String): Double? {
        connection.prepareStatement("SELECT reading_value FROM measurement WHERE experiment_id = ?").use { statement ->
            statement.setString(1, experimentId)
            statement.executeQuery().use { rows ->
                var count = 0
                var sum = 0.0
                while (rows.next()) {
                    sum += rows.getDouble("reading_value")
                    count += 1
                }
                return if (count == 0) null else sum / count
            }
        }
    }

    /**
     * The experiments the readings point at.
     *
     * Deliberately fixed ids rather than random ones: the aggregate is only meaningful if the same 5000
     * readings belong to the same experiment on every run, and a benchmark whose workload changes between runs
     * is not a benchmark.
     *
     * [EXPERIMENT_COUNT] is declared above this property for a reason that cost a compile: in an object, the
     * constants and the property initialisers run in source order, so a constant used here and declared further
     * down is read before it is assigned.
     */
    val experimentIds: List<String> = (0 until EXPERIMENT_COUNT).map { "exp-row-$it" }

    fun experiments(connection: Connection, start: Instant) {
        connection.prepareStatement(
            "INSERT INTO experiment (id, name, description, created_at) VALUES (?, ?, NULL, ?)",
        ).use { statement ->
            experimentIds.forEachIndexed { index, id ->
                statement.setString(1, id)
                statement.setString(2, "benchmark $index")
                statement.setTimestamp(3, Timestamp.from(start))
                statement.executeUpdate()
            }
        }
    }

    /**
     * Fills one row.
     *
     * The experiment is chosen round-robin rather than at random so that 10 000 readings split into 5 000 and
     * 5 000: the aggregate's cost is a function of how many rows one experiment has, and a random split would
     * move that number every run.
     */
    private fun bind(statement: PreparedStatement, at: Instant, index: Int) {
        statement.setString(1, UUID.randomUUID().toString())
        statement.setString(2, experimentIds[index % experimentIds.size])
        statement.setDouble(3, index.toDouble() / 10.0)
        statement.setString(4, "CELSIUS")
        statement.setString(5, "t" + (index % SENSOR_COUNT))
        statement.setString(6, "benchmark")
        statement.setTimestamp(7, Timestamp.from(at))
    }

    private const val INSERT =
        "INSERT INTO measurement (id, experiment_id, reading_value, unit, sensor_id, measured_by, recorded_at) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?)"

    private const val RANGE =
        "SELECT id FROM measurement WHERE experiment_id = ? AND recorded_at >= ? AND recorded_at < ? " +
            "ORDER BY recorded_at ASC"

    private const val AGGREGATE =
        "SELECT COUNT(*) AS n, AVG(reading_value) AS mean, MIN(reading_value) AS low, " +
            "MAX(reading_value) AS high, STDDEV_POP(reading_value) AS deviation " +
            "FROM measurement WHERE experiment_id = ?"

    /**
     * One minute apart, so a 24-hour window is a bit over a thousand rows - and the harness prints the count it
     * read rather than a figure asserted here. Two things make the count what it is and neither is worth hiding:
     * the experiment alternates on every row, so one experiment sees half of them; and the first thousand minutes
     * carry three rows each, because all three insert scenarios write the same span (that is the point of them -
     * the same inserts, a different transaction or batch boundary).
     */
    const val SECONDS_BETWEEN_READINGS = 60L
    const val SENSOR_COUNT = 10
}
