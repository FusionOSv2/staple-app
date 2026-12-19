package os.fusion.staple

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress

/** The API client against a fake Staple server that checks signatures the way #241 does. */
class StapleApiTest {
    private data class Seen(val method: String, val path: String, val headers: Map<String, String?>, val body: String)

    private lateinit var server: HttpServer
    private val seen = mutableListOf<Seen>()
    private var reply: (Seen) -> Pair<Int, String> = { 200 to "{}" }
    private val signer = TestSigner()
    private val decideKey = TestSigner()
    private val time = 1_766_140_000L
    private lateinit var api: StapleApi

    @Before fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex: HttpExchange ->
            val s = Seen(ex.requestMethod, ex.requestURI.toString(),
                listOf(RequestSigning.HEADER_DEVICE, RequestSigning.HEADER_TIME, RequestSigning.HEADER_SIGNATURE, "Content-Type").associateWith { ex.requestHeaders.getFirst(it) },
                ex.requestBody.readBytes().toString(Charsets.UTF_8))
            seen.add(s)
            val (status, body) = reply(s)
            val bytes = body.toByteArray()
            ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
            ex.close()
        }
        server.start()
        // The real app only allows https; the fake server is plain http on the loopback.
        api = StapleApi("http://127.0.0.1:${server.address.port}/", signer, now = { time })
    }

    @After fun stop() = server.stop(0)

    private fun signatureOk(s: Seen, key: TestSigner = signer): Boolean =
        verify(key.publicKeyBase64, RequestSigning.stringToSign(s.method, s.path, s.headers[RequestSigning.HEADER_TIME]!!.toLong(), s.body.toByteArray()), s.headers[RequestSigning.HEADER_SIGNATURE]!!)

    @Test fun `pair sends the device name, the device key and the decide key, unsigned`() {
        reply = { 200 to """{"deviceId":"dev-1","status":"pending"}""" }
        assertEquals(PairResult("dev-1", "pending"), api.pair("Pixel 9", decideKey.publicKeyBase64))
        val s = seen.single()
        assertEquals("POST", s.method); assertEquals("/api/phone/pair", s.path)
        val body = JSONObject(s.body)
        assertEquals("Pixel 9", body.getString("deviceName")); assertEquals(signer.publicKeyBase64, body.getString("publicKey"))
        assertEquals(decideKey.publicKeyBase64, body.getString("decideKey"))
        assertNull(s.headers[RequestSigning.HEADER_SIGNATURE])
        assertTrue(s.headers["Content-Type"]!!.startsWith("application/json"))
    }

    @Test fun `feed is signed with the device, time and a signature the server can verify`() {
        reply = { 200 to """{"needsYou":[{"id":"a","kind":"approval","title":"T","detail":"","createdAt":"2026-12-19T10:00:00Z"}],"info":[]}""" }
        val feed = api.feed("dev-1")
        assertEquals(listOf("a"), feed.needsYou.map { it.id })
        val s = seen.single()
        assertEquals("GET", s.method); assertEquals("/api/phone/feed", s.path); assertEquals("", s.body)
        assertEquals("dev-1", s.headers[RequestSigning.HEADER_DEVICE]); assertEquals("$time", s.headers[RequestSigning.HEADER_TIME])
        assertTrue("signature over GET\\n/api/phone/feed\\n<time>\\nsha256('')", signatureOk(s))
    }

    @Test fun `decide is signed by the decide key alone, over the exact body it sends`() {
        reply = { 200 to """{"ok":true}""" }
        api.decide("dev-1", "ap-7", approve = false, note = "not now", signDecide = decideKey::sign)
        val s = seen.single()
        assertEquals("POST", s.method); assertEquals("/api/phone/decide", s.path)
        val body = JSONObject(s.body)
        assertEquals("ap-7", body.getString("id")); assertEquals("reject", body.getString("decision")); assertEquals("not now", body.getString("note"))
        assertTrue("verifies with the decide key", signatureOk(s, decideKey))
        assertFalse("and not with the device key", signatureOk(s, signer))
    }

    @Test fun `a 401 or 403 on a signed call means not approved yet`() {
        for (status in listOf(401, 403)) {
            reply = { status to """{"error":"pending"}""" }
            try { api.feed("dev-1"); fail("expected NotApprovedException") } catch (e: NotApprovedException) { assertEquals(status, e.status) }
        }
    }

    @Test fun `a 401 or 403 to a decide (a streamed POST) also means not approved`() {
        for (status in listOf(401, 403)) {
            reply = { status to """{"error":"revoked"}""" }
            try { api.decide("dev-1", "x", approve = true, signDecide = decideKey::sign); fail("expected NotApprovedException") }
            catch (e: NotApprovedException) { assertEquals(status, e.status) }
        }
    }

    @Test fun `other errors carry the server's message, and a decide without ok fails`() {
        reply = { 500 to """{"error":"database down"}""" }
        try { api.feed("dev-1"); fail() } catch (e: ApiException) { assertEquals(500, e.status); assertEquals("database down", e.message) }
        reply = { 200 to """{"ok":false,"error":"already decided"}""" }
        try { api.decide("dev-1", "x", approve = true, signDecide = decideKey::sign); fail() } catch (e: ApiException) { assertEquals("already decided", e.message) }
    }

    @Test fun `a redirect is not followed, so a signed request never goes somewhere else`() {
        reply = { s -> if (s.path == "/api/phone/feed") 302 to "" else 200 to "{}" }
        try { api.feed("dev-1"); fail() } catch (e: ApiException) { assertEquals(302, e.status) }
        assertEquals(1, seen.size)
    }
}
