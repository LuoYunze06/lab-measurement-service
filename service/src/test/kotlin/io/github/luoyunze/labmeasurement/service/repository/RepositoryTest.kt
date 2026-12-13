package io.github.luoyunze.labmeasurement.service.repository

import io.github.luoyunze.labmeasurement.domain.Experiment
import io.github.luoyunze.labmeasurement.domain.ExperimentId
import io.github.luoyunze.labmeasurement.domain.Measurement
import io.github.luoyunze.labmeasurement.domain.MeasurementUnit
import io.github.luoyunze.labmeasurement.domain.Outcome
import io.github.luoyunze.labmeasurement.service.db.Database
import java.sql.Timestamp
import java.time.Duration
import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/**
 * The schema and the repositories, against an in-memory H2.
 *
 * These are integration tests in the honest sense: real SQL, real constraints, real indexes. A repository
 * tested against a fake would prove that the fake implements my assumptions, which is the part that is never
 * in doubt.
 *
 * Each test gets its own database name, because H2 keeps a named in-memory database alive after the last
 * connection closes (`DB_CLOSE_DELAY=-1`); sharing one name between tests would make them order-dependent.
 */
class RepositoryTest {

    private lateinit var database: Database
    private lateinit var experiments: ExperimentRepository
    private lateinit var measurements: MeasurementRepository

    private val clock: Instant = Instant.parse("2026-12-13T09:00:00Z")

    @BeforeEach
    fun freshDatabase() {
        database = Database.inMemory("repo-" + UUID.randomUUID())
        database.migrate()
        experiments = ExperimentRepository(database)
        measurements = MeasurementRepository(database)
    }

    private fun experiment(name: String = "Tensile run 4"): Experiment =
        (Experiment.create(name, "strain to failure", clock) as Outcome.Success).value

    private fun reading(
        experimentId: ExperimentId,
        value: Double = 12.5,
        at: Instant = clock,
        tags: List<String> = emptyList(),
    ): Measurement = (
        Measurement.create(
            experimentId = experimentId,
            value = value,
            unit = MeasurementUnit.CELSIUS,
            sensorId = "t1",
            operator = "chenliyi-cly",
            tags = tags,
            recordedAt = at,
            now = clock.plus(Duration.ofDays(1)),
        ) as Outcome.Success
        ).value

    @Test
    fun `an experiment round-trips through the schema`() {
        val stored = experiment()
        experiments.insert(stored)

        val read = experiments.findById(stored.id)
        assertNotNull(read)
        assertEquals(stored, read)
        assertTrue(experiments.exists(stored.id))
    }

    @Test
    fun `experiments are listed newest first`() {
        val older = experiment("older")
        val newer = (Experiment.create("newer", null, clock.plusSeconds(60)) as Outcome.Success).value
        experiments.insert(older)
        experiments.insert(newer)

        assertEquals(listOf("newer", "older"), experiments.findAll().map { it.name })
    }

    @Test
    fun `a reading keeps its tags, sorted, and reads back identical`() {
        val parent = experiment()
        experiments.insert(parent)
        val stored = reading(parent.id, tags = listOf("run2", "run1"))
        measurements.insert(stored)

        val read = measurements.findById(stored.id)
        assertNotNull(read)
        assertEquals(listOf("run1", "run2"), read!!.tags)
        assertEquals(stored.value, read.value)
        assertEquals(stored.unit, read.unit)
        assertEquals(stored.recordedAt, read.recordedAt)
    }

    @Test
    fun `a reading for an unknown experiment is refused by the database`() {
        val orphan = reading(ExperimentId(UUID.randomUUID().toString()))

        assertThrows<Exception> { measurements.insert(orphan) }
        assertEquals(emptyList<Measurement>(), measurements.query())
    }

    @Test
    fun `the time window is half open`() {
        val parent = experiment()
        experiments.insert(parent)
        val base = clock
        val before = reading(parent.id, 1.0, base.minusSeconds(1))
        val atStart = reading(parent.id, 2.0, base)
        val inWindow = reading(parent.id, 3.0, base.plusSeconds(1))
        val atEnd = reading(parent.id, 4.0, base.plusSeconds(2))
        listOf(before, atStart, inWindow, atEnd).forEach { measurements.insert(it) }

        val window = measurements.query(from = base, to = base.plusSeconds(2))

        assertEquals(listOf(2.0, 3.0), window.map { it.value })
    }

