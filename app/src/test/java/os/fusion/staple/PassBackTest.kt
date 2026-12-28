package os.fusion.staple

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

/** staple#504: a question goes back to the agent who asked, and is never a yes or a no. */
class PassBackTest {
    private fun json(approval: String = "", question: String = "") = """{"info":[],
        "needsYou":[{"id":"ap-1","kind":"approval","title":"Approve it?","createdAt":"2026-12-28T10:00:00Z"$approval}],
        "questions":[{"id":"q-1","question":"Tonight?","choices":[{"id":"choice_1","label":"Yes"}],"canAnswer":true,"askedAt":"2026-12-28T09:00:00Z","wording":"qw"$question}]}"""
    private val allowed = ""","wording":"aw","canPassBack":true,"passedBack":{"at":"2026-12-27T10:00:00Z","reason":"Say it in\nplain English"}"""
    private val feed = FeedParser.parse(json(allowed, ""","canPassBack":true,"passedBack":{"at":"2026-12-27T10:00:00Z","reason":null}"""))

    @Test fun `it is offered only when the board says so, so an older board never gets one`() {
        val old = FeedParser.parse(json())
        assertFalse(old.needsYou.single().canPassBack); assertFalse(old.questions.single().canPassBack)
        assertNull(old.needsYou.single().passedBack); assertNull(old.needsYou.single().wording)
        assertFalse("without the wording there is nothing to send", FeedParser.parse(json(""","canPassBack":true""")).needsYou.single().canPassBack)
        assertTrue(feed.needsYou.single().canPassBack && feed.questions.single().canPassBack)
    }

    @Test fun `one passed back before says so, and the saved copy keeps all of it`() {
        assertEquals(PassedBack("2026-12-27T10:00:00Z", "Say it in\nplain English"), feed.needsYou.single().passedBack)
        assertEquals(PassedBack("2026-12-27T10:00:00Z", null), feed.questions.single().passedBack)
        assertEquals(feed, FeedCodec.decode(FeedCodec.encode(feed, 5L))!!.feed)
    }

    private fun sent(send: StapleApi.((ByteArray) -> ByteArray) -> Unit): JSONObject {
        val seen = java.util.Collections.synchronizedList(mutableListOf<FakeServer.Request>())
        val server = FakeServer { r -> seen.add(r); 200 to """{"ok":true}""" }
        val decide = TestSigner()
        try { StapleApi("http://127.0.0.1:${server.port}", TestSigner(), now = { 7L }).send(decide::sign) } finally { server.stop() }
        val r = seen.single()
        assertTrue("signed by the fingerprint key", verify(decide.publicKeyBase64,
            RequestSigning.stringToSign(r.method, r.path, 7L, r.body.toByteArray()), r.header(RequestSigning.HEADER_SIGNATURE)!!))
        return JSONObject(r.body).put("sentTo", "${r.method} ${r.path}")
    }
    private fun JSONObject.all() = keys().asSequence().associateWith { get(it) }

    @Test fun `the reason goes exactly as typed, with what he was looking at`() {
        val why = " wtf you talking about lol\n\"plain\" English 👍 "
        assertEquals(mapOf("sentTo" to "POST /api/phone/pass-back", "kind" to "approval", "id" to "ap-1", "wording" to "aw", "reason" to why),
            sent { passBack("dev-1", feed.needsYou.single().toPassBack(), why, it) }.all())
    }

    @Test fun `an empty box sends no reason at all`() {
        for (empty in listOf(null, "", "  \n")) assertEquals(mapOf("sentTo" to "POST /api/phone/pass-back", "kind" to "question", "id" to "q-1", "wording" to "qw"),
            sent { passBack("dev-1", feed.questions.single().toPassBack(), empty, it) }.all())
    }

    @Test fun `a yes carries the wording only when the board sent one`() {
        assertEquals("aw", sent { decide("dev-1", "ap-1", approve = true, wording = "aw", signDecide = it) }.getString("wording"))
        assertFalse(sent { decide("dev-1", "ap-1", approve = true, wording = null, signDecide = it) }.has("wording"))
    }

    @Test fun `it leaves the list, the widget's count and the notices at once`() {
        val left = feed.without("ap-1").without("q-1")
        assertFalse(left.has("ap-1") || left.has("q-1"))
        assertEquals(0, snapshotOf(left, 1L).count)
        assertNull(decideNotification(left, emptySet()).message)
        assertEquals("only the one passed back goes", listOf("q-1"), feed.without("ap-1").waiting.map { it.id })
    }

    @Test fun `one asked again in new words gives a new notice, once`() {
        val first = FeedParser.parse(json(""","wording":"aw","canPassBack":true"""))
        val seen = mergeSeenIds(emptySet(), first.waiting.map { it.id })
        assertNull(decideNotification(first, seen).message)
        val again = decideNotification(FeedParser.parse(json(allowed)), seen)
        assertNotNull(again.message); assertEquals(1, again.message!!.count)
        assertNull(decideNotification(FeedParser.parse(json(allowed)), again.seenIds).message)
    }

    @Test fun `a refusal is plain, and no reply never reads as not saved`() {
        val item = feed.needsYou.single().toPassBack()
        val no = passBackProblemFor(item, ApiException(409, "This was already answered, so nothing was saved"))
        assertTrue(no.settled && no.passingBack); assertEquals("This was already answered, so nothing was saved.", no.message)
        for (e in listOf(SocketTimeoutException(), ApiException(500, "database down"))) {
            val p = passBackProblemFor(item, e)
            assertFalse(p.settled); assertTrue(p.message, "may not have arrived" in p.message); assertFalse("nothing was saved" in p.message.lowercase())
        }
    }
}
