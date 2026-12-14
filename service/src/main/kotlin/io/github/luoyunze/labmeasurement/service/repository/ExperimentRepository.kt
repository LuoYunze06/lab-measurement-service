package io.github.luoyunze.labmeasurement.service.repository

import io.github.luoyunze.labmeasurement.domain.Experiment
import io.github.luoyunze.labmeasurement.domain.ExperimentId
import io.github.luoyunze.labmeasurement.service.db.Database
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Timestamp
import java.util.UUID

/**
 * Experiments, in plain JDBC.
 *
 * No ORM: the queries are four lines each, an ORM would add a dependency, a mapping layer and a session
 * lifecycle to save those four lines, and in a defence "where does this SQL come from" is a question a
 * prepared statement answers in one sentence.
 *
 * Every method takes and returns domain types. The DTO and the row are different things on purpose: the row
 * can hold nulls where the domain has already decided what absence means.
 */
class ExperimentRepository(private val database: Database) {

    fun insert(experiment: Experiment) {
        database.withConnection { connection ->
            connection.prepareStatement(INSERT).use { statement ->
                statement.bind(experiment)
                statement.executeUpdate()
            }
        }
    }

    fun findById(id: ExperimentId): Experiment? =
        database.withConnection { connection ->
            connection.prepareStatement(SELECT_BY_ID).use { statement ->
                statement.setObject(1, UUID.fromString(id.value))
                statement.executeQuery().use { rows -> if (rows.next()) read(rows) else null }
            }
        }

    fun exists(id: ExperimentId): Boolean = findById(id) != null

    /** Newest first, ties broken by id so two experiments created in the same millisecond keep an order. */
    fun findAll(): List<Experiment> =
        database.withConnection { connection ->
            connection.prepareStatement(SELECT_ALL).use { statement ->
                statement.executeQuery().use { rows ->
                    buildList { while (rows.next()) add(read(rows)) }
                }
            }
        }

    // The numbers are JDBC parameter positions, in the order INSERT lists its columns. Naming them would add
    // four constants that must be renumbered together whenever the list changes — a place for a silent
    // off-by-one, not a defence against one.
    @Suppress("MagicNumber")
    private fun PreparedStatement.bind(experiment: Experiment) {
        setObject(1, UUID.fromString(experiment.id.value))
        setString(2, experiment.name)
        setString(3, experiment.description)
        setTimestamp(4, Timestamp.from(experiment.createdAt))
    }

    private fun read(rows: ResultSet): Experiment = Experiment(
        id = ExperimentId(rows.getObject("id", UUID::class.java).toString()),
        name = rows.getString("name"),
        description = rows.getString("description"),
        createdAt = rows.getTimestamp("created_at").toInstant(),
    )

    private companion object {
        const val INSERT =
            "INSERT INTO experiment (id, name, description, created_at) VALUES (?, ?, ?, ?)"
        const val SELECT_BY_ID =
            "SELECT id, name, description, created_at FROM experiment WHERE id = ?"
        const val SELECT_ALL =
            "SELECT id, name, description, created_at FROM experiment ORDER BY created_at DESC, id ASC"
    }
}
