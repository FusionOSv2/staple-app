package os.fusion.staple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.IOException
import java.net.UnknownHostException
import java.time.ZoneOffset

/** #252: what the home-screen widget shows for 0, 1 and many items, and when it can't know. */
class WidgetStateTest {
    private val now = 1_766_150_000_000L   // 13:13 UTC
    private val utc = ZoneOffset.UTC
    private fun item(id: String, title: String, at: String) = NeedsYou(id, "approval", title, "", at, null)
    private fun feed(vararg items: NeedsYou) = Feed(items.toList(), emptyList())

    @Test fun `nothing needing him says so, with when it checked`() {
        val s = snapshotOf(feed(), now)
        assertEquals(WidgetSnapshot(WidgetStatus.Ok, 0, null, now), s)
        assertEquals(WidgetText("Nothing needs you", "All clear", "Checked 13:13"), widgetText(s, utc))
    }

    @Test fun `one item shows its title`() {
        val s = snapshotOf(feed(item("a", "Pair this phone?", "2026-12-19T10:00:00Z")), now)
        assertEquals(WidgetText("1 needs you", "Pair this phone?", "Checked 13:13"), widgetText(s, utc))
    }

    @Test fun `many items show the count and the newest title, whatever the server's order`() {
        val s = snapshotOf(feed(
            item("a", "Older", "2026-12-18T09:00:00Z"),
            item("b", "Newest", "2026-12-19T12:00:00Z"),
            item("c", "Middle", "2026-12-19T08:00:00Z"),
        ), now)
        assertEquals(3, s.count)
        assertEquals(WidgetText("3 need you", "Newest: Newest", "Checked 13:13"), widgetText(s, utc))
    }

    @Test fun `not paired, waiting and out of reach say so, with no count`() {
        assertEquals(WidgetText("Not paired", "Open Staple to pair this phone", ""), widgetText(WidgetSnapshot(WidgetStatus.NotPaired), utc))
        val waiting = snapshotOfFailure(NotApprovedException(403), now)
        assertEquals(WidgetText("Not paired yet", "Waiting for your yes on the board", "Checked 13:13"), widgetText(waiting, utc))
        for (e in listOf(UnknownHostException("staple"), IOException("reset"), ApiException(500, "down"))) {
            val t = widgetText(snapshotOfFailure(e, now), utc)
            assertEquals(WidgetText("Can't reach Staple", "Is Tailscale on?", "Checked 13:13"), t)
            assertFalse("no stale number", Regex("\\d+ needs? you").containsMatchIn(t.headline))
        }
    }
}
