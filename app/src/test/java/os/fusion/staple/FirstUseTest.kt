package os.fusion.staple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

/** The first run on his phone: typing the address, and what a failure says. */
class FirstUseTest {
    @Test fun `the address can be typed without https, with stray spaces`() {
        assertEquals("https://staple.example.ts.net:3100", normaliseServerUrl("  staple.example.ts.net:3100/ "))
        assertEquals("https://staple.example.ts.net:3100", normaliseServerUrl("https://staple.example.ts.net:3100"))
        assertEquals("HTTPS://staple.example.ts.net", normaliseServerUrl("HTTPS://staple.example.ts.net"))
    }

    @Test fun `http, other schemes and nothing are still refused`() {
        assertNull(normaliseServerUrl("http://staple.example.ts.net:3100"))
        assertNull(normaliseServerUrl("ftp://staple.example.ts.net"))
        assertNull(normaliseServerUrl(""))
        assertNull(normaliseServerUrl("   "))
        assertNull(normaliseServerUrl("https://"))
    }

    @Test fun `can't connect says to check Tailscale`() {
        for (e in listOf(UnknownHostException("staple.example.ts.net"), ConnectException("refused"), SocketTimeoutException("timeout")))
            assertEquals(e.javaClass.simpleName, "Can't reach Staple. Is Tailscale on?", friendlyProblem(e))
    }

    @Test fun `server errors keep the server's own words`() {
        assertEquals("Staple had a problem: database down", friendlyProblem(ApiException(500, "database down")))
        assertEquals("already decided", friendlyProblem(ApiException(409, "already decided")))
        assertEquals("Staple's address answered, but not securely. Check the address.", friendlyProblem(SSLHandshakeException("bad cert")))
    }
}
