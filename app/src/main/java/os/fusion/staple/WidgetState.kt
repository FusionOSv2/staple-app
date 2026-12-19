package os.fusion.staple

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What the widget last learned, kept between refreshes. Never a key or a token: only what it shows. */
enum class WidgetStatus { NotPaired, Waiting, Unreachable, Ok }

data class WidgetSnapshot(
    val status: WidgetStatus,
    val count: Int = 0,
    val newestTitle: String? = null,
    /** When the phone last asked Staple, in epoch millis. */
    val checkedAt: Long = 0,
)

/** The widget's two lines of text and a small footer. */
data class WidgetText(val headline: String, val line: String, val footer: String)

/** A fresh feed, as the widget remembers it: how many need him, and the newest one's title. */
fun snapshotOf(feed: Feed, now: Long): WidgetSnapshot {
    // ISO-8601 UTC times from the server sort as text; the server's order is the fallback.
    val newest = feed.needsYou.maxByOrNull { it.createdAt } ?: feed.needsYou.firstOrNull()
    return WidgetSnapshot(WidgetStatus.Ok, feed.needsYou.size, newest?.title, now)
}

/**
 * The words for a snapshot. Only an Ok snapshot shows numbers: not paired, waiting, or out of reach say so plainly,
 * never an old count that looks current.
 */
fun widgetText(s: WidgetSnapshot, zone: ZoneId = ZoneId.systemDefault()): WidgetText {
    val at = if (s.checkedAt > 0) "Checked " + DateTimeFormatter.ofPattern("HH:mm").withZone(zone).format(Instant.ofEpochMilli(s.checkedAt)) else ""
    return when (s.status) {
        WidgetStatus.NotPaired -> WidgetText("Not paired", "Open Staple to pair this phone", "")
        WidgetStatus.Waiting -> WidgetText("Not paired yet", "Waiting for your yes on the board", at)
        WidgetStatus.Unreachable -> WidgetText("Can't reach Staple", "Is Tailscale on?", at)
        WidgetStatus.Ok -> when (s.count) {
            0 -> WidgetText("Nothing needs you", "All clear", at)
            1 -> WidgetText("1 needs you", s.newestTitle.orEmpty(), at)
            else -> WidgetText("${s.count} need you", "Newest: ${s.newestTitle.orEmpty()}", at)
        }
    }
}

/** What a failed feed call means for the widget. */
fun snapshotOfFailure(e: Throwable, now: Long): WidgetSnapshot =
    if (e is NotApprovedException) WidgetSnapshot(WidgetStatus.Waiting, checkedAt = now)
    else WidgetSnapshot(WidgetStatus.Unreachable, checkedAt = now)
