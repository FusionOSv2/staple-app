package os.fusion.staple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Covers notification decisions, deduplication, persistence encoding, and Android 13+ prompt gating. */
class NotificationsTest {
    private fun item(id: String, title: String, at: String) = NeedsYou(id, "approval", title, "", at, null)
    private fun feed(vararg items: NeedsYou) = Feed(items.toList(), emptyList())

    @Test fun `zero items produce no notification`() {
        val decision = decideNotification(feed(), alreadySeen = emptySet())
        assertNull(decision.message)
        assertTrue(decision.seenIds.isEmpty())
    }

    @Test fun `one new item notifies with singular title and records its id`() {
        val decision = decideNotification(
            feed(item("a", "Approve release?", "2026-12-19T10:00:00Z")),
            alreadySeen = emptySet(),
        )
        assertEquals(
            NotificationMessage(title = "1 thing needs you", body = "Approve release?", count = 1, newestId = "a"),
            decision.message,
        )
        assertEquals(setOf("a"), decision.seenIds)
    }

    @Test fun `many new items notify once with count and newest title regardless of order`() {
        val decision = decideNotification(
            feed(
                item("a", "Older", "2026-12-18T09:00:00Z"),
                item("b", "Newest", "2026-12-19T12:00:00Z"),
                item("c", "Middle", "2026-12-19T08:00:00Z"),
            ),
            alreadySeen = emptySet(),
        )
        assertEquals(
            NotificationMessage(title = "3 things need you", body = "Newest", count = 3, newestId = "b"),
            decision.message,
        )
        assertEquals(setOf("a", "b", "c"), decision.seenIds)
    }

    @Test fun `none new produces no notification`() {
        val f = feed(
            item("a", "First", "2026-12-19T09:00:00Z"),
            item("b", "Second", "2026-12-19T10:00:00Z"),
        )
        val first = decideNotification(f, alreadySeen = emptySet())
        val repeat = decideNotification(f, alreadySeen = first.seenIds)
        assertNull(repeat.message)
        assertEquals(setOf("a", "b"), repeat.seenIds)
    }

    @Test fun `mix of seen and new items counts only new items and shows newest new title`() {
        val f = feed(
            item("already", "Seen newer", "2026-12-19T14:00:00Z"),
            item("new-1", "New older", "2026-12-19T11:00:00Z"),
            item("new-2", "New newest", "2026-12-19T12:00:00Z"),
        )
        val decision = decideNotification(f, alreadySeen = setOf("already"))
        assertEquals(
            NotificationMessage(title = "2 things need you", body = "New newest", count = 2, newestId = "new-2"),
            decision.message,
        )
        assertEquals(setOf("already", "new-1", "new-2"), decision.seenIds)
    }

    @Test fun `items already seen in the app do not notify on background check`() {
        val f = feed(item("app-seen", "Already viewed", "2026-12-19T10:00:00Z"))
        val afterAppOpen = mergeSeenIds(emptySet(), f.needsYou.map { it.id })
        val decision = decideNotification(f, alreadySeen = afterAppOpen)
        assertNull(decision.message)
        assertEquals(setOf("app-seen"), decision.seenIds)
    }

    @Test fun `duplicate ids in the same feed are counted once`() {
        val f = feed(
            item("dup", "Same item", "2026-12-19T10:00:00Z"),
            item("dup", "Same item", "2026-12-19T10:00:00Z"),
        )
        val decision = decideNotification(f, alreadySeen = emptySet())
        assertEquals(1, decision.message?.count)
        assertEquals("1 thing needs you", decision.message?.title)
    }

    @Test fun `empty timestamps fall back to server order`() {
        val f = feed(
            item("first", "First from server", ""),
            item("second", "Second from server", ""),
        )
        val decision = decideNotification(f, alreadySeen = emptySet())
        assertEquals("first", decision.message?.newestId)
        assertEquals("First from server", decision.message?.body)
    }

    @Test fun `each item notifies once across restart persistence and reappearance`() {
        val initial = feed(item("a", "Once only", "2026-12-19T10:00:00Z"))
        val first = decideNotification(initial, alreadySeen = emptySet())
        assertEquals("a", first.message?.newestId)

        // Simulate process restart / reboot via persisted JSON encoding.
        val afterEmpty = decideNotification(feed(), alreadySeen = decodeSeenIds(encodeSeenIds(first.seenIds)))
        assertNull(afterEmpty.message)
        val persisted = decodeSeenIds(encodeSeenIds(afterEmpty.seenIds))

        val reappeared = decideNotification(initial, alreadySeen = persisted)
        assertNull(reappeared.message)
        assertEquals(setOf("a"), reappeared.seenIds)
    }

    @Test fun `seen id encoding preserves order and special characters and tolerates bad input`() {
        val ids = linkedSetOf("id-1", "line\nbreak", "quote\"here", "slash\\path", "café")
        assertEquals(ids.toList(), decodeSeenIds(encodeSeenIds(ids)).toList())
        assertTrue(decodeSeenIds(null).isEmpty())
        assertTrue(decodeSeenIds("   ").isEmpty())
        assertTrue(decodeSeenIds("not-json").isEmpty())
        assertTrue(decodeSeenIds("{\"wrong\":true}").isEmpty())
        assertEquals(listOf("a", "b"), decodeSeenIds("[\"a\",null,\"\",\"b\"]").toList())
    }

    @Test fun `pruning drops oldest inactive ids while keeping active items`() {
        val alreadySeen = linkedSetOf("old-1", "active-old", "old-2", "old-3")
        val merged = mergeSeenIds(alreadySeen, currentIds = listOf("active-old", "new-1"), maxSeenIds = 4)
        assertEquals(listOf("active-old", "old-2", "old-3", "new-1"), merged.toList())
    }

    @Test fun `setting off suppresses notification and preserves prior seen ids`() {
        val f = feed(item("new-item", "Needs attention", "2026-12-19T10:00:00Z"))
        val decision = decideNotification(f, alreadySeen = setOf("old"), enabled = false, canNotify = true)
        assertNull(decision.message)
        assertEquals(setOf("old"), decision.seenIds)
    }

    @Test fun `missing permission suppresses notification and preserves prior seen ids`() {
        val f = feed(item("new-item", "Needs attention", "2026-12-19T10:00:00Z"))
        val decision = decideNotification(f, alreadySeen = setOf("old"), enabled = true, canNotify = false)
        assertNull(decision.message)
        assertEquals(setOf("old"), decision.seenIds)
    }

    @Test fun `permission prompt asks once only when required missing not yet asked and enabled`() {
        assertTrue(
            shouldPromptForNotifications(
                needsRuntimePermission = true,
                hasPermission = false,
                alreadyAsked = false,
                notificationsEnabled = true,
            ),
        )
        assertFalse(
            shouldPromptForNotifications(
                needsRuntimePermission = false,
                hasPermission = false,
                alreadyAsked = false,
                notificationsEnabled = true,
            ),
        )
        assertFalse(
            shouldPromptForNotifications(
                needsRuntimePermission = true,
                hasPermission = true,
                alreadyAsked = false,
                notificationsEnabled = true,
            ),
        )
        assertFalse(
            shouldPromptForNotifications(
                needsRuntimePermission = true,
                hasPermission = false,
                alreadyAsked = true,
                notificationsEnabled = true,
            ),
        )
        assertFalse(
            shouldPromptForNotifications(
                needsRuntimePermission = true,
                hasPermission = false,
                alreadyAsked = false,
                notificationsEnabled = false,
            ),
        )
    }
}
