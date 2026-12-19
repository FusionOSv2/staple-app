package os.fusion.staple

import android.os.Looper
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

/**
 * #275: renders every Staple App screen in light and dark mode (plus largest system font size)
 * on the JVM with no device, saved to app/build/outputs/screenshots/ for PR inspection.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h915dp-xxhdpi")
class ScreenshotTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val fixedNow = Instant.parse("2026-12-19T14:22:00Z")
    private val version = "0.1.42"
    private val deviceFp = "a1b2 c3d4 e5f6 7890"
    private val decideFp = "1122 3344 5566 7788"

    private val sampleInfo = listOf(
        Info("b-1", "build", "PR 142 CI checks", "passed", "2026-12-19T14:12:00Z", "https://example.com/runs/142"),
        Info("c-2", "check", "Nightly security scan", "running", "2026-12-19T13:45:00Z", "https://example.com/runs/141"),
        Info("r-3", "release", "Release 11 rollout", "done", "2026-12-18T16:00:00Z", null),
    )

    private val oneItem = NeedsYou(
        id = "ap-1",
        kind = "approval",
        title = "Approve staging deploy v2.4?",
        detail = "Updates the API container and runs one additive migration.",
        createdAt = "2026-12-19T14:17:00Z",
        url = "https://example.com/approvals/ap-1",
    )

    private val manyItems = listOf(
        oneItem,
        NeedsYou(
            id = "ap-2",
            kind = "approval",
            title = "Approve weekly backup schedule?",
            detail = "Runs every Sunday at 03:00 UTC with 14-day retention.",
            createdAt = "2026-12-19T13:22:00Z",
            url = "https://example.com/approvals/ap-2",
        ),
        NeedsYou(
            id = "rel-3",
            kind = "release",
            title = "Release 12 go-live",
            detail = "3 items bundled and passing checks.",
            createdAt = "2026-12-19T11:22:00Z",
            url = null,
        ),
    )

    private fun capture(
        name: String,
        darkTheme: Boolean,
        stage: Stage,
        fontScale: Float = 1f,
        content: @Composable () -> Unit,
    ) {
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = fontScale)) {
                StapleTheme(darkTheme = darkTheme) {
                    StapleScreenScaffold(
                        stage = stage,
                        versionName = version,
                        notificationsActive = true,
                        snackbar = SnackbarHostState(),
                        onOpenNotifications = {},
                        onRefresh = {},
                        onStartOver = {},
                        content = content,
                    )
                }
            }
        }
        composeTestRule.mainClock.advanceTimeBy(400L)
        shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.onRoot().captureRoboImage(filePath = "build/outputs/screenshots/$name.png")
    }

    @Composable
    private fun SetupContent() {
        SetupScreen(loading = false, problem = null, onFingerprintSettings = {}, onPair = {})
    }

    @Composable
    private fun WaitingContent() {
        WaitingScreen(
            deviceFingerprint = deviceFp,
            decideFingerprint = decideFp,
            loading = false,
            problem = null,
            onCheck = {},
            onStartOver = {},
        )
    }

    @Composable
    private fun HomeEmptyContent() {
        HomeScreen(
            feed = Feed(emptyList(), sampleInfo.take(2)),
            loading = false,
            pullRefreshing = false,
            showingCached = false,
            updatedAtLabel = "Updated just now",
            problem = null,
            busyId = null,
            failedDecision = null,
            onRefresh = {},
            onDecide = { _, _ -> },
            onDismissFailedDecision = {},
            now = fixedNow,
        )
    }

    @Composable
    private fun HomeOneContent() {
        HomeScreen(
            feed = Feed(listOf(oneItem), sampleInfo.take(2)),
            loading = false,
            pullRefreshing = false,
            showingCached = false,
            updatedAtLabel = "Updated just now",
            problem = null,
            busyId = null,
            failedDecision = null,
            onRefresh = {},
            onDecide = { _, _ -> },
            onDismissFailedDecision = {},
            now = fixedNow,
        )
    }

    @Composable
    private fun HomeManyContent() {
        HomeScreen(
            feed = Feed(manyItems, sampleInfo),
            loading = false,
            pullRefreshing = false,
            showingCached = false,
            updatedAtLabel = "Updated just now",
            problem = null,
            busyId = null,
            failedDecision = null,
            onRefresh = {},
            onDecide = { _, _ -> },
            onDismissFailedDecision = {},
            now = fixedNow,
        )
    }

    @Composable
    private fun UnreachableContent() {
        UnreachableScreen(
            message = "Can't reach Staple. Is Tailscale on?",
            loading = false,
            onRetry = {},
            onStartOver = {},
        )
    }

    @Composable
    private fun CachedOfflineContent() {
        HomeScreen(
            feed = Feed(listOf(oneItem), sampleInfo.take(1)),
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

    @Composable
    private fun FailedDecisionContent() {
        HomeScreen(
            feed = Feed(manyItems.take(2), sampleInfo.take(1)),
            loading = false,
            pullRefreshing = false,
            showingCached = false,
            updatedAtLabel = "Updated just now",
            problem = null,
            busyId = null,
            failedDecision = FailedDecision(
                item = oneItem,
                approve = true,
                message = "Can't reach Staple. Is Tailscale on?",
            ),
            onRefresh = {},
            onDecide = { _, _ -> },
            onDismissFailedDecision = {},
            now = fixedNow,
        )
    }

    @Composable
    private fun LoadingContent() {
        LoadingScreen(onStartOver = {})
    }

    @Test fun s01_setup_light() = capture("01_setup_light", darkTheme = false, stage = Stage.Setup) { SetupContent() }
    @Test fun s02_setup_dark() = capture("02_setup_dark", darkTheme = true, stage = Stage.Setup) { SetupContent() }
    @Test fun s03_waiting_light() = capture("03_waiting_light", darkTheme = false, stage = Stage.Waiting) { WaitingContent() }
    @Test fun s04_waiting_dark() = capture("04_waiting_dark", darkTheme = true, stage = Stage.Waiting) { WaitingContent() }
    @Test fun s05_home_empty_light() = capture("05_home_empty_light", darkTheme = false, stage = Stage.Home) { HomeEmptyContent() }
    @Test fun s06_home_empty_dark() = capture("06_home_empty_dark", darkTheme = true, stage = Stage.Home) { HomeEmptyContent() }
    @Test fun s07_home_one_item_light() = capture("07_home_one_item_light", darkTheme = false, stage = Stage.Home) { HomeOneContent() }
    @Test fun s08_home_one_item_dark() = capture("08_home_one_item_dark", darkTheme = true, stage = Stage.Home) { HomeOneContent() }
    @Test fun s09_home_many_items_light() = capture("09_home_many_items_light", darkTheme = false, stage = Stage.Home) { HomeManyContent() }
    @Test fun s10_home_many_items_dark() = capture("10_home_many_items_dark", darkTheme = true, stage = Stage.Home) { HomeManyContent() }
    @Test fun s11_unreachable_light() = capture("11_unreachable_light", darkTheme = false, stage = Stage.Unreachable) { UnreachableContent() }
    @Test fun s12_unreachable_dark() = capture("12_unreachable_dark", darkTheme = true, stage = Stage.Unreachable) { UnreachableContent() }
    @Test fun s13_home_cached_offline_light() = capture("13_home_cached_offline_light", darkTheme = false, stage = Stage.Home) { CachedOfflineContent() }
    @Test fun s14_home_cached_offline_dark() = capture("14_home_cached_offline_dark", darkTheme = true, stage = Stage.Home) { CachedOfflineContent() }
    @Test fun s15_failed_decision_light() = capture("15_failed_decision_light", darkTheme = false, stage = Stage.Home) { FailedDecisionContent() }
    @Test fun s16_failed_decision_dark() = capture("16_failed_decision_dark", darkTheme = true, stage = Stage.Home) { FailedDecisionContent() }
    @Test fun s17_loading_light() = capture("17_loading_light", darkTheme = false, stage = Stage.Loading) { LoadingContent() }
    @Test fun s18_loading_dark() = capture("18_loading_dark", darkTheme = true, stage = Stage.Loading) { LoadingContent() }
    @Test fun s19_setup_large_text_light() = capture("19_setup_large_text_light", darkTheme = false, stage = Stage.Setup, fontScale = 2.0f) { SetupContent() }
    @Test fun s20_waiting_large_text_light() = capture("20_waiting_large_text_light", darkTheme = false, stage = Stage.Waiting, fontScale = 2.0f) { WaitingContent() }
    @Test fun s21_home_many_large_text_light() = capture("21_home_many_large_text_light", darkTheme = false, stage = Stage.Home, fontScale = 2.0f) { HomeManyContent() }
    @Test fun s22_failed_decision_large_text_dark() = capture("22_failed_decision_large_text_dark", darkTheme = true, stage = Stage.Home, fontScale = 2.0f) { FailedDecisionContent() }
    @Test fun s23_unreachable_large_text_dark() = capture("23_unreachable_large_text_dark", darkTheme = true, stage = Stage.Unreachable, fontScale = 2.0f) { UnreachableContent() }
}
