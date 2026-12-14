package io.github.luoyunze.labmeasurement.service.db

import java.sql.Connection
import java.sql.DriverManager

/**
 * The connection factory, and the only place the JDBC URL is written.
 *
 * No pool. H2 in embedded mode opens a connection in microseconds, this service serves one lab on
 * localhost, and a pool would add a lifecycle to shut down and a dependency to justify in the defence for
 * a performance problem nobody has. What matters instead is that every connection is closed on every path,
 * which [withConnection] makes structural rather than remembered.
 *
 * `open()` is public for one case: a caller that needs a transaction across several repository calls
 * (the batch endpoint). Everything else should use [withConnection].
 */
class Database(val url: String) {

    fun open(): Connection = DriverManager.getConnection(url, USER, PASSWORD)

    /**
     * Opens, runs the block, closes — including when the block throws.
     *
     * `use` on the connection is what makes "the connection leaks on the error path" impossible to write.
     * SQL exceptions are not caught here: the HTTP layer decides what a database fault looks like to a
     * caller (a 500 with no internals), and swallowing them at this level would deny it that information.
     */
    fun <T> withConnection(block: (Connection) -> T): T = open().use(block)

    /** Creates the tables and indexes from `schema.sql`. Safe to call on every start. */
    fun migrate() {
        withConnection { connection -> Schema.apply(connection) }
    }

    /**
     * Runs the block inside a transaction: commit when it returns, roll back when it throws.
     *
     * Rolling back on `Exception` rather than on `SQLException` is deliberate and was a review finding.
     * The JDBC spec says calling `setAutoCommit(true)` while a transaction is open **commits** it, so
     * catching only SQL exceptions would let the `finally` below commit a half-written batch whenever the
     * block threw anything else — and `UUID.fromString` throwing `IllegalArgumentException` on a malformed
     * id is exactly such a case. `Error` is left alone: an `OutOfMemoryError` should take the process down
     * rather than start a rollback it cannot be trusted to finish.
     *
     * Autocommit is restored on the way out even if the rollback itself fails, because a connection that
     * leaves this method with autocommit off would silently hold a transaction open.
     */
    @Suppress("TooGenericExceptionCaught")
    fun <T> transaction(block: (Connection) -> T): T = withConnection { connection ->
        connection.autoCommit = false
        try {
            val result = block(connection)
            connection.commit()
            result
        } catch (failure: Exception) {
            connection.rollback()
            throw failure
        } finally {
            connection.autoCommit = true
        }
    }

    companion object {
        const val USER: String = "sa"
        const val PASSWORD: String = ""

        /**
         * docs/api.md runtime location; `runtime/` is in .gitignore so the database never reaches git.
         *
         * `DB_CLOSE_DELAY=-1` keeps the database open after the last connection closes. Without it H2 shuts
         * the file database down when the last connection goes, and because every repository call opens and
         * closes its own connection, that meant a shutdown and a recovery per request — a review finding,
         * and the reason a thousand-row batch took seconds instead of milliseconds.
         */
        const val RUNTIME_URL: String = "jdbc:h2:file:./runtime/lab;DB_CLOSE_DELAY=-1"

        /**
         * A named in-memory database for tests. `DB_CLOSE_DELAY=-1` keeps it alive after the last
         * connection closes, which is what lets a test open, insert through one connection and read back
         * through another.
         */
        fun inMemory(name: String): Database = Database("jdbc:h2:mem:$name;DB_CLOSE_DELAY=-1")
    }
}
