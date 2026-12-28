package os.fusion.staple

import android.os.Looper
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

/** staple#504: Pass back on both kinds of card, with its box shut and open. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h915dp-xhdpi")
class PassBackCardTest {
    @get:Rule val rule = createComposeRule()
    private val passed = mutableListOf<Pair<PassBack, String?>>()
    private val others = mutableListOf<String>()
    private val approval = NeedsYou("ap-1", "approval", "Switch the nightly copy on?", "It runs at two in the morning and takes a minute.",
        "2026-12-28T13:22:00Z", null, wording = "aw", canPassBack = true)
    private val question = Question(
        id = "q-1", card = "STA-12", cardTitle = "Move the server to the new machine", askedBy = "Mack",
        question = "Can the server go down for two minutes tonight?", because = "Nobody uses it after eleven.",
        choices = listOf(Choice("choice_1", "Yes, tonight", "", true), Choice("choice_2", "Wait until Sunday", "", false)),
        ownWords = false, canAnswer = true, neededBy = null, askedAt = "2026-12-28T13:22:00Z", wording = "qw", url = null, canPassBack = true,
    )
    private var feed by mutableStateOf(Feed(emptyList(), emptyList()))
    private var problem by mutableStateOf<AnswerProblem?>(null)

    private fun settle() {
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(400L)
    }
    private fun show(start: Feed, dark: Boolean = false, scale: Float = 1f) {
        feed = start
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = scale)) {
                StapleTheme(darkTheme = dark) {
                    StapleScreenScaffold(Stage.Home, "0.1.42", true, SnackbarHostState(), {}, {}, {}) {
                        HomeScreen(
                            feed = feed, loading = false, pullRefreshing = false, showingCached = false, updatedAtLabel = "Updated just now", problem = null,
                            busyId = null, failedDecision = null, onRefresh = {}, onDecide = { i, yes -> others += "${i.id} $yes" }, onDismissFailedDecision = {},
                            now = Instant.parse("2026-12-28T14:22:00Z"), answerProblem = problem, onAnswer = { q, _ -> others += q.id },
                            onPassBack = { item, reason -> passed += item to reason },
                        )
                    }
                }
            }
        }
        settle()
    }
    private fun tap(text: String) { rule.onNodeWithText(text).performScrollTo().performClick(); settle() }
    private fun type(text: String) { rule.onNode(hasSetTextAction()).performTextInput(text); settle() }
    private fun picture(name: String) { rule.onRoot().captureRoboImage("build/outputs/screenshots/$name.png") }
    private val oneApproval = Feed(listOf(approval), emptyList())
    private val oneQuestion = Feed(emptyList(), emptyList(), listOf(question))

    @Test fun anApprovalGoesBackWithTheBoxEmpty() {
        show(oneApproval)
        picture("60_pass_back_approval_shut")
        tap("Pass back")
        assertTrue("opening the box sends nothing", passed.isEmpty())
        rule.onNodeWithText("Approve").assertDoesNotExist()
        picture("61_pass_back_approval_open")
        tap("Pass back")
        assertEquals(listOf(PassBack("approval", "ap-1", approval.title, "aw") to null), passed)
        assertTrue("it is never a yes, a no or an answer", others.isEmpty())
    }

    @Test fun aQuestionGoesBackWithHisReasonAsTyped() {
        show(oneQuestion)
        picture("62_pass_back_question_shut")
        tap("Pass back")
        rule.onNodeWithText("Send answer").assertDoesNotExist()
        type("What are you on about?\nSay it in plain English ")
        picture("63_pass_back_question_open")
        tap("Pass back")
        assertEquals(listOf(PassBack("question", "q-1", question.question, "qw") to "What are you on about?\nSay it in plain English "), passed)
        assertTrue(others.isEmpty())
    }

    @Test fun cancelPutsTheButtonsBackAndSendsNothing() {
        show(oneApproval)
        tap("Pass back"); tap("Cancel")
        rule.onNodeWithText("Approve").assertExists(); rule.onNodeWithText("Reject").assertExists()
        assertTrue(passed.isEmpty() && others.isEmpty())
    }

    @Test fun whenItDoesntArriveTheReasonIsStillThereToSendAgain() {
        show(oneApproval)
        tap("Pass back"); type("Too vague"); tap("Pass back")
        rule.runOnUiThread { problem = passBackProblemFor(approval.toPassBack(), java.net.SocketTimeoutException()) }
        settle()
        rule.onNodeWithText("It may not have been passed back").assertExists()
        picture("64_pass_back_not_sent")
        tap("Pass back")
        assertEquals(listOf<String?>("Too vague", "Too vague"), passed.map { it.second })
    }

    @Test fun askedAgainItShowsWhyItWentBackAndTheBoxIsShut() {
        show(oneApproval)
        tap("Pass back"); type("Too vague")
        rule.runOnUiThread {
            feed = Feed(listOf(approval.copy(title = "Copy the files every night at two?", wording = "aw2", passedBack = PassedBack("2026-12-28T14:00:00Z", "Too vague"))), emptyList())
        }
        settle()
        rule.onNodeWithText("Passed back before: “Too vague”").assertExists()
        rule.onNodeWithText("Approve").assertExists()
        picture("65_pass_back_asked_again")
        tap("Pass back"); tap("Pass back")
        assertEquals("the old reason isn't sent again", listOf<String?>(null), passed.map { it.second })
    }

    @Test fun anOlderBoardShowsNoPassBack() {
        show(Feed(listOf(approval.copy(canPassBack = false)), emptyList(), listOf(question.copy(canPassBack = false))))
        rule.onNodeWithText("Pass back").assertDoesNotExist()
        rule.onNodeWithText("Send answer").assertExists()
    }

    @Test fun oneThePhoneCantAnswerCanStillGoBack() {
        show(Feed(emptyList(), emptyList(), listOf(question.copy(canAnswer = false))))
        tap("Pass back"); tap("Pass back")
        assertEquals(listOf("q-1"), passed.map { it.first.id })
    }

    @Test fun pictureDark() { show(oneApproval, dark = true); tap("Pass back"); type("Say it in plain English"); picture("66_pass_back_open_dark") }
    @Test fun pictureLargeText() { show(oneApproval, scale = 2f); picture("67_pass_back_shut_large_text"); tap("Pass back"); picture("68_pass_back_open_large_text") }
}
