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

/** One thing waiting for Warwick, as the widget and the notice need it: a question's own words stay inside the app. */
data class Waiting(val id: String, val title: String, val at: String)

data class Feed(val needsYou: List<NeedsYou>, val info: List<Info>, val questions: List<Question> = emptyList()) {
    /** Everything that needs him, questions first, in the server's order (soonest deadline, then longest waiting). */
    val waiting: List<Waiting> get() =
        questions.map { Waiting(it.id, "A question from ${it.askedBy ?: "an agent"}", it.askedAt) } +
            needsYou.map { Waiting(it.id, it.title, it.createdAt) }
}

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
            questions = questions(root.optJSONArray("questions")),
        )
    }

    /** staple#409. An older server sends none. One without its wording can't be answered safely, so it's skipped. */
    private fun questions(array: JSONArray?): List<Question> = objects(array).mapNotNull { o ->
        Question(
            id = o.str("id") ?: return@mapNotNull null,
            card = o.str("card") ?: "",
            cardTitle = o.str("cardTitle") ?: "",
            askedBy = o.str("askedBy"),
            question = o.str("question") ?: return@mapNotNull null,
            because = o.str("because") ?: "",
            choices = objects(o.optJSONArray("choices")).mapNotNull { c ->
                Choice(c.str("id") ?: return@mapNotNull null, c.str("label") ?: return@mapNotNull null, c.str("detail") ?: "", c.optBoolean("pick", false))
            },
            ownWords = o.optBoolean("ownWords", false),
            canAnswer = o.optBoolean("canAnswer", false),
            neededBy = o.str("neededBy"),
            askedAt = o.str("askedAt") ?: "",
            wording = o.str("wording") ?: return@mapNotNull null,
            url = o.str("url"),
        )
    }

    private fun objects(array: JSONArray?): List<JSONObject> =
        if (array == null) emptyList() else (0 until array.length()).mapNotNull { array.optJSONObject(it) }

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
