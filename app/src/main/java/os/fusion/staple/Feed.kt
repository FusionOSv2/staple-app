package os.fusion.staple

import org.json.JSONArray
import org.json.JSONObject

/** Something waiting for Warwick: a Paperclip approval he can decide here, or a release waiting for his go. */
data class NeedsYou(
    val id: String,
    val kind: String,
    val title: String,
    val detail: String,
    val createdAt: String,
    val url: String?,
) {
    /** Only approvals are decided in the app; a release go-live stays a typed yes on the board for now. */
    val decidable: Boolean get() = kind == "approval"
}

/** Something happening: a build, a check or a release. */
data class Info(
    val id: String,
    val kind: String,
    val title: String,
    val status: String,
    val at: String,
    val url: String?,
)

data class Feed(val needsYou: List<NeedsYou>, val info: List<Info>)

/** Reads GET /api/phone/feed. An item without an id or a title is skipped; order is kept as the server sent it. */
object FeedParser {
    fun parse(json: String): Feed {
        val root = JSONObject(json)
        return Feed(
            needsYou = items(root.optJSONArray("needsYou")) { o ->
                NeedsYou(o.str("id")!!, o.str("kind") ?: "approval", o.str("title")!!, o.str("detail") ?: "", o.str("createdAt") ?: "", o.str("url"))
            },
            info = items(root.optJSONArray("info")) { o ->
                Info(o.str("id")!!, o.str("kind") ?: "build", o.str("title")!!, o.str("status") ?: "", o.str("at") ?: "", o.str("url"))
            },
        )
    }

    private fun <T> items(array: JSONArray?, make: (JSONObject) -> T): List<T> {
        if (array == null) return emptyList()
        val out = ArrayList<T>(array.length())
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            if (o.str("id") == null || o.str("title") == null) continue
            out.add(make(o))
        }
        return out
    }

    /** A non-blank string, or null. JSON null and missing both give null (org.json's optString would give "null"). */
    private fun JSONObject.str(key: String): String? =
        if (!has(key) || isNull(key)) null else get(key).toString().takeIf { it.isNotBlank() }
}
