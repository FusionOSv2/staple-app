package os.fusion.staple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** staple#409: a link to one question. */
class QuestionLinkTest {
    private val id = "3f2b8c1e-0a4d-4c55-9b7e-1d2c3b4a5f60"
    private fun question(id: String) = Question(id, "STA-12", "", "Mack", "Made up?", "", emptyList(), true, true, null, "", "w", null)
    private fun feed(vararg ids: String) = Feed(emptyList(), emptyList(), ids.map { question(it) })

    @Test fun onlyAnExactLinkNamesAQuestion() {
        assertEquals(id, questionIdFrom("staple-app://question/$id"))
        assertEquals(id, questionIdFrom("staple-app://question/$id/"))
        for (bad in listOf(
            null, "", "staple-app://question/", "staple-app://question/12", "staple-app://approval/$id", "https://question/$id",
            "staple-app://question/$id?choice=choice_1", "staple-app://question/$id#yes", "staple-app://question/$id/choice_1", "x staple-app://question/$id",
        )) assertNull("$bad", questionIdFrom(bad))
    }

    @Test fun aQuestionThatIsntWaitingIsSaidOnce() {
        val (kept, said) = linkAfterRefresh(QuestionLink(id, 1), feed("another"))
        assertNull(kept)
        assertEquals(QUESTION_GONE, said)
        assertEquals(null to null, linkAfterRefresh(kept, feed("another")))
    }

    @Test fun onceFoundItLeavesQuietlyWhenItsAnswered() {
        val (kept, said) = linkAfterRefresh(QuestionLink(id, 1), feed("another", id))
        assertNull(said)
        assertEquals(QuestionLink(id, 1, found = true), kept)
        assertEquals(null to null, linkAfterRefresh(kept!!.copy(answered = true), feed("another")))
    }

    @Test fun withdrawnWhileItsBeingReadIsSaidOnce() {
        val open = linkAfterRefresh(QuestionLink(id, 1), feed("another", id)).first
        val (kept, said) = linkAfterRefresh(open, feed("another"))
        assertNull(kept)
        assertEquals(QUESTION_GONE, said)
        assertEquals(null to null, linkAfterRefresh(kept, feed("another")))
    }

    @Test fun aListReadWhileTheAnswerIsOnItsWaySaysNothingYet() {
        val open = QuestionLink(id, 1, found = true)
        assertEquals(open to null, linkAfterRefresh(open, feed("another"), sending = id))
        assertEquals("another one's answer changes nothing", null to QUESTION_GONE, linkAfterRefresh(open, feed("another"), sending = "another"))
        assertEquals("nothing was sent", null to QUESTION_GONE, linkAfterRefresh(open, feed("another")))
    }

    @Test fun anAnswerWithNoReplyIsSaidToBePerhapsTheOneSaved() {
        val open = QuestionLink(id, 1, found = true)
        // The list read while the answer was on its way had already lost it. Then no reply came, and the list is read again.
        val waiting = linkAfterRefresh(open, feed("another"), sending = id).first!!.copy(unsure = true)
        val (kept, said) = linkAfterRefresh(waiting, feed("another"))
        assertNull(kept)
        assertEquals(QUESTION_GONE_UNSURE, said)
        assertEquals(null to null, linkAfterRefresh(kept, feed("another")))
        assertEquals("still there, so it can be sent again", waiting to null, linkAfterRefresh(waiting, feed(id)))
        assertEquals("sent again, and saved", null to null, linkAfterRefresh(waiting.copy(answered = true), feed("another")))
    }
}
