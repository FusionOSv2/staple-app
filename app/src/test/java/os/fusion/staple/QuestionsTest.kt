package os.fusion.staple

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.SocketTimeoutException
import java.time.Instant
import java.time.ZoneOffset

/** staple#409: questions in the feed, and his answer on its way back. */
class QuestionsTest {
    private val json = """{"needsYou":[{"id":"ap-1","kind":"approval","title":"Approve it?","createdAt":"2026-12-19T10:00:00Z"}],"info":[],
        "questions":[{"id":"q-1","card":"STA-12","cardTitle":"Move the server","askedBy":"Mack","question":"Can it go down tonight?","because":"Nobody uses it then",
        "choices":[{"id":"choice_1","label":"Yes","detail":"Down for two minutes","pick":true},{"id":"choice_2","label":"Wait","detail":null,"pick":false}],
        "ownWords":true,"canAnswer":true,"neededBy":"2026-12-28T09:00:00.000Z","askedAt":"2026-12-19T12:00:00.000Z","wording":"abc","url":null}]}"""
    private val feed = FeedParser.parse(json)
    private val q = feed.questions.single()

    @Test fun `a question is read whole`() {
        assertEquals("Can it go down tonight?", q.question); assertEquals("Mack", q.asker); assertEquals("abc", q.wording)
        assertEquals(listOf(Choice("choice_1", "Yes", "Down for two minutes", true), Choice("choice_2", "Wait", "", false)), q.choices)
        assertTrue(q.ownWords && q.canAnswer); assertNull(q.url)
    }

    @Test fun `a question the app can't show whole is still listed, for the board`() {
        fun listed(vararg q: String) = FeedParser.parse("""{"needsYou":[],"info":[],"questions":[${q.joinToString(",")}]}""").questions
        val good = """"id":"a","question":"Ready?","wording":"w","canAnswer":true"""
        val odd = listOf(
            """{"id":"a","question":"Ready?","canAnswer":true,"ownWords":true}""",
            """{"id":"a","wording":"w","canAnswer":true,"ownWords":true}""",
            """{$good,"choices":[{"id":"1","label":"Yes"},{"id":"2"}]}""",
            """{$good,"choices":[{"id":"1","label":"Yes"},{"id":"1","label":"No"}]}""",
            """{$good,"choices":[]}""",
            """{}""", "7",
        )
        for (o in odd) assertFalse(o, listed(o).single().canAnswer)
        assertTrue(listed("""{$good,"ownWords":true}""").single().canAnswer)
        assertEquals("every one keeps its own place", 3, listed("{}", "7", """{$good}""").size)
        assertEquals("A question this app can't show", listed("{}").single().question)
    }

    @Test fun `a server that sends no questions still gives a feed`() =
        assertEquals(emptyList<Question>(), FeedParser.parse("""{"needsYou":[],"info":[]}""").questions)

    @Test fun `the saved copy keeps every part of a question`() = assertEquals(feed, FeedCodec.decode(FeedCodec.encode(feed, 5L))!!.feed)

    @Test fun `questions count on the widget and in the notice, without their words`() {
        val s = snapshotOf(feed, 1L)
        assertEquals(2, s.count); assertEquals("A question from Mack", s.newestTitle)
        val m = decideNotification(feed, setOf("ap-1")).message!!
        assertEquals("1 thing needs you", m.title); assertEquals("A question from Mack", m.body)
        assertNull(decideNotification(feed, setOf("ap-1", "q-1")).message)
    }

    private fun sent(answer: Answer, status: Int = 200, reply: String = """{"ok":true}"""): FakeServer.Request {
        val seen = java.util.Collections.synchronizedList(mutableListOf<FakeServer.Request>())
        val server = FakeServer { r -> seen.add(r); status to reply }
        val decide = TestSigner()
        try {
            StapleApi("http://127.0.0.1:${server.port}", TestSigner(), now = { 7L }).answer("dev-1", q, answer, decide::sign)
        } finally { server.stop() }
        val r = seen.single()
        assertTrue("signed by the fingerprint key", verify(decide.publicKeyBase64,
            RequestSigning.stringToSign(r.method, r.path, 7L, r.body.toByteArray()), r.header(RequestSigning.HEADER_SIGNATURE)!!))
        return r
    }

    @Test fun `a choice goes back with the wording he saw, signed by the fingerprint key`() {
        val r = sent(Answer.Pick(q.choices[1]))
        assertEquals("POST /api/phone/answer", "${r.method} ${r.path}")
        val b = JSONObject(r.body)
        assertEquals(setOf("id", "wording", "choice"), b.keys().asSequence().toSet())
        assertEquals(listOf("q-1", "abc", "choice_2"), listOf("id", "wording", "choice").map { b.getString(it) })
    }

    @Test fun `his own words go exactly as typed`() {
        val words = "  Not tonight.\nUse C:\\new first, \"then\" ask 👍 "
        val b = JSONObject(sent(Answer.Words(words)).body)
        assertEquals(words, b.getString("words")); assertFalse(b.has("choice"))
    }

    @Test fun `when Staple refuses, he reads its reason and that nothing was saved`() {
        try { sent(Answer.Pick(q.choices[0]), 409, """{"error":"This was already answered, so nothing was saved"}"""); fail() }
        catch (e: ApiException) {
            val p = answerProblemFor(q, e)
            assertTrue(p.settled); assertEquals("This was already answered, so nothing was saved.", p.message)
        }
        assertEquals("This question is no longer there, so nothing was saved.", answerProblemFor(q, ApiException(404, "Question not found")).message)
    }

    @Test fun `when the phone never heard back, it doesn't claim nothing was saved`() {
        for (e in listOf(SocketTimeoutException(), ApiException(500, "database down"))) {
            val p = answerProblemFor(q, e)
            assertFalse(p.settled); assertTrue(p.message, "may not have arrived" in p.message); assertFalse("nothing was saved" in p.message.lowercase())
        }
    }

    @Test fun `a deadline reads as a day and time, and says when it has passed`() {
        assertEquals("Needed by Mon 28 Dec, 09:00", neededByLabel(q.neededBy, Instant.parse("2026-12-24T00:00:00Z"), ZoneOffset.UTC))
        assertEquals("Was needed by Mon 28 Dec, 09:00", neededByLabel(q.neededBy, Instant.parse("2026-12-29T00:00:00Z"), ZoneOffset.UTC))
        assertNull(neededByLabel(null, Instant.EPOCH)); assertNull(neededByLabel("soon", Instant.EPOCH))
    }
}
