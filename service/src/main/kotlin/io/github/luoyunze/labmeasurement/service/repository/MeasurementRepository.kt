package io.github.luoyunze.labmeasurement.service.repository

import io.github.luoyunze.labmeasurement.domain.ExperimentId
import io.github.luoyunze.labmeasurement.domain.Measurement
import io.github.luoyunze.labmeasurement.domain.MeasurementId
import io.github.luoyunze.labmeasurement.domain.MeasurementUnit
import io.github.luoyunze.labmeasurement.domain.Stats
import io.github.luoyunze.labmeasurement.service.db.Database
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/**
 * Readings, in plain JDBC.
 *
 * The one interesting part is [query]: the contract allows five optional filters in any combination, and
 * building that with string concatenation of values would be the textbook injection. The SQL text is chosen
 * from fixed fragments; only the values are bound. `?tag=` is an `EXISTS` subquery rather than a join,
 * because a join would return the same reading once per matching tag row and the caller would see
 * duplicates the contract never mentions.
 *
 * Tags are fetched in a second query for the rows just read, not one query per row: a list of a thousand
 * readings would otherwise be a thousand and one round trips.
 */
class MeasurementRepository(private val database: Database) {

    fun insert(measurement: Measurement) {
        database.transaction { connection ->
            connection.prepareStatement(INSERT).use { statement ->
                statement.bind(measurement)
                statement.executeUpdate()
            }
            insertTags(connection, measurement)
        }
    }

    /**
     * Inserts many readings in one transaction.
     *
     * All or nothing is the right shape here: a batch that half-succeeded would report `accepted` for rows
     * the caller cannot see and would leave the caller unable to retry without duplicating the ones that
     * did land. Per-item rejection (400 for one bad reading, stored for the rest) is decided before this
     * method is called, in the service layer, one item at a time.
     */
    fun insertAll(measurements: List<Measurement>) {
        if (measurements.isEmpty()) return
        database.transaction { connection ->
            connection.prepareStatement(INSERT).use { statement ->
                measurements.forEach { measurement ->
                    statement.bind(measurement)
                    statement.addBatch()
                }
                statement.executeBatch()
            }
            measurements.forEach { measurement -> insertTags(connection, measurement) }
        }
    }

    fun findById(id: MeasurementId): Measurement? = database.withConnection { connection ->
        val stored = connection.prepareStatement(SELECT_BY_ID).use { statement ->
            statement.setString(1, id.value)
            statement.executeQuery().use { rows -> if (rows.next()) readRow(rows) else null }
        }
        // Read the tags after the row result set is closed, not inside it: H2 will usually tolerate a
        // second statement on the same connection, but "usually" is not a property to build on.
        stored?.copy(tags = tagsOf(connection, id.value))
    }

    /** Returns whether a row was actually deleted; §5.7 turns `false` into a 404, not a silent 204. */
    fun delete(id: MeasurementId): Boolean =
        database.withConnection { connection ->
            connection.prepareStatement(DELETE).use { statement ->
                statement.setString(1, id.value)
                statement.executeUpdate() > 0
            }
        }

    /**
     * The list behind `GET /measurements`.
     *
     * `limit` is applied by the database, after ordering, so the caller gets the first N of the window
     * rather than N arbitrary rows sorted afterwards.
     */
    fun query(
        experimentId: ExperimentId? = null,
        from: Instant? = null,
        to: Instant? = null,
        tag: String? = null,
        limit: Int = DEFAULT_LIMIT,
    ): List<Measurement> = database.withConnection { connection ->
        val sql = StringBuilder(SELECT_PREFIX)
        val values = mutableListOf<Any>()
        experimentId?.let { sql.append(AND_EXPERIMENT); values += UUID.fromString(it.value) }
        from?.let { sql.append(AND_FROM); values += Timestamp.from(it) }
        to?.let { sql.append(AND_TO); values += Timestamp.from(it) }
        tag?.let { sql.append(AND_TAG); values += it }
        sql.append(ORDER_AND_LIMIT)
        values += limit

        connection.prepareStatement(sql.toString()).use { statement ->
            values.forEachIndexed { offset, value -> statement.setObject(offset + 1, value) }
            statement.executeQuery().use { rows ->
                val readings = buildList { while (rows.next()) add(readRow(rows)) }
                attachTags(connection, readings)
            }
        }
    }

    /**
     * `GET /experiments/{id}/stats`, computed by the database in one round trip.
     *
     * `STDDEV_POP`, not `STDDEV_SAMP`: §5.6 asks for the population formula, and the difference is a
     * factor that only shows up on small data — exactly the data a lab has.
     */
    fun stats(experimentId: ExperimentId): Stats =
        database.withConnection { connection ->
            connection.prepareStatement(STATS).use { statement ->
                statement.setObject(1, UUID.fromString(experimentId.value))
                statement.executeQuery().use { rows ->
                    rows.next()
                    val count = rows.getInt("total")
                    if (count == 0) {
                        Stats.EMPTY
                    } else {
                        Stats(
                            count = count,
                            min = rows.nullableDouble("lowest"),
                            max = rows.nullableDouble("highest"),
                            mean = rows.nullableDouble("average"),
                            stdDev = rows.nullableDouble("deviation"),
                        )
                    }
                }
            }
        }

