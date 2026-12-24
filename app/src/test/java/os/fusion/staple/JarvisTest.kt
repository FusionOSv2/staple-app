package os.fusion.staple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.time.ZoneOffset

/** staple#404: the JARVIS buttons, and a count that never looks newer than it is. */
class JarvisTest {
    private val utc = ZoneOffset.UTC
    private val checked = 1_766_150_000_000L   // Friday 19 December 2025, 13:13 UTC
    private val hour = 60 * 60 * 1000L

    @Test fun `each button opens its own door and carries nothing else`() {
        assertEquals(listOf("https://jarvis.example/?open=talk", "https://jarvis.example/?open=new"), JarvisDoor.entries.map { jarvisLink("https://jarvis.example", it) })
    }

    @Test fun `an address is https and only the site is kept`() {
        assertEquals("https://jarvis.example:8443", jarvisAddress(" jarvis.example:8443/chat?say=hello#x "))
        assertEquals("https://jarvis.example", jarvisAddress("https://jarvis.example/"))
        for (bad in listOf("", "   ", "http://jarvis.example", "intent://x", "javascript:alert(1)", "https://me:word@jarvis.example", "two words")) assertNull(bad, jarvisAddress(bad))
    }

    @Test fun `any answer means it's there, and the question carries no key or words`() {
        var seen: FakeServer.Request? = null
        for (status in listOf(200, 302, 401, 404)) {
            val s = FakeServer { seen = it; status to "" }.apply { location = "https://elsewhere.example/" }
            try { assertNull("$status", jarvisProblem("http://127.0.0.1:${s.port}")) } finally { s.stop() }
            assertEquals("GET" to "/", seen!!.method to seen!!.path)
            assertEquals("", seen!!.body)
            assertFalse(seen!!.headers.keys.any { it.startsWith("x-staple") || it == "authorization" || it == "cookie" })
        }
    }

    @Test fun `it says so when JARVIS is down, and when it can't be reached`() {
        val s = FakeServer { 502 to "" }
        try { assertEquals("JARVIS isn't answering. It may be off or restarting.", jarvisProblem("http://127.0.0.1:${s.port}")) } finally { s.stop() }
        val closed = ServerSocket(0).use { it.localPort }
        assertEquals("Can't reach JARVIS. Is Tailscale on?", jarvisProblem("http://127.0.0.1:$closed"))
        ServerSocket(0).use { silent -> assertEquals("Can't reach JARVIS. Is Tailscale on?", jarvisProblem("http://127.0.0.1:${silent.localPort}", timeoutMs = 300)) }
    }

    @Test fun `the time always carries its day`() {
        val ok = WidgetSnapshot(WidgetStatus.Ok, 3, "Newest", checked)
        assertEquals(WidgetText("3 need you", "Newest: Newest", "Checked Fri 13:13"), widgetNow(ok, checked + hour, utc))
        assertEquals("Checked Fri 13:13", widgetNow(WidgetSnapshot(WidgetStatus.Unreachable, checkedAt = checked), checked, utc).footer)
        assertEquals("", widgetNow(WidgetSnapshot(WidgetStatus.NotPaired), checked, utc).footer)
    }

    @Test fun `an old count is never shown, nor an old all clear`() {
        for (count in listOf(0, 1, 3)) for (now in listOf(checked + 2 * hour + 1, checked + 24 * hour, checked - 24 * hour)) {
            val t = widgetNow(WidgetSnapshot(WidgetStatus.Ok, count, "Newest", checked), now, utc)
            assertEquals(WidgetText("Not checked lately", "Open Staple to check", "Checked Fri 13:13"), t)
        }
        assertTrue(widgetNow(WidgetSnapshot(WidgetStatus.Ok, 3, "Newest", checked), checked + 2 * hour, utc).headline.startsWith("3"))
    }
}
