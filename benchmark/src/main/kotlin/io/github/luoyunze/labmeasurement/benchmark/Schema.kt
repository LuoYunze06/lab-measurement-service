package io.github.luoyunze.labmeasurement.benchmark

import java.sql.Connection

/**
 * The two versions of the table the benchmark compares.
 *
 * The DDL is a copy of `service/src/main/resources/schema.sql` and it is a copy on purpose. The experiment has
 * to be able to drop the indexes and run the same queries again; the real schema is a resource owned by the
 * service, and asking the service to serve a version of itself without its own indexes would be a worse lie
 * than a fifty-line duplicate that only this module reads.
 *
 * Column names match the service (`reading_value`, `measured_by`) so that the row width — and therefore the
 * index size — is the same width the real queries pay for.
 */
object Schema {

    /** Three indexes: by time, by experiment, and the tag join. */
    const val WITH_INDEXES = """
        CREATE TABLE experiment (
            id VARCHAR(36) PRIMARY KEY,
            name VARCHAR(120) NOT NULL,
            description VARCHAR(500),
            created_at TIMESTAMP WITH TIME ZONE NOT NULL
        );
        CREATE TABLE measurement (
            id VARCHAR(36) PRIMARY KEY,
            experiment_id VARCHAR(36) NOT NULL,
            reading_value DOUBLE PRECISION NOT NULL,
            unit VARCHAR(16) NOT NULL,
            sensor_id VARCHAR(64),
            measured_by VARCHAR(64),
            recorded_at TIMESTAMP WITH TIME ZONE NOT NULL
        );
        CREATE TABLE tag (
            measurement_id VARCHAR(36) NOT NULL,
            tag VARCHAR(32) NOT NULL
        );
        CREATE INDEX idx_measurement_time ON measurement (recorded_at);
        CREATE INDEX idx_measurement_exp ON measurement (experiment_id, recorded_at);
        CREATE INDEX idx_tag ON tag (tag, measurement_id);
    """

    /**
     * Runs a `;`-separated script. H2's `RUNSCRIPT` wants a file, and there is no file here.
     *
     * There is deliberately no second copy of the DDL without the indexes: this one is applied once, and
     * [dropIndexes] removes the three indexes afterwards, so the unindexed state is produced by changing one
     * thing rather than by maintaining two scripts that must stay identical everywhere else.
     */
    fun apply(connection: Connection, script: String) {
        connection.createStatement().use { statement ->
            script.split(';').map { it.trim() }.filter { it.isNotEmpty() }.forEach(statement::execute)
        }
    }

    /** Drops the three indexes, so the same database can answer the without-indexes questions. */
    fun dropIndexes(connection: Connection) {
        listOf("idx_measurement_time", "idx_measurement_exp", "idx_tag").forEach { name ->
            connection.createStatement().use { it.execute("DROP INDEX IF EXISTS $name") }
        }
    }
}