    private fun insertTags(connection: Connection, measurement: Measurement) {
        if (measurement.tags.isEmpty()) return
        connection.prepareStatement(INSERT_TAG).use { statement ->
            measurement.tags.forEach { tag ->
                statement.setString(1, measurement.id.value)
                statement.setString(2, tag)
                statement.addBatch()
            }
            statement.executeBatch()
        }
    }

    private fun tagsOf(connection: Connection, measurementId: String): List<String> =
        connection.prepareStatement(SELECT_TAGS).use { statement ->
            statement.setString(1, measurementId)
            statement.executeQuery().use { rows ->
                buildList { while (rows.next()) add(rows.getString("tag")) }
            }
        }

    /** One extra query for the whole page, rather than one per reading. */
    private fun attachTags(connection: Connection, readings: List<Measurement>): List<Measurement> {
        if (readings.isEmpty()) return readings
        val placeholders = readings.joinToString(", ") { "?" }
        val sql = "SELECT measurement_id, tag FROM measurement_tag WHERE measurement_id IN ($placeholders) ORDER BY tag"
        val tags = HashMap<String, MutableList<String>>()
        connection.prepareStatement(sql).use { statement ->
            readings.forEachIndexed { offset, reading -> statement.setString(offset + 1, reading.id.value) }
            statement.executeQuery().use { rows ->
                while (rows.next()) {
                    tags.getOrPut(rows.getString("measurement_id")) { mutableListOf() } += rows.getString("tag")
                }
            }
        }
        return readings.map { reading -> reading.copy(tags = tags[reading.id.value].orEmpty()) }
    }

    // JDBC parameter positions, in the order INSERT lists its columns — the same reasoning as the experiment
    // bind above: seven constants that only make sense read together.
    @Suppress("MagicNumber")
    private fun PreparedStatement.bind(measurement: Measurement) {
        setObject(1, UUID.fromString(measurement.id.value))
        setObject(2, UUID.fromString(measurement.experimentId.value))
        setTimestamp(3, Timestamp.from(measurement.recordedAt))
        setDouble(4, measurement.value)
        setString(5, measurement.unit.name)
        setString(6, measurement.sensorId)
        setString(7, measurement.operator)
    }

    private fun readRow(rows: ResultSet): Measurement = Measurement(
        id = MeasurementId(rows.getString("id")),
        experimentId = ExperimentId(rows.getString("experiment_id")),
        recordedAt = rows.getTimestamp("recorded_at").toInstant(),
        value = rows.getDouble("reading_value"),
        unit = MeasurementUnit.valueOf(rows.getString("unit")),
        sensorId = rows.getString("sensor_id"),
        tags = emptyList(),
        operator = rows.getString("measured_by"),
    )

    private fun ResultSet.nullableDouble(column: String): Double? {
        val value = getDouble(column)
        return if (wasNull()) null else value
    }

    companion object {
        /** §4: `limit` defaults to 100 when the caller says nothing. */
        const val DEFAULT_LIMIT: Int = 100

        private const val SELECT_PREFIX =
            "SELECT id, experiment_id, recorded_at, reading_value, unit, sensor_id, measured_by " +
                "FROM measurement WHERE 1 = 1"
        private const val AND_EXPERIMENT = " AND experiment_id = ?"
        private const val AND_FROM = " AND recorded_at >= ?"
        private const val AND_TO = " AND recorded_at < ?"
        private const val AND_TAG =
            " AND EXISTS (SELECT 1 FROM measurement_tag t WHERE t.measurement_id = measurement.id AND t.tag = ?)"
        private const val ORDER_AND_LIMIT = " ORDER BY recorded_at ASC, id ASC LIMIT ?"

        private const val INSERT =
            "INSERT INTO measurement (id, experiment_id, recorded_at, reading_value, unit, sensor_id, measured_by) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?)"
        private const val INSERT_TAG =
            "INSERT INTO measurement_tag (measurement_id, tag) VALUES (?, ?)"
        private const val SELECT_BY_ID =
            "SELECT id, experiment_id, recorded_at, reading_value, unit, sensor_id, measured_by " +
                "FROM measurement WHERE id = ?"
        private const val SELECT_TAGS =
            "SELECT tag FROM measurement_tag WHERE measurement_id = ? ORDER BY tag"
        private const val DELETE = "DELETE FROM measurement WHERE id = ?"
        private const val STATS =
            "SELECT COUNT(*) AS total, MIN(reading_value) AS lowest, MAX(reading_value) AS highest, " +
                "AVG(reading_value) AS average, STDDEV_POP(reading_value) AS deviation " +
                "FROM measurement WHERE experiment_id = ?"
    }
}
