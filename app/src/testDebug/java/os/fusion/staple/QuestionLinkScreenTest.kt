package os.fusion.staple

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

/** staple#409: the app opens at the question a link names, with nothing chosen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h915dp-xhdpi")
class QuestionLinkScreenTest {
    @get:Rule val rule = createComposeRule()
    private val now = Instant.parse("2026-12-19T14:22:00Z")
    private val sent = mutableListOf<Answer>()
    private fun question(n: Int) = Question(
        id = "q-$n", card = "STA-$n", cardTitle = "Made-up card $n", askedBy = "Mack", question = "Made-up question number $n?", because = "Because of $n.",
        choices = listOf(Choice("choice_1", "Yes to $n", "", true), Choice("choice_2", "No to $n", "", false)),
        ownWords = true, canAnswer = true, neededBy = null, askedAt = "2026-12-19T13:22:00Z", wording = "w$n", url = null,
    )
    private var feed by mutableStateOf(Feed(emptyList(), emptyList(), (1..8).map { question(it) }))
    private var link by mutableStateOf<QuestionLink?>(null)
    private var problem by mutableStateOf<String?>(null)
    private var answerProblem by mutableStateOf<AnswerProblem?>(null)

    private fun settle() {
        // Tells the screen what the test has just changed. Without it, that depends on which test ran before.
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(600L)
    }
    private fun show() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            StapleTheme(darkTheme = false) {
                HomeScreen(
                    feed = feed, loading = false, pullRefreshing = false, showingCached = false, updatedAtLabel = "Updated just now", problem = problem,
                    busyId = null, failedDecision = null, onRefresh = {}, onDecide = { _, _ -> }, onDismissFailedDecision = {}, now = now,
                    onAnswer = { _, a -> sent += a }, questionLink = link, answerProblem = answerProblem,
                )
            }
        }
        settle()
    }

    /** Its own card is the first on the screen, not one near it. The one before may leave a sliver in the margin. */
    private fun atTheTop(n: Int) {
        val at = rule.onNodeWithText("Made-up question number $n?").assertIsDisplayed().getUnclippedBoundsInRoot().top
        assertTrue("question $n is at $at", at < 100.dp)
        rule.onNodeWithText("Made-up question number ${n - 1}?").assertIsNotDisplayed()
    }

    @Test fun itOpensAtTheQuestionWithNothingChosen() {
        show()
        rule.onNodeWithText("Made-up question number 6?").assertDoesNotExist()
        link = QuestionLink("q-6", 1)
        settle()
        atTheTop(6)
        rule.onNodeWithText("Yes to 6", substring = true).assertIsNotSelected()
        rule.onNodeWithText("No to 6", substring = true).assertIsNotSelected()
        assertTrue(sent.isEmpty())
    }

    @Test fun aRowAboveTheListDoesntPutItOut() {
        answerProblem = AnswerProblem("gone", "An older question?", "This question is no longer there, so nothing was saved.", settled = true)
        link = QuestionLink("q-6", 1)
        show()
        atTheTop(6)
    }

    @Test fun aListThatCantBeReadIsSaidWhereverHeIs() {
        link = QuestionLink("q-6", 1, found = true)
        show()
        atTheTop(6)
        rule.onNodeWithText("Yes to 6", substring = true).performClick()
        settle()
        problem = "Can't reach Staple. Is Tailscale on?"
        settle()
        rule.onNodeWithText("Can't reach Staple").assertIsDisplayed()
        // The question stays just under it, with his choice kept.
        rule.onNodeWithText("Made-up question number 6?").assertIsDisplayed()
        rule.onNodeWithText("Made-up question number 5?").assertIsNotDisplayed()
        rule.onNodeWithText("Yes to 6", substring = true).assertIsSelected()
        rule.onRoot().captureRoboImage("build/outputs/screenshots/56_cant_reach_with_linked_question.png")
        problem = null
        settle()
        atTheTop(6)
        assertTrue(sent.isEmpty())
    }

    @Test fun aListThatCantBeReadIsSaidAtTheTopToo() {
        show()
        problem = "Can't reach Staple. Is Tailscale on?"
        settle()
        rule.onNodeWithText("Can't reach Staple").assertIsDisplayed()
        rule.onNodeWithText("Made-up question number 1?").assertIsDisplayed()
    }

    @Test @Config(fontScale = 2f) fun withVeryLargeTextTheListStillHasRoom() {
        problem = "Can't reach Staple. Is Tailscale on?"
        link = QuestionLink("q-6", 1, found = true)
        show()
        rule.onNodeWithText("Can't reach Staple").assertIsDisplayed()
        rule.onNodeWithText("Made-up question number 6?").assertIsDisplayed()
        rule.onRoot().captureRoboImage("build/outputs/screenshots/57_cant_reach_very_large_text.png")
    }

    @Test fun itWaitsForTheQuestionToArrive() {
        val all = feed
        feed = Feed(emptyList(), emptyList(), listOf(question(1)))
        link = QuestionLink("q-7", 1)
        show()
        rule.onNodeWithText("Made-up question number 1?").assertIsDisplayed()
        feed = all
        settle()
        rule.onNodeWithText("Made-up question number 7?").assertIsDisplayed()
    }

    @Test fun thePhoneGivesTheLinkToStaple() {
        val context: Context = RuntimeEnvironment.getApplication()
        fun opens(uri: String) = context.packageManager.resolveActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(context.packageName), 0,
        )?.activityInfo?.name
        assertEquals("os.fusion.staple.MainActivity", opens("staple-app://question/3f2b8c1e-0a4d-4c55-9b7e-1d2c3b4a5f60"))
        assertNull(opens("staple-app://approval/3f2b8c1e-0a4d-4c55-9b7e-1d2c3b4a5f60"))
    }
}
