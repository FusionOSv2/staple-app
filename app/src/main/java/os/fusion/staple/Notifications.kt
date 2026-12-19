package os.fusion.staple

import org.json.JSONArray

/** Keep at most this many historical seen IDs in addition to every currently active needsYou item. */
const val MAX_SEEN_IDS = 500

/** A single summary notification telling Warwick what newly needs him. */
data class NotificationMessage(
    val title: String,
    val body: String,
    val count: Int,
    val newestId: String,
)

/** Result of checking a feed against previously seen or notified item IDs. */
data class NotificationDecision(
    val message: NotificationMessage?,
    val seenIds: Set<String>,
)

/**
 * Decides whether a background feed check should show a notification, and which item IDs to persist.
 * - Never notifies when notifications are turned off or OS permission is missing, and leaves [alreadySeen] unchanged.
 * - Counts only items not yet in [alreadySeen], deduplicating repeated IDs in the same feed.
 * - Picks the newest new item's title (ISO-8601 UTC sorts as text; server order is the fallback).
 */
fun decideNotification(
    feed: Feed,
    alreadySeen: Set<String>,
    enabled: Boolean = true,
    canNotify: Boolean = true,
    maxSeenIds: Int = MAX_SEEN_IDS,
): NotificationDecision {
    if (!enabled || !canNotify) return NotificationDecision(null, alreadySeen)
    val currentIds = feed.needsYou.map { it.id }
    val newItems = feed.needsYou.filter { it.id !in alreadySeen }.distinctBy { it.id }
    val updatedSeen = mergeSeenIds(alreadySeen, currentIds, maxSeenIds)
    if (newItems.isEmpty()) return NotificationDecision(null, updatedSeen)
    val newest = newItems.maxByOrNull { it.createdAt } ?: newItems.first()
    val count = newItems.size
    val title = if (count == 1) "1 thing needs you" else "$count things need you"
    return NotificationDecision(
        message = NotificationMessage(title = title, body = newest.title, count = count, newestId = newest.id),
        seenIds = updatedSeen,
    )
}

/**
 * Adds [currentIds] to [alreadySeen], preserving insertion order.
 * If the set exceeds [maxSeenIds], drops only the oldest IDs that are no longer in [currentIds],
 * so active items are never forgotten.
 */
fun mergeSeenIds(
    alreadySeen: Set<String>,
    currentIds: Collection<String>,
    maxSeenIds: Int = MAX_SEEN_IDS,
): Set<String> {
    val merged = LinkedHashSet<String>(alreadySeen.size + currentIds.size)
    merged.addAll(alreadySeen)
    merged.addAll(currentIds)
    if (merged.size <= maxSeenIds) return merged
    val active = currentIds.toSet()
    val kept = LinkedHashSet<String>(maxSeenIds)
    var toDrop = merged.size - maxSeenIds
    for (id in merged) {
        if (toDrop > 0 && id !in active) {
            toDrop--
            continue
        }
        kept.add(id)
    }
    return kept
}

/** Serializes seen IDs as a JSON array string to preserve insertion order and handle arbitrary ID characters. */
fun encodeSeenIds(ids: Set<String>): String = JSONArray().apply { ids.forEach { put(it) } }.toString()

/** Reads seen IDs stored by [encodeSeenIds]. Null, blank or corrupt values give an empty set. */
fun decodeSeenIds(raw: String?): Set<String> {
    if (raw.isNullOrBlank()) return emptySet()
    val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptySet()
    val out = LinkedHashSet<String>(array.length())
    for (i in 0 until array.length()) {
        if (array.isNull(i)) continue
        val value = array.optString(i, "")
        if (value.isNotEmpty()) out.add(value)
    }
    return out
}

/** Whether the app should explain notifications and request Android 13+ permission once. */
fun shouldPromptForNotifications(
    needsRuntimePermission: Boolean,
    hasPermission: Boolean,
    alreadyAsked: Boolean,
    notificationsEnabled: Boolean,
): Boolean = needsRuntimePermission && !hasPermission && !alreadyAsked && notificationsEnabled
