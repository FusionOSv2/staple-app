package os.fusion.staple

import android.os.Looper
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

/**
 * #275: proves cached content renders immediately before the network returns, and that offline
 * and failed-decision states stay actionable.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h915dp-xxhdpi")
class CacheFirstComposeTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val fixedNow = Instant.parse("2026-12-19T14:22:00Z")

    @Test fun cachedContentShowsBeforeNetworkReturns() {
        val cachedFeed = Feed(
            needsYou = listOf(
                NeedsYou("ap-cached", "approval", "Cached approval: Renew cert", "Saved locally", "2026-12-19T13:00:00Z", null),
            ),
            info = emptyList(),
        )
        val freshFeed = Feed(
            needsYou = listOf(
                NeedsYou("ap-fresh", "approval", "Fresh approval: Deploy v2.4", "Just fetched", "2026-12-19T14:20:00Z", null),
            ),
            info = emptyList(),
        )
        val networkReply = CompletableDeferred<Feed>()
        val startup = planStartup(
            hasPairing = true,
            previouslyApproved = true,
            cached = CachedFeed(cachedFeed, fixedNow.minusSeconds(120).toEpochMilli()),
        )
        var currentFeed by mutableStateOf(startup.feed!!)
        var showingCached by mutableStateOf(startup.showingCached)
        var loading by mutableStateOf(true)

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            StapleTheme(darkTheme = false) {
                LaunchedEffect(Unit) {
                    val fresh = networkReply.await()
                    currentFeed = fresh
                    showingCached = false
                    loading = false
                }
                StapleScreenScaffold(
                    stage = startup.stage,
                    versionName = "0.1.42",
                    notificationsActive = true,
                    snackbar = SnackbarHostState(),
                    onOpenNotifications = {},
                    onRefresh = {},
                    onStartOver = {},
                ) {
                    HomeScreen(
                        feed = currentFeed,
                        loading = loading,
                        pullRefreshing = false,
                        showingCached = showingCached,
                        updatedAtLabel = "Updated at 14:20",
                        problem = null,
                        busyId = null,
                        failedDecision = null,
                        onRefresh = {},
                        onDecide = { _, _ -> },
                        onDismissFailedDecision = {},
                        now = fixedNow,
                    )
                }
            }
        }

        // Before the network call completes, cached content is already visible.
        composeTestRule.mainClock.advanceTimeBy(100L)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(networkReply.isCompleted)
        composeTestRule.onNodeWithText("Cached approval: Renew cert").assertIsDisplayed()
        composeTestRule.onNodeWithText("Refreshing…").assertIsDisplayed()
        composeTestRule.onNodeWithText("Fresh approval: Deploy v2.4").assertDoesNotExist()

        // Once the network returns, the screen updates to the fresh feed.
        composeTestRule.runOnUiThread { networkReply.complete(freshFeed) }
        shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.mainClock.advanceTimeBy(100L)
        shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.onNodeWithText("Fresh approval: Deploy v2.4").assertIsDisplayed()
        composeTestRule.onNodeWithText("Cached approval: Renew cert").assertDoesNotExist()
    }

    @Test fun failedDecisionShowsRetryButtonAndInvokesCallback() {
        val item = NeedsYou("ap-1", "approval", "Approve weekly backup?", "Runs Sunday morning", "2026-12-19T14:15:00Z", null)
        var retried: Pair<String, Boolean>? = null

        composeTestRule.setContent {
            StapleTheme(darkTheme = false) {
                HomeScreen(
                    feed = Feed(listOf(item), emptyList()),
                    loading = false,
                    pullRefreshing = false,
                    showingCached = false,
                    updatedAtLabel = "Updated just now",
                    problem = null,
                    busyId = null,
                    failedDecision = FailedDecision(item, approve = true, message = "Can't reach Staple. Is Tailscale on?"),
                    onRefresh = {},
                    onDecide = { target, approve -> retried = target.id to approve },
                    onDismissFailedDecision = {},
                    now = fixedNow,
                )
            }
        }

        composeTestRule.onNodeWithText("Couldn't send Approve").assertIsDisplayed()
        composeTestRule.onNodeWithText("Retry Approve").performClick()
        assertEquals("ap-1" to true, retried)
    }

    @Test fun offlineWithCacheKeepsItemsVisibleAndShowsTips() {
        val item = NeedsYou("ap-1", "approval", "Approve weekly backup?", "Runs Sunday morning", "2026-12-19T14:15:00Z", null)
        composeTestRule.setContent {
            StapleTheme(darkTheme = false) {
                HomeScreen(
                    feed = Feed(listOf(item), emptyList()),
                    loading = false,
                    pullRefreshing = false,
                    showingCached = true,
                    updatedAtLabel = "Updated at 13:50",
                    problem = "Can't reach Staple. Is Tailscale on?",
                    busyId = null,
                    failedDecision = null,
                    onRefresh = {},
                    onDecide = { _, _ -> },
                    onDismissFailedDecision = {},
                    now = fixedNow,
                )
            }
        }

        composeTestRule.onNodeWithText("Approve weekly backup?").assertIsDisplayed()
        composeTestRule.onNodeWithText("Check that Tailscale is turned on and signed in.").assertIsDisplayed()
        composeTestRule.onNodeWithText("Try again").assertIsDisplayed()
    }
}
