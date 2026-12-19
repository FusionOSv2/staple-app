package os.fusion.staple

import java.time.Duration
import java.time.Instant

/** "just now", "5 min ago", "3 h ago", "2 d ago", or the date. Unreadable times are shown as they came. */
fun ago(iso: String, now: Instant = Instant.now()): String {
    val at = runCatching { Instant.parse(iso) }.getOrNull() ?: return iso
    val d = Duration.between(at, now)
    return when {
        d.isNegative || d.seconds < 60 -> "just now"
        d.toMinutes() < 60 -> "${d.toMinutes()} min ago"
        d.toHours() < 24 -> "${d.toHours()} h ago"
        d.toDays() < 7 -> "${d.toDays()} d ago"
        else -> iso.take(10)
    }
}
