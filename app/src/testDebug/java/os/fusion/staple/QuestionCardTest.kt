package os.fusion.staple

import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

/** staple#409: a question on the phone. The clock is moved by hand, because a text cursor blinks for ever. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h915dp-xhdpi")
class QuestionCardTest {
    @get:Rule val rule = createComposeRule()
    private val now = Instant.parse("2026-12-19T14:22:00Z")
    private val sent = mutableListOf<Answer>()
    private val question = Question(
        id = "q-1", card = "STA-12", cardTitle = "Move the server to the new machine", askedBy = "Mack",
        question = "Can the server go down for two minutes tonight?", because = "Nobody uses it after eleven, and the update closes a known hole.",
        choices = listOf(Choice("choice_1", "Yes, tonight", "It's down for about two minutes at 23:00.", true), Choice("choice_2", "Wait until Sunday", "The old version stays on until then.", false)),
        ownWords = true, canAnswer = true, neededBy = "2026-12-19T21:00:00Z", askedAt = "2026-12-19T13:22:00Z", wording = "w1", url = "https://example.com/STA-12",
    )
    private var item by mutableStateOf(question)
    private var problem by mutableStateOf<AnswerProblem?>(null)

    private fun settle() {
        shadowOf(Looper.getMainLooper()).idle()   // hands a changed question to the screen before its next frame
        rule.mainClock.advanceTimeBy(400L)
    }
    private fun show() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            StapleTheme(darkTheme = false) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    QuestionCard(item, busy = false, problem = problem, open = {}, onAnswer = { _, a -> sent += a }, onDismissProblem = {}, now = now)
                }
            }
        }
        settle()
    }
    private fun tap(text: String) { rule.onNodeWithText(text, substring = true).performScrollTo().performClick(); settle() }

    @Test fun nothingIsChosenUntilHeChooses() {
        show()
        rule.onNodeWithText("Yes, tonight", substring = true).assertIsNotSelected()
        rule.onNodeWithText("Send answer").assertIsNotEnabled()
        tap("Wait until Sunday")
        rule.onNodeWithText("Wait until Sunday", substring = true).assertIsSelected()
        tap("Send answer")
        assertEquals(listOf<Answer>(Answer.Pick(question.choices[1])), sent)
    }

    @Test fun hisOwnWordsAreSentAsTypedAndSurviveAChangeOfMind() {
        show()
        tap("Answer in my own words")
        rule.onNodeWithText("Send answer").assertIsNotEnabled()
        rule.onNode(hasSetTextAction()).performTextInput(" Not tonight,\nask me on Sunday ")
        settle()
        tap("Yes, tonight"); tap("Answer in my own words"); tap("Send answer")
        assertEquals(listOf<Answer>(Answer.Words(" Not tonight,\nask me on Sunday ")), sent)
    }

    @Test fun whenTheQuestionChangesHeChoosesAgain() {
        show()
        tap("Yes, tonight")
        rule.onNodeWithText("Send answer").assertIsEnabled()
        rule.runOnUiThread {
            item = question.copy(question = "Can the server go down for two hours tonight?", wording = "w2")
            problem = AnswerProblem("q-1", question.question, "This question changed after you opened it, so nothing was saved.", settled = true)
        }
        settle()
        rule.onNodeWithText("Can the server go down for two hours tonight?").assertExists()
        rule.onNodeWithText("Yes, tonight", substring = true).assertIsNotSelected()
        rule.onNodeWithText("Send answer").assertIsNotEnabled()
        rule.onNodeWithText("This question changed after you opened it, so nothing was saved.").assertExists()
        rule.onRoot().captureRoboImage("build/outputs/screenshots/53_question_changed.png")
    }

    @Test fun oneThePhoneCantAnswerSaysWhere() {
        item = question.copy(canAnswer = false)
        show()
        rule.onNodeWithText("This one can't be answered here. Open it on the board.").assertExists()
        rule.onNodeWithText("Open it on the board").assertExists()
        rule.onNodeWithText("Send answer").assertDoesNotExist()
        rule.onRoot().captureRoboImage("build/outputs/screenshots/55_question_for_the_board.png")
    }

    private fun home(name: String, dark: Boolean, scale: Float = 1f, feed: Feed, failed: AnswerProblem? = null) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = scale)) {
                StapleTheme(darkTheme = dark) {
                    StapleScreenScaffold(Stage.Home, "0.1.42", true, SnackbarHostState(), {}, {}, {}) {
                        HomeScreen(
                            feed = feed, loading = false, pullRefreshing = false, showingCached = false, updatedAtLabel = "Updated just now", problem = null,
                            busyId = null, failedDecision = null, onRefresh = {}, onDecide = { _, _ -> }, onDismissFailedDecision = {}, now = now, answerProblem = failed,
                        )
                    }
                }
            }
        }
        settle()
        rule.onRoot().captureRoboImage("build/outputs/screenshots/$name.png")
    }
    private val approval = NeedsYou("ap-1", "approval", "Approve weekly backup schedule?", "Runs every Sunday.", "2026-12-19T13:22:00Z", null)
    private val list = Feed(listOf(approval), emptyList(), listOf(question))

    @Test fun pictureLight() = home("50_question_light", dark = false, feed = list)
    @Test fun pictureDark() = home("51_question_dark", dark = true, feed = list)
    @Test fun pictureLargeText() = home("52_question_large_text", dark = false, scale = 2f, feed = list)

    @Test fun anAnswerSomeoneElseGaveIsExplainedAfterTheCardHasGone() {
        home("54_question_already_answered", dark = false, feed = Feed(listOf(approval), emptyList()),
            failed = AnswerProblem("q-1", question.question, "This was already answered, so nothing was saved.", settled = true))
        rule.onNodeWithText("This was already answered, so nothing was saved.").assertExists()
        rule.onNodeWithText(question.question).assertExists()
    }
}
