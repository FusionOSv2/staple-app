package os.fusion.staple

/**
 * staple#409: staple-app://question/<id> opens the app at one question, for example from JARVIS. Any page or app can
 * open such a link, so it only says where to look: it picks no choice, sends nothing, and its text is never shown.
 */
data class QuestionLink(
    val id: String,
    /** Which tap this was, so the same link tapped twice goes there twice. */
    val tap: Long,
    /** A fresh list has had it. Until then it isn't shown: a saved list may still hold a question that has gone. */
    val found: Boolean = false,
    /** Warwick's answer to it, from this phone, was saved. Only then may it leave the list without a word. */
    val answered: Boolean = false,
    /** An answer was sent from this phone and no reply came back, so nobody here knows whether it was saved. */
    val unsure: Boolean = false,
)

private val QUESTION_LINK = Regex("staple-app://question/([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})/?")

/** The question's id, or null for anything that isn't exactly such a link. */
fun questionIdFrom(link: String?): String? = link?.let { QUESTION_LINK.matchEntire(it.trim())?.groupValues?.get(1) }

const val QUESTION_GONE = "That question isn't waiting for you any more."
const val QUESTION_GONE_UNSURE = "That question isn't waiting any more. Your answer may be the one that was saved."

/**
 * After a fresh list: the link to keep, and what to say if its question isn't there. While an answer to it is on its
 * way ([sending] is its id) nothing is said yet: the list read after the answer settles it.
 */
fun linkAfterRefresh(link: QuestionLink?, fresh: Feed, sending: String? = null): Pair<QuestionLink?, String?> = when {
    link == null -> null to null
    fresh.questions.any { it.id == link.id } -> link.copy(found = true) to null
    link.answered -> null to null
    link.id == sending -> link to null
    else -> null to if (link.unsure) QUESTION_GONE_UNSURE else QUESTION_GONE
}