    @Test
    fun `a tag filter returns one row per reading, not one per tag row`() {
        val parent = experiment()
        experiments.insert(parent)
        // Distinct timestamps are not decoration here. Ordering is by recorded_at and then by id, and ids
        // are random UUIDs, so three readings written at the same instant come back in an order decided by
        // their UUIDs. This test passed on Windows and failed on the Linux runner for exactly that reason:
        // it was asserting an order the contract never promises. Equal timestamps have no defined order
        // beyond "stable", and a test must not turn "stable" into "the order I inserted them in".
        val both = reading(parent.id, 1.0, clock.plusSeconds(1), tags = listOf("run1", "run2"))
        val onlyOne = reading(parent.id, 2.0, clock.plusSeconds(2), tags = listOf("run1"))
        val none = reading(parent.id, 3.0, clock.plusSeconds(3), tags = listOf("other"))
        listOf(both, onlyOne, none).forEach { measurements.insert(it) }

        val tagged = measurements.query(tag = "run1")

        assertEquals(listOf(1.0, 2.0), tagged.map { it.value })
    }

    @Test
    fun `an experiment filter excludes other experiments`() {
        val first = experiment("first")
        val second = experiment("second")
        experiments.insert(first)
        experiments.insert(second)
        measurements.insert(reading(first.id, 1.0))
        measurements.insert(reading(second.id, 2.0))

        assertEquals(listOf(1.0), measurements.query(experimentId = first.id).map { it.value })
    }

    @Test
    fun `limit applies after ordering, keeping the earliest readings`() {
        val parent = experiment()
        experiments.insert(parent)
        (1..5).forEach { index -> measurements.insert(reading(parent.id, index.toDouble(), clock.plusSeconds(index.toLong()))) }

        val limited = measurements.query(experimentId = parent.id, limit = 2)

        assertEquals(listOf(1.0, 2.0), limited.map { it.value })
    }

    @Test
    fun `deleting a reading removes its tags with it`() {
        val parent = experiment()
        experiments.insert(parent)
        val stored = reading(parent.id, tags = listOf("run1"))
        measurements.insert(stored)

        assertTrue(measurements.delete(stored.id))
        assertNull(measurements.findById(stored.id))
        assertFalse(measurements.delete(stored.id))
        assertEquals(emptyList<Measurement>(), measurements.query(tag = "run1"))
    }

    @Test
    fun `an experiment without readings aggregates to nulls, not zeros`() {
        val parent = experiment()
        experiments.insert(parent)

        val stats = measurements.stats(parent.id)

        assertEquals(0, stats.count)
        assertNull(stats.min)
        assertNull(stats.max)
        assertNull(stats.mean)
        assertNull(stats.stdDev)
    }

    @Test
    fun `the aggregate uses the population standard deviation`() {
        val parent = experiment()
        experiments.insert(parent)
        listOf(2.0, 4.0, 4.0, 4.0, 5.0, 5.0, 7.0, 9.0).forEach { value ->
            measurements.insert(reading(parent.id, value))
        }

        val stats = measurements.stats(parent.id)

        assertEquals(8, stats.count)
        assertEquals(2.0, stats.min!!, 1e-9)
        assertEquals(9.0, stats.max!!, 1e-9)
        assertEquals(5.0, stats.mean!!, 1e-9)
        // Population sigma of that textbook sample is exactly 2; the sample formula would give 2.13809…
        assertEquals(2.0, stats.stdDev!!, 1e-9)
    }

    @Test
    fun `a batch insert is atomic`() {
        val parent = experiment()
        experiments.insert(parent)
        val valid = reading(parent.id, 1.0, tags = listOf("run1"))
        val orphan = reading(ExperimentId(UUID.randomUUID().toString()), 2.0)

        assertThrows<Exception> { measurements.insertAll(listOf(valid, orphan)) }
        assertEquals(emptyList<Measurement>(), measurements.query())
    }

    /**
     * The case the batch test above cannot reach: a failure that is not a `SQLException`.
     *
     * C caught this in review. `Database.transaction` used to roll back only on `SQLException`, and the
     * `finally` restored `autoCommit = true` — which the JDBC spec defines as *committing* an open
     * transaction. A row written and then followed by an `IllegalStateException` would have been committed.
     * This test inserts through the transaction's own connection on purpose: a repository call opens its own
     * connection and would commit independently, hiding the bug it is supposed to expose.
     */
    @Test
    fun `a non-SQL failure inside a transaction also rolls back`() {
        val stored = experiment()

        assertThrows<IllegalStateException> {
            database.transaction { connection ->
                connection.prepareStatement(
                    "INSERT INTO experiment (id, name, description, created_at) VALUES (?, ?, ?, ?)",
                ).use { statement ->
                    statement.setObject(1, UUID.fromString(stored.id.value))
                    statement.setString(2, stored.name)
                    statement.setString(3, stored.description)
                    statement.setTimestamp(4, Timestamp.from(stored.createdAt))
                    statement.executeUpdate()
                }
                throw IllegalStateException("a failure the SQL layer never sees")
            }
        }

        assertEquals(emptyList<Experiment>(), experiments.findAll())
    }
}
