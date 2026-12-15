package io.github.luoyunze.labmeasurement

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The port rule, without starting a server.
 *
 * `port()` takes the environment as a parameter for exactly this reason: a test that set a real `PORT`
 * would change the process it runs in, and a test that starts a server to find out which port it chose is
 * testing Netty. The four cases below are the whole rule.
 */
class PortTest {

    @Test
    fun `the port defaults to 8080 when the variable is absent`() {
        assertEquals(8080, port(emptyMap()))
    }

    @Test
    fun `a usable port is taken from the environment`() {
        assertEquals(9090, port(mapOf("PORT" to "9090")))
    }

    @Test
    fun `a port that is not a number falls back rather than refusing to start`() {
        assertEquals(8080, port(mapOf("PORT" to "eighty-eighty")))
        assertEquals(8080, port(mapOf("PORT" to "")))
    }

    @Test
    fun `a port outside the range falls back`() {
        assertEquals(8080, port(mapOf("PORT" to "0")))
        assertEquals(8080, port(mapOf("PORT" to "70000")))
        assertEquals(8080, port(mapOf("PORT" to "-1")))
    }

    @Test
    fun `an unrelated variable is ignored`() {
        assertEquals(8080, port(mapOf("LAB_BASE_URL" to "http://127.0.0.1:9090")))
    }
}
