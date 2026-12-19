package os.fusion.staple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class FeedParserTest {
    private val sample = """
    {"needsYou":[
      {"id":"ap-1","kind":"approval","title":"Pair this phone?","detail":"Key 1a2b 3c4d","createdAt":"2026-12-19T10:00:00Z","url":"https://board/approvals/ap-1"},
      {"id":"rel-5","kind":"release","title":"Release 5 go-live","detail":"3 items","createdAt":"2026-12-19T09:00:00Z","url":null}
     ],
     "info":[
      {"id":"b-9","kind":"build","title":"PR 233 CI","status":"passed","at":"2026-12-19T12:00:00Z","url":"https://github.com/x/y/actions/runs/9"},
      {"id":"c-2","kind":"check","title":"Gravity on PR 224","status":"PASS","at":"2026-12-19T06:00:00Z"}
     ]}
    """.trimIndent()

    @Test fun `reads both lists in the contract's shape, in the server's order`() {
        val feed = FeedParser.parse(sample)
        assertEquals(listOf("ap-1", "rel-5"), feed.needsYou.map { it.id })
        assertEquals(NeedsYou("ap-1", "approval", "Pair this phone?", "Key 1a2b 3c4d", "2026-12-19T10:00:00Z", "https://board/approvals/ap-1"), feed.needsYou[0])
        assertEquals(listOf("b-9", "c-2"), feed.info.map { it.id })
        assertEquals(Info("b-9", "build", "PR 233 CI", "passed", "2026-12-19T12:00:00Z", "https://github.com/x/y/actions/runs/9"), feed.info[0])
    }

    @Test fun `only approvals can be decided, a release can't`() {
        val feed = FeedParser.parse(sample)
        assertTrue(feed.needsYou[0].decidable)
        assertFalse(feed.needsYou[1].decidable)
    }

    @Test fun `a null or missing url is null, never the text null`() {
        val feed = FeedParser.parse(sample)
        assertNull(feed.needsYou[1].url)
        assertNull(feed.info[1].url)
    }

    @Test fun `items without an id or title are skipped, and missing lists are empty`() {
        val feed = FeedParser.parse("""{"needsYou":[{"id":"x"},{"title":"y"},{"id":"ok","title":"Fine"}]}""")
        assertEquals(listOf("ok"), feed.needsYou.map { it.id })
        assertTrue(feed.info.isEmpty())
        assertTrue(FeedParser.parse("{}").needsYou.isEmpty())
    }

    @Test fun `times read as minutes, hours and days ago`() {
        val now = Instant.parse("2026-12-19T12:00:00Z")
        assertEquals("just now", ago("2026-12-19T11:59:30Z", now))
        assertEquals("5 min ago", ago("2026-12-19T11:55:00Z", now))
        assertEquals("3 h ago", ago("2026-12-19T09:00:00Z", now))
        assertEquals("2 d ago", ago("2026-12-17T12:00:00Z", now))
        assertEquals("2026-12-01", ago("2026-12-01T12:00:00Z", now))
        assertEquals("not a time", ago("not a time", now))
    }

    @Test fun `only an https server address is accepted`() {
        assertEquals("https://staple.example:3100", checkServerUrl(" https://staple.example:3100/ "))
        assertNull(checkServerUrl("http://staple.example:3100"))
        assertNull(checkServerUrl("https://"))
        assertNull(checkServerUrl("staple.example"))
    }

    @Test fun `only http and https links are opened`() {
        assertEquals("https://board.example/approvals/ap-1", openableLink("https://board.example/approvals/ap-1"))
        assertEquals("http://board.example/x", openableLink(" http://board.example/x "))
        assertEquals("HTTPS://board.example/x", openableLink("HTTPS://board.example/x"))
        assertNull(openableLink(null))
        assertNull(openableLink(""))
        assertNull(openableLink("intent://scan/#Intent;scheme=zxing;end"))
        assertNull(openableLink("file:///sdcard/secret"))
        assertNull(openableLink("javascript:alert(1)"))
        assertNull(openableLink("content://contacts/people"))
        assertNull(openableLink("/relative/path"))
        assertNull(openableLink("https:///no-host"))
    }
}
