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
 *
 * The port comes from `PORT` when it is set. That is not a feature for its own sake: the integration tests
 * start a real server beside whatever else is running on the machine, and a fixed 8080 makes them fail for
 * a reason that has nothing to do with the code. The default stays 8080, so the development address in
 * `docs/cli.md` is still the truth.
 */
private const val DEFAULT_PORT: Int = 8080

private const val PORT_VARIABLE = "PORT"

private const val LOWEST_PORT: Int = 1
private const val HIGHEST_PORT: Int = 65535

fun main() {
    val database = Database(Database.RUNTIME_URL)
    database.migrate()

    embeddedServer(Netty, port = port(), host = "0.0.0.0") {
        ApiServer(database).install(this)
    }.start(wait = true)
}

/**
 * `PORT` when it holds a usable number, 8080 otherwise.
 *
 * A malformed `PORT` falls back rather than refusing to start. Refusing would be defensible, but the value
 * is set by whoever launches the process, and "the service did not start because an environment variable
 * had a typo" is a worse failure than "it started on 8080". Taking the map as a parameter is what lets the
 * test cover the malformed cases without setting a real environment variable.
 */
internal fun port(environment: Map<String, String> = System.getenv()): Int =
    environment[PORT_VARIABLE]?.toIntOrNull()?.takeIf { it in LOWEST_PORT..HIGHEST_PORT } ?: DEFAULT_PORT
