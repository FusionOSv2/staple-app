package os.fusion.staple

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** #275: confirms StapleTheme follows Android's light and dark system setting. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SystemThemeTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    @Config(qualifiers = "w411dp-h915dp-xxhdpi-notnight")
    fun followsSystemLightTheme() {
        var background: Color? = null
        composeTestRule.setContent {
            StapleTheme {
                background = MaterialTheme.colorScheme.background
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(StapleLightColors.background, background)
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp-xxhdpi-night")
    fun followsSystemDarkTheme() {
        var background: Color? = null
        composeTestRule.setContent {
            StapleTheme {
                background = MaterialTheme.colorScheme.background
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(StapleDarkColors.background, background)
    }
}
