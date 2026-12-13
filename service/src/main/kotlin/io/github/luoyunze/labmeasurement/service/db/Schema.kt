package io.github.luoyunze.labmeasurement.service.db

import java.sql.Connection

/**
 * Applies `schema.sql` to a connection.
 *
 * The file is split on `;` here rather than executed with H2's `RUNSCRIPT`, for one reason: `RUNSCRIPT`
 * needs the path inside the JDBC URL, and then the schema lives in two places (the file and the URL) and
 * the test URL and the runtime URL can drift. Reading the resource means both use the same statements.
 *
 * Comment lines are stripped before splitting, because a `--` line at the top of the file would otherwise
 * travel with the first statement and H2 would reject the leading text.
 */
object Schema {

    private const val RESOURCE = "/schema.sql"

    fun apply(connection: Connection) {
        val script = readScript()
        connection.createStatement().use { statement ->
            statementsOf(script).forEach { sql -> statement.execute(sql) }
        }
    }

    private fun readScript(): String =
        Schema::class.java.getResourceAsStream(RESOURCE)?.bufferedReader()?.use { it.readText() }
            ?: error("$RESOURCE is missing from the service resources")

    private fun statementsOf(script: String): List<String> =
        script
            .lineSequence()
            .filterNot { it.trimStart().startsWith("--") }
            .joinToString("\n")
            .split(";")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
}
