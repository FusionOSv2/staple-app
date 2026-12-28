package os.fusion.staple

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Where the app is right now. Every state has a dedicated, friendly screen. */
enum class Stage { Setup, Waiting, Loading, Home, Unreachable }

/** A decision that failed to send, kept visible with a Retry action until retried or dismissed. */
data class FailedDecision(
    val item: NeedsYou,
    val approve: Boolean,
    val message: String,
)

/** Last feed saved on the phone so opening Staple shows content immediately before refreshing. */
data class CachedFeed(val feed: Feed, val savedAtMs: Long)

/** Pure JSON codec for [CachedFeed]. Returns null on blank, corrupt, or non-feed payloads. */
object FeedCodec {
    fun encode(feed: Feed, savedAtMs: Long): String {
        val needsYou = JSONArray()
        for (item in feed.needsYou) {
            needsYou.put(
                JSONObject()
                    .put("id", item.id)
                    .put("kind", item.kind)
                    .put("title", item.title)
                    .put("detail", item.detail)
                    .put("createdAt", item.createdAt)
                    .put("url", item.url ?: JSONObject.NULL)
                    .put("wording", item.wording ?: JSONObject.NULL)
                    .put("canPassBack", item.canPassBack)
                    .put("passedBack", passedBack(item.passedBack)),
            )
        }
        val info = JSONArray()
        for (item in feed.info) {
            info.put(
                JSONObject()
                    .put("id", item.id)
                    .put("kind", item.kind)
                    .put("title", item.title)
                    .put("status", item.status)
                    .put("at", item.at)
                    .put("url", item.url ?: JSONObject.NULL),
            )
        }
        val questions = JSONArray()
        for (q in feed.questions) {
            val choices = JSONArray()
            for (c in q.choices) choices.put(JSONObject().put("id", c.id).put("label", c.label).put("detail", c.detail).put("pick", c.pick))
            questions.put(
                JSONObject()
                    .put("id", q.id)
                    .put("card", q.card)
                    .put("cardTitle", q.cardTitle)
                    .put("askedBy", q.askedBy ?: JSONObject.NULL)
                    .put("question", q.question)
                    .put("because", q.because)
                    .put("choices", choices)
                    .put("ownWords", q.ownWords)
                    .put("canAnswer", q.canAnswer)
                    .put("neededBy", q.neededBy ?: JSONObject.NULL)
                    .put("askedAt", q.askedAt)
                    .put("wording", q.wording)
                    .put("url", q.url ?: JSONObject.NULL)
                    .put("canPassBack", q.canPassBack)
                    .put("passedBack", passedBack(q.passedBack)),
            )
        }
        return JSONObject()
            .put("savedAtMs", savedAtMs)
            .put("needsYou", needsYou)
            .put("info", info)
            .put("questions", questions)
            .toString()
    }

    private fun passedBack(p: PassedBack?): Any =
        if (p == null) JSONObject.NULL else JSONObject().put("at", p.at).put("reason", p.reason ?: JSONObject.NULL)

    fun decode(raw: String?): CachedFeed? {
        if (raw.isNullOrBlank()) return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        if (!root.has("needsYou") && !root.has("info")) return null
        val feed = runCatching { FeedParser.parse(raw) }.getOrNull() ?: return null
        val savedAt = root.optLong("savedAtMs", 0L).coerceAtLeast(0L)
        return CachedFeed(feed = feed, savedAtMs = savedAt)
    }
}

/** Private on-device cache of the last feed response. Never stores keys or secrets. */
class FeedCache(context: Context) {
    private val p = context.getSharedPreferences("staple-cache", Context.MODE_PRIVATE)

    fun save(feed: Feed, savedAtMs: Long) {
        p.edit().putString("feed", FeedCodec.encode(feed, savedAtMs)).apply()
    }

    fun load(): CachedFeed? = FeedCodec.decode(p.getString("feed", null))

    fun clear() {
        p.edit().clear().apply()
    }
}

/** Startup state determined synchronously from prefs + cache before any network call starts. */
data class StartupState(
    val stage: Stage,
    val feed: Feed?,
    val updatedAtMs: Long?,
    val showingCached: Boolean,
)

fun planStartup(
    hasPairing: Boolean,
    previouslyApproved: Boolean,
    cached: CachedFeed?,
): StartupState = when {
    !hasPairing -> StartupState(Stage.Setup, feed = null, updatedAtMs = null, showingCached = false)
    cached != null -> StartupState(Stage.Home, feed = cached.feed, updatedAtMs = cached.savedAtMs, showingCached = true)
    previouslyApproved -> StartupState(Stage.Loading, feed = null, updatedAtMs = null, showingCached = false)
    else -> StartupState(Stage.Waiting, feed = null, updatedAtMs = null, showingCached = false)
}

/** State transition after a refresh failure, keeping cached content visible instead of wiping it. */
data class RefreshFailureOutcome(
    val stage: Stage,
    val problem: String?,
    val clearCache: Boolean,
    val markUnapproved: Boolean,
)

fun planRefreshFailure(
    currentStage: Stage,
    hasCachedFeed: Boolean,
    error: Throwable,
): RefreshFailureOutcome = when {
    error is NotApprovedException -> RefreshFailureOutcome(
        stage = Stage.Waiting,
        problem = null,
        clearCache = true,
        markUnapproved = true,
    )
    hasCachedFeed -> RefreshFailureOutcome(
        stage = Stage.Home,
        problem = friendlyProblem(error),
        clearCache = false,
        markUnapproved = false,
    )
    currentStage == Stage.Waiting -> RefreshFailureOutcome(
        stage = Stage.Waiting,
        problem = friendlyProblem(error),
        clearCache = false,
        markUnapproved = false,
    )
    else -> RefreshFailureOutcome(
        stage = Stage.Unreachable,
        problem = friendlyProblem(error),
        clearCache = false,
        markUnapproved = false,
    )
}

/** Short human timestamp for when the shown feed was fetched. */
fun updatedLabel(
    savedAtMs: Long?,
    nowMs: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
): String? {
    if (savedAtMs == null || savedAtMs <= 0L) return null
    val diffMs = nowMs - savedAtMs
    if (diffMs in -60_000L..59_999L) return "Updated just now"
    val saved = Instant.ofEpochMilli(savedAtMs).atZone(zone)
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    return if (saved.toLocalDate() == today) {
        "Updated at " + DateTimeFormatter.ofPattern("HH:mm").format(saved)
    } else {
        "Updated " + DateTimeFormatter.ofPattern("d MMM, HH:mm").format(saved)
    }
}
