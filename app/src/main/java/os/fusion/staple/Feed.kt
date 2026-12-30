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
    /** staple#504: stands for exactly what is shown, and goes back with his decision. An older board sends none. */
    val wording: String? = null,
    val canPassBack: Boolean = false,
    val passedBack: PassedBack? = null,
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
            // One asked again after he passed it back keeps its id, so it needs a new one here or he'd get no notice of it.
            needsYou.map { Waiting(if (it.passedBack == null) it.id else "${it.id}#${it.passedBack.at}", it.title, it.createdAt) }

    fun has(id: String): Boolean = questions.any { it.id == id } || needsYou.any { it.id == id }

    /** staple#504: one he has just passed back leaves at once, even if the list can't be read again yet. */
    fun without(id: String): Feed = copy(needsYou = needsYou.filter { it.id != id }, questions = questions.filter { it.id != id })
}

/** Reads GET /api/phone/feed. An item without an id or a title is skipped; order is kept as the server sent it. */
object FeedParser {
    fun parse(json: String): Feed {
        val root = JSONObject(json)
        return Feed(
            needsYou = items(root.optJSONArray("needsYou")) { o ->
                val wording = o.str("wording")
                NeedsYou(
                    o.str("id")!!, o.str("kind") ?: "approval", o.str("title")!!, o.str("detail") ?: "", o.str("createdAt") ?: "", o.str("url"),
                    wording = wording, canPassBack = wording != null && o.optBoolean("canPassBack", false), passedBack = passedBack(o),
                )
            },
            info = items(root.optJSONArray("info")) { o ->
                Info(o.str("id")!!, o.str("kind") ?: "build", o.str("title")!!, o.str("status") ?: "", o.str("at") ?: "", o.str("url"))
            },
            questions = questions(root.optJSONArray("questions")),
        )
    }

    /**
     * staple#409. An older server sends none. Nothing the server lists is ever dropped: a question this app can't show whole
     * keeps its place in the list and is answered on the board.
     */
    private fun questions(array: JSONArray?): List<Question> {
        if (array == null) return emptyList()
        return (0 until array.length()).map { i -> question(array.optJSONObject(i) ?: JSONObject(), i) }.distinctBy { it.id }
    }

    private fun question(o: JSONObject, index: Int): Question {
        val sent = o.optJSONArray("choices")
        val choices = objects(sent).mapNotNull { c ->
            val id = c.str("id")
            val label = c.str("label")
            if (id == null || label == null) null else Choice(id, label, c.str("detail") ?: "", c.optBoolean("pick", false))
        }
        val words = o.str("question")
        val wording = o.str("wording")
        val ownWords = o.optBoolean("ownWords", false)
        val whole = o.str("id") != null && words != null && wording != null &&
            choices.size == (sent?.length() ?: 0) && choices.distinctBy { it.id }.size == choices.size && (choices.isNotEmpty() || ownWords)
        return Question(
            id = o.str("id") ?: "unreadable-$index",
            card = o.str("card") ?: "",
            cardTitle = o.str("cardTitle") ?: "",
            askedBy = o.str("askedBy"),
            question = words ?: "A question this app can't show",
            because = o.str("because") ?: "",
            choices = choices,
            ownWords = ownWords,
            canAnswer = whole && o.optBoolean("canAnswer", false),
            neededBy = o.str("neededBy"),
            askedAt = o.str("askedAt") ?: "",
            wording = wording ?: "",
            url = o.str("url"),
            canPassBack = o.str("id") != null && wording != null && o.optBoolean("canPassBack", false),
            passedBack = passedBack(o),
        )
    }

    private fun passedBack(o: JSONObject): PassedBack? = o.optJSONObject("passedBack")?.let { PassedBack(it.str("at") ?: "", it.str("reason")) }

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
