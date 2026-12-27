package os.fusion.staple

/**
 * staple#409: staple-app://question/<id> opens the app at one question, for example from JARVIS. Any page or app can
 * open such a link, so it only says where to look: it picks no choice, sends nothing, and its text is never shown.
 */
data class QuestionLink(
    val id: String,
    /** Which tap this was, so the same link tapped twice goes there twice. */
    val tap: Long,
    /** A fresh list has had it. Once it has, its leaving the list is ordinary. */
    val found: Boolean = false,
)

private val QUESTION_LINK = Regex("staple-app://question/([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})/?")

/** The question's id, or null for anything that isn't exactly such a link. */
fun questionIdFrom(link: String?): String? = link?.let { QUESTION_LINK.matchEntire(it.trim())?.groupValues?.get(1) }

const val QUESTION_GONE = "That question isn't waiting for you any more."

/** After a fresh list: the link to keep, and what to say if its question isn't there. */
fun linkAfterRefresh(link: QuestionLink?, fresh: Feed): Pair<QuestionLink?, String?> = when {
    link == null -> null to null
    fresh.questions.any { it.id == link.id } -> link.copy(found = true) to null
    link.found -> null to null
    else -> null to QUESTION_GONE
}
