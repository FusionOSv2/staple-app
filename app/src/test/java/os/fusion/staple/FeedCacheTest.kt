package os.fusion.staple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException
import java.time.Instant
import java.time.ZoneOffset

/** #275: feed cache encoding, cold-start cache-first planning, failure transitions, and guidance. */
class FeedCacheTest {
    private val sampleFeed = Feed(
        needsYou = listOf(
            NeedsYou(
                id = "ap-1",
                kind = "approval",
                title = "Approve staging deploy v2.4?",
                detail = "Includes schema migration & rollback notes.",
                createdAt = "2026-12-19T14:10:00Z",
                url = "https://example.com/approvals/ap-1",
            ),
            NeedsYou(
                id = "rel-2",
                kind = "release",
                title = "Release 12 go-live",
                detail = "3 items ready",
                createdAt = "2026-12-19T12:00:00Z",
                url = null,
            ),
        ),
        info = listOf(
            Info(
                id = "b-1",
                kind = "build",
                title = "PR 142 CI",
                status = "passed",
                at = "2026-12-19T14:00:00Z",
                url = "https://example.com/runs/142",
            ),
            Info(
                id = "c-2",
                kind = "check",
                title = "Nightly backup",
                status = "",
                at = "2026-12-19T06:00:00Z",
                url = null,
            ),
        ),
    )

    @Test fun `feed codec round-trips approvals, releases, info, null urls, and timestamp`() {
        val savedAt = 1_766_154_120_000L
        val encoded = FeedCodec.encode(sampleFeed, savedAt)
        val decoded = FeedCodec.decode(encoded)
        assertNotNull(decoded)
        assertEquals(savedAt, decoded!!.savedAtMs)
        assertEquals(sampleFeed, decoded.feed)
    }

    @Test fun `feed codec preserves an empty all-clear cached feed`() {
        val empty = Feed(emptyList(), emptyList())
        val decoded = FeedCodec.decode(FeedCodec.encode(empty, 123_456L))
        assertNotNull(decoded)
        assertEquals(empty, decoded!!.feed)
        assertEquals(123_456L, decoded.savedAtMs)
    }

    @Test fun `feed codec returns null for blank, corrupt, or unrelated json`() {
        assertNull(FeedCodec.decode(null))
        assertNull(FeedCodec.decode("   "))
        assertNull(FeedCodec.decode("{not-json"))
        assertNull(FeedCodec.decode("{}"))
        assertNull(FeedCodec.decode("{\"other\":true}"))
    }

    @Test fun `startup shows cached feed immediately before any network call`() {
        val cached = CachedFeed(sampleFeed, 1_766_154_120_000L)
        val plan = planStartup(hasPairing = true, previouslyApproved = true, cached = cached)
        assertEquals(Stage.Home, plan.stage)
        assertEquals(sampleFeed, plan.feed)
        assertEquals(1_766_154_120_000L, plan.updatedAtMs)
        assertTrue(plan.showingCached)
    }

    @Test fun `startup picks setup, loading, or waiting when there is no cache`() {
        assertEquals(Stage.Setup, planStartup(hasPairing = false, previouslyApproved = false, cached = null).stage)
        assertEquals(Stage.Setup, planStartup(hasPairing = false, previouslyApproved = true, cached = CachedFeed(sampleFeed, 1L)).stage)
        assertEquals(Stage.Loading, planStartup(hasPairing = true, previouslyApproved = true, cached = null).stage)
        assertEquals(Stage.Waiting, planStartup(hasPairing = true, previouslyApproved = false, cached = null).stage)
    }

    @Test fun `refresh failure keeps cached content visible and moves unapproved back to waiting`() {
        val offline = UnknownHostException("staple.example.ts.net")

        val withCache = planRefreshFailure(Stage.Home, hasCachedFeed = true, error = offline)
        assertEquals(Stage.Home, withCache.stage)
        assertEquals("Can't reach Staple. Is Tailscale on?", withCache.problem)
        assertFalse(withCache.clearCache)
        assertFalse(withCache.markUnapproved)

        val noCache = planRefreshFailure(Stage.Loading, hasCachedFeed = false, error = offline)
        assertEquals(Stage.Unreachable, noCache.stage)
        assertEquals("Can't reach Staple. Is Tailscale on?", noCache.problem)
        assertFalse(noCache.clearCache)

        val stillWaiting = planRefreshFailure(Stage.Waiting, hasCachedFeed = false, error = offline)
        assertEquals(Stage.Waiting, stillWaiting.stage)
        assertEquals("Can't reach Staple. Is Tailscale on?", stillWaiting.problem)

        val revoked = planRefreshFailure(Stage.Home, hasCachedFeed = true, error = NotApprovedException(403))
        assertEquals(Stage.Waiting, revoked.stage)
        assertNull(revoked.problem)
        assertTrue(revoked.clearCache)
        assertTrue(revoked.markUnapproved)
    }

    @Test fun `problem tips return practical steps for common failures`() {
        assertTrue(friendlyProblemTips("Can't reach Staple. Is Tailscale on?").any { it.contains("Tailscale") })
        assertTrue(friendlyProblemTips("Staple's address answered, but not securely. Check the address.").any { it.contains("https://") })
        assertTrue(friendlyProblemTips("Staple had a problem: down").isNotEmpty())
        assertTrue(friendlyProblemTips("Conflict").isNotEmpty())
        assertTrue(friendlyProblemTips(null).isEmpty())
    }

    @Test fun `updated label formats recent, same-day, and earlier-day timestamps`() {
        val now = Instant.parse("2026-12-19T14:22:00Z").toEpochMilli()
        assertNull(updatedLabel(null, now, ZoneOffset.UTC))
        assertNull(updatedLabel(0L, now, ZoneOffset.UTC))
        assertEquals("Updated just now", updatedLabel(now - 30_000L, now, ZoneOffset.UTC))
        assertEquals("Updated at 11:05", updatedLabel(Instant.parse("2026-12-19T11:05:00Z").toEpochMilli(), now, ZoneOffset.UTC))
        assertEquals("Updated 18 Dec, 09:15", updatedLabel(Instant.parse("2026-12-18T09:15:00Z").toEpochMilli(), now, ZoneOffset.UTC))
    }
}
