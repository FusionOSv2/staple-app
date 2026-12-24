package os.fusion.staple

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** staple#404: the small window a JARVIS button opens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h915dp-xhdpi")
class JarvisDialogTest {
    @get:Rule val rule = createComposeRule()
    private val did = mutableListOf<String>()

    /** The clock is moved by hand: a text cursor blinks for ever, so waiting for the window to go still never ends. */
    private fun show(step: JarvisStep, opens: Boolean = true) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            StapleTheme(darkTheme = false) {
                JarvisDialog(step, opens, onSave = { did += "save $it" }, onRetry = { did += "retry" }, onChange = { did += "change" }, onClose = { did += "close" })
            }
        }
        settle()
    }
    private fun settle() = rule.mainClock.advanceTimeBy(400L)

    @Test fun asksForTheAddressOnce() {
        show(JarvisStep.Address(""))
        rule.onNodeWithText("Save and open").assertIsNotEnabled()
        rule.onNode(hasSetTextAction()).performTextInput("jarvis.example:8443/chat")
        settle()
        rule.onNodeWithText("Save and open").assertIsEnabled()
        rule.onNode(isDialog()).captureRoboImage("build/outputs/screenshots/40_jarvis_address.png")
        rule.onNodeWithText("Save and open").performClick()
        assertEquals(listOf("save https://jarvis.example:8443"), did)
    }

    @Test fun aProblemIsPlainAndCanBeTriedAgain() {
        show(JarvisStep.Problem("Can't reach JARVIS. Is Tailscale on?"))
        rule.onNodeWithText("Can't reach JARVIS. Is Tailscale on?").assertExists()
        rule.onNode(isDialog()).captureRoboImage("build/outputs/screenshots/41_jarvis_problem.png")
        for (b in listOf("Try again", "Change address", "Close")) rule.onNodeWithText(b).performClick()
        assertEquals(listOf("retry", "change", "close"), did)
    }

    @Test fun fromTheMenuItOnlySaves() {
        show(JarvisStep.Address("https://jarvis.example"), opens = false)
        rule.onNodeWithText("Save").performClick()
        assertEquals(listOf("save https://jarvis.example"), did)
    }
}
