package io.github.luoyunze.labmeasurement

import io.github.luoyunze.labmeasurement.service.api.ApiServer
import io.github.luoyunze.labmeasurement.service.db.Database
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty

/**
 * The process.
 *
 * Two lines of work before the port opens: apply the schema, then build the server. `migrate()` is
 * idempotent (every statement in schema.sql is `IF NOT EXISTS`), so starting the service twice is not an
 * event and a crashed run leaves nothing to clean up by hand.
 *
 * Bound to `0.0.0.0` rather than `127.0.0.1`: the contract's development address is the loopback one, but
 * a container has its own loopback and would be unreachable from the host. Binding wide and documenting it
 * costs nothing; discovering it on Day 6 costs an afternoon.
 */
private const val PORT: Int = 8080

fun main() {
    val database = Database(Database.RUNTIME_URL)
    database.migrate()

    embeddedServer(Netty, port = PORT, host = "0.0.0.0") {
        ApiServer(database).install(this)
    }.start(wait = true)
}
