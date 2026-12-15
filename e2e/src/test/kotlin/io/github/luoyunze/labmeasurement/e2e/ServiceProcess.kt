package io.github.luoyunze.labmeasurement.e2e

import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URI
import java.nio.file.Files
import java.time.Duration
import java.time.Instant

/**
 * A real service, in a real process, on a port nobody else is using.
 *
 * The integration tests need the thing the client is supposed to talk to, and `client` is forbidden from
 * depending on `service` so the two halves cannot quietly share code. This module is the exception that proves
 * the rule works: it is the only place with both on the classpath, and it only uses them to start a process and
 * to call `execute`.
 *
 * The service is started from the **installed distribution** (`:service:installDist`), not from a classpath
 * the test built by hand, so what runs here is the artifact a user runs. The port comes from `PORT` — the
 * variable A's change added on Day 4 — which is what makes these tests runnable on a machine that already has
 * something on 8080, including CI where several jobs share a host.
 */
object ServiceProcess {

    private const val STARTUP_BUDGET_MILLIS = 60_000L
    private const val POLL_MILLIS = 250L
    private const val HTTP_OK = 200

    private var process: Process? = null
    private var directory: File? = null

    /** The address the client is pointed at, for example `http://127.0.0.1:53012`. */
    lateinit var base: String
        private set

    fun start() {
        val script = script()
        val work = Files.createTempDirectory("lab-e2e").toFile()
        directory = work
        // The service opens `./runtime/lab`, relative to its working directory, so a fresh directory per run is
        // what keeps one test run from inheriting another's experiments.
        File(work, RUNTIME_DIRECTORY).mkdirs()

        val port = ServerSocket(0).use { it.localPort }
        base = "http://127.0.0.1:$port"

        val builder = ProcessBuilder(command(script))
            .directory(work)
            .redirectErrorStream(true)
            .redirectOutput(File(work, LOG_FILE))
        builder.environment()["PORT"] = port.toString()
        builder.environment()["JAVA_HOME"] = System.getProperty("java.home")
        process = builder.start()

        awaitHealth(File(work, LOG_FILE))
    }

    fun stop() {
        val running = process
        if (running != null) {
            // Destroy the children first: on Windows the script runs under cmd.exe and killing the shell alone
            // leaves the JVM holding the port.
            running.descendants().forEach { it.destroy() }
            running.destroy()
            running.waitFor()
        }
        directory?.deleteRecursively()
        process = null
    }

    /**
     * `installDist` writes `bin/service` and `bin/service.bat` on every platform; which one runs is the only
     * thing the operating system decides.
     */
    private fun script(): File {
        val bin = File(requireNotNull(System.getProperty("e2e.service.bin")) { "e2e.service.bin is not set" })
        val name = if (System.getProperty("os.name").startsWith("Windows")) "service.bat" else "service"
        val script = File(bin, name)
        check(script.isFile) { "the installed service script is missing: $script" }
        return script
    }

    private fun command(script: File): List<String> =
        if (System.getProperty("os.name").startsWith("Windows")) {
            listOf("cmd.exe", "/c", script.absolutePath)
        } else {
            listOf(script.absolutePath)
        }

    /**
     * Polls `/health` until it answers, and reports the service's own log when it never does.
     *
     * Polling rather than sleeping for a fixed time: a read timeout on a socket is the only honest signal that
     * the port is open, and a fixed sleep is either too short on CI or too slow on a laptop. The log is included
     * because "the service did not start" without its output is a test failure that costs an afternoon.
     */
    private fun awaitHealth(log: File) {
        val deadline = Instant.now().plus(Duration.ofMillis(STARTUP_BUDGET_MILLIS))
        while (Instant.now().isBefore(deadline)) {
            if (healthAnswers()) return
            val running = process
            if (running != null && !running.isAlive) {
                error("the service exited before answering: $base\n${log.readText()}")
            }
            Thread.sleep(POLL_MILLIS)
        }
        error("the service did not answer $base/health in time\n${log.readText()}")
    }

    private fun healthAnswers(): Boolean = runCatching {
        val connection = URI("$base/health").toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = POLL_MILLIS.toInt()
        connection.readTimeout = POLL_MILLIS.toInt()
        try {
            connection.responseCode == HTTP_OK
        } finally {
            connection.disconnect()
        }
    }.getOrDefault(false)

    private const val RUNTIME_DIRECTORY = "runtime"
    private const val LOG_FILE = "service.log"
}
