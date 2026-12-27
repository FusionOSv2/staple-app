package os.fusion.staple

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Instant

internal const val NO_FINGERPRINT =
    "This phone has no fingerprint set up. Decisions are signed with your fingerprint, so add one in the phone's settings, then pair."

@Composable
internal fun StapleScreenScaffold(
    stage: Stage,
    versionName: String,
    notificationsActive: Boolean,
    snackbar: SnackbarHostState,
    onOpenNotifications: () -> Unit,
    onRefresh: () -> Unit,
    onStartOver: () -> Unit,
    onJarvisAddress: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StapleTopBar(
                versionName = versionName,
                showNotifications = stage == Stage.Home,
                showMenu = stage == Stage.Home || stage == Stage.Unreachable,
                notificationsActive = notificationsActive,
                onOpenNotifications = onOpenNotifications,
                onRefresh = onRefresh,
                onStartOver = onStartOver,
                onJarvisAddress = onJarvisAddress,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { inner ->
        Box(Modifier.padding(inner).fillMaxSize()) {
            content()
        }
    }
}

/**
 * Custom-height top bar so the title, version and action buttons never clip vertically or crush
 * each other at the largest system font size.
 */
@Composable
private fun StapleTopBar(
    versionName: String,
    showNotifications: Boolean,
    showMenu: Boolean,
    notificationsActive: Boolean,
    onOpenNotifications: () -> Unit,
    onRefresh: () -> Unit,
    onStartOver: () -> Unit,
    onJarvisAddress: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Staple",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "v$versionName",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (showNotifications) {
                    IconButton(onClick = onOpenNotifications) {
                        Icon(
                            painter = painterResource(
                                if (notificationsActive) R.drawable.ic_notifications else R.drawable.ic_notifications_off,
                            ),
                            contentDescription = "Notifications",
                            tint = if (notificationsActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (showMenu) {
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_more_vert),
                                contentDescription = "More options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("Refresh") },
                                onClick = {
                                    menuExpanded = false
                                    onRefresh()
                                },
                            )
                            if (showNotifications) {
                                DropdownMenuItem(
                                    text = { Text("Notifications") },
                                    onClick = {
                                        menuExpanded = false
                                        onOpenNotifications()
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("JARVIS's address") },
                                onClick = {
                                    menuExpanded = false
                                    onJarvisAddress()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Start over") },
                                onClick = {
                                    menuExpanded = false
                                    onStartOver()
                                },
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
internal fun SetupScreen(
    loading: Boolean,
    problem: String?,
    onFingerprintSettings: () -> Unit,
    onPair: (String) -> Unit,
    initialUrl: String = "",
) {
    var url by remember(initialUrl) { mutableStateOf(initialUrl) }
    val valid = normaliseServerUrl(url)
    val hasHttp = url.contains("http://", ignoreCase = true)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        IconBadge(
            iconRes = R.drawable.ic_stat_staple,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            size = 52.dp,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Pair this phone",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Enter your Staple server's private address. This phone makes its own keys and waits for your yes on the board.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            singleLine = true,
            label = { Text("Staple address") },
            placeholder = { Text("staple.your-tailnet.ts.net:3100") },
            supportingText = {
                Text(
                    if (hasHttp) "Only https addresses: decisions never go in the clear."
                    else "https:// is added for you. Tailscale must be on.",
                )
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
            isError = hasHttp,
            shape = RoundedCornerShape(12.dp),
        )
        Button(
            onClick = { valid?.let(onPair) },
            enabled = valid != null && !loading,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(10.dp))
                Text("Asking Staple…")
            } else {
                Text("Pair")
            }
        }
        if (problem != null) {
            ErrorCard(
                title = if (problem == NO_FINGERPRINT) "Add a fingerprint first" else "Couldn't pair",
                message = problem,
                tips = if (problem == NO_FINGERPRINT) emptyList() else friendlyProblemTips(problem),
                actionLabel = if (problem == NO_FINGERPRINT) "Add a fingerprint" else null,
                onAction = if (problem == NO_FINGERPRINT) onFingerprintSettings else null,
            )
        } else {
            TipsCard(
                title = "Before you pair",
                tips = listOf(
                    "Turn on Tailscale so this phone can reach Staple.",
                    "Make sure a fingerprint is set up for approvals.",
                ),
            )
        }
    }
}

@Composable
internal fun WaitingScreen(
    deviceFingerprint: String,
    decideFingerprint: String,
    loading: Boolean,
    problem: String?,
    onCheck: () -> Unit,
    onStartOver: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        IconBadge(
            iconRes = R.drawable.ic_stat_staple,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            size = 52.dp,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Waiting for your yes",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Approve \"Pair this phone?\" on the Staple board, and check that both keys match this phone.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            Text(
                text = if (loading) "Checking with Staple now…" else "Checks automatically every 10 seconds.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FingerprintRow(label = "Phone key", value = deviceFingerprint)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                FingerprintRow(label = "Fingerprint key", value = decideFingerprint)
            }
        }
        if (problem != null) {
            ErrorCard(
                title = "Still checking",
                message = problem,
                tips = friendlyProblemTips(problem),
            )
        }
        Button(
            onClick = onCheck,
            enabled = !loading,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text(if (loading) "Checking…" else "Check now")
        }
        OutlinedButton(
            onClick = onStartOver,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("Start over")
        }
    }
}

@Composable
internal fun LoadingScreen(onStartOver: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        IconBadge(
            iconRes = R.drawable.ic_stat_staple,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            size = 52.dp,
        )
        Text(
            text = "Opening Staple",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Checking what needs you over Tailscale. If this takes a moment, check that Tailscale is on.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = onStartOver) {
            Text("Start over")
        }
    }
}

@Composable
internal fun UnreachableScreen(
    message: String,
    loading: Boolean,
    onRetry: () -> Unit,
    onStartOver: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        IconBadge(
            iconRes = R.drawable.ic_cloud_off,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            size = 52.dp,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Can't reach Staple",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = if (message == "Can't reach Staple. Is Tailscale on?") {
                    "Your phone couldn't connect right now. Staple only answers over Tailscale."
                } else {
                    message
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TipsCard(
            title = "What to try",
            tips = friendlyProblemTips(message),
        )
        Button(
            onClick = onRetry,
            enabled = !loading,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text(if (loading) "Trying again…" else "Try again")
        }
        OutlinedButton(
            onClick = onStartOver,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("Start over")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun HomeScreen(
    feed: Feed,
    loading: Boolean,
    pullRefreshing: Boolean,
    showingCached: Boolean,
    updatedAtLabel: String?,
    problem: String?,
    busyId: String?,
    failedDecision: FailedDecision?,
    onRefresh: () -> Unit,
    onDecide: (NeedsYou, Boolean) -> Unit,
    onDismissFailedDecision: () -> Unit,
    now: Instant = Instant.now(),
    answerProblem: AnswerProblem? = null,
    onAnswer: (Question, Answer) -> Unit = { _, _ -> },
    onDismissAnswerProblem: () -> Unit = {},
    questionLink: QuestionLink? = null,
) {
    val context = LocalContext.current
    // Only web links: a feed item can't make the phone open some other app's intent or a local file.
    val open: (String?) -> Unit = { url ->
        openableLink(url)?.let {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) }
        }
    }
    val showFailedDecision = failedDecision != null && feed.needsYou.none { it.id == failedDecision.item.id }
    val showAnswerProblem = answerProblem != null && feed.questions.none { it.id == answerProblem.questionId }
    val showFreshness = updatedAtLabel != null || (loading && showingCached)
    val listState = rememberLazyListState()
    val linked = feed.questions.indexOfFirst { it.id == questionLink?.id }
    // Once for each tap, as soon as the question is in the list. After that it scrolls freely.
    LaunchedEffect(questionLink?.tap, linked >= 0) {
        if (linked >= 0) {
            // The rows above the first question, in the order they're drawn below. The last is the "Needs you" heading.
            val above = listOf(showFailedDecision, showAnswerProblem, showFreshness, true).count { it }
            listState.scrollToItem(above + linked)
        }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        if (loading && showingCached) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            )
        }
        // Above the list, not in it, so it's in sight wherever he is and moves nothing he's reading or typing.
        // It scrolls inside itself when large text would leave the list no room.
        if (problem != null) {
            val offlineText = if (problem == "Can't reach Staple. Is Tailscale on?") {
                "Is Tailscale on? Showing your last saved list."
            } else {
                "$problem Showing your last saved list."
            }
            Box(
                Modifier
                    .layout { measurable, constraints ->
                        val cap = (constraints.maxHeight * 0.4f).toInt()
                        val banner = measurable.measure(constraints.copy(maxHeight = cap))
                        layout(banner.width, banner.height) { banner.placeRelative(0, 0) }
                    }
                    .padding(start = 16.dp, top = 16.dp, end = 16.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                ErrorCard(
                    title = "Can't reach Staple",
                    message = offlineText,
                    tips = friendlyProblemTips(problem),
                    actionLabel = if (loading) "Trying again…" else "Try again",
                    actionEnabled = !loading,
                    onAction = onRefresh,
                )
            }
        }
        PullToRefreshBox(
            isRefreshing = pullRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (showFailedDecision) {
                    item(key = "failed-decision-banner") {
                        FailedDecisionBox(
                            failed = failedDecision,
                            busy = busyId == failedDecision.item.id,
                            onRetry = { onDecide(failedDecision.item, failedDecision.approve) },
                            onDismiss = onDismissFailedDecision,
                        )
                    }
                }
                if (showAnswerProblem) {
                    item(key = "answer-problem-banner") {
                        AnswerProblemBox(answerProblem, about = answerProblem.question, onDismiss = onDismissAnswerProblem)
                    }
                }
                if (showFreshness) {
                    item(key = "freshness") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            when {
                                loading && showingCached -> Text(
                                    text = "Refreshing…",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                updatedAtLabel != null -> Text(
                                    text = updatedAtLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (problem != null && updatedAtLabel != null) {
                                StatusPill(
                                    text = "Saved copy",
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }
                }
                item(key = "needs-you-header") {
                    SectionHeader(
                        title = "Needs you",
                        count = feed.waiting.size,
                        accent = feed.waiting.isNotEmpty(),
                    )
                }
                items(feed.questions, key = { "q-" + it.id }) { item ->
                    QuestionCard(
                        item = item,
                        busy = busyId == item.id,
                        problem = answerProblem?.takeIf { it.questionId == item.id },
                        open = open,
                        onAnswer = onAnswer,
                        onDismissProblem = onDismissAnswerProblem,
                        now = now,
                        linked = item.id == questionLink?.id,
                    )
                }
                if (feed.waiting.isEmpty()) {
                    item(key = "all-clear") {
                        AllClearCard(updatedAtLabel = updatedAtLabel)
                    }
                } else {
                    items(feed.needsYou, key = { "n-" + it.id }) { item ->
                        NeedsYouCard(
                            item = item,
                            busy = busyId == item.id,
                            failed = failedDecision?.takeIf { it.item.id == item.id },
                            open = open,
                            onDecide = onDecide,
                            onDismissFailure = onDismissFailedDecision,
                            now = now,
                        )
                    }
                }
                item(key = "info-header") {
                    Spacer(Modifier.height(6.dp))
                    SectionHeader(title = "What's happening", count = feed.info.size, accent = false)
                }
                if (feed.info.isEmpty()) {
                    item(key = "info-empty") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text(
                                text = "Nothing new to report.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    items(feed.info, key = { "i-" + it.id }) { item ->
                        InfoRow(item = item, open = open, now = now)
                    }
                }
                item(key = "bottom-space") {
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun FingerprintRow(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun IconBadge(
    iconRes: Int,
    containerColor: Color,
    contentColor: Color,
    size: Dp = 44.dp,
) {
    Surface(
        modifier = Modifier.size(size),
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(size * 0.52f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SectionHeader(title: String, count: Int, accent: Boolean) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.align(Alignment.CenterVertically),
        )
        if (count > 0) {
            StatusPill(
                text = count.toString(),
                containerColor = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                contentColor = if (accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        }
    }
}

@Composable
private fun AllClearCard(updatedAtLabel: String?) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconBadge(
                iconRes = R.drawable.ic_check_circle,
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                size = 44.dp,
            )
            Text(
                text = "Nothing needs you",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "You're all caught up. Pull down anytime to check again.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (updatedAtLabel != null) {
                Text(
                    text = updatedAtLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NeedsYouCard(
    item: NeedsYou,
    busy: Boolean,
    failed: FailedDecision?,
    open: (String?) -> Unit,
    onDecide: (NeedsYou, Boolean) -> Unit,
    onDismissFailure: () -> Unit,
    now: Instant,
) {
    val hasLink = openableLink(item.url) != null
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = hasLink) { open(item.url) },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(
            width = if (failed != null) 1.5.dp else 1.dp,
            color = if (failed != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StatusPill(
                    text = if (item.decidable) "Approval" else "Release",
                    containerColor = if (item.decidable) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    contentColor = if (item.decidable) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                Text(
                    text = ago(item.createdAt, now),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (item.detail.isNotBlank()) {
                Text(
                    text = item.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (failed != null) {
                FailedDecisionBox(
                    failed = failed,
                    busy = busy,
                    onRetry = { onDecide(item, failed.approve) },
                    onDismiss = onDismissFailure,
                )
            } else if (item.decidable) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { onDecide(item, true) },
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(if (busy) "Sending…" else "Approve")
                    }
                    OutlinedButton(
                        onClick = { onDecide(item, false) },
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Reject")
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = "Go-live is a typed yes on the board for now.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            if (hasLink) {
                Text(
                    text = "Tap card to open details",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FailedDecisionBox(
    failed: FailedDecision,
    busy: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val verb = if (failed.approve) "Approve" else "Reject"
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_warning),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = "Couldn't send $verb",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Text(
                text = "${failed.message} Nothing was changed on Staple.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Button(
                    onClick = onRetry,
                    enabled = !busy,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 44.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(if (busy) "Retrying…" else "Retry $verb")
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text("Dismiss", color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InfoRow(item: Info, open: (String?) -> Unit, now: Instant) {
    val hasLink = openableLink(item.url) != null
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = hasLink) { open(item.url) },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (item.status.isNotBlank()) {
                    val (bg, fg) = infoStatusColors(item.status)
                    StatusPill(
                        text = item.status,
                        containerColor = bg,
                        contentColor = fg,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
                Text(
                    text = "${item.kind} · ${ago(item.at, now)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun infoStatusColors(status: String): Pair<Color, Color> {
    val lower = status.lowercase()
    return when {
        lower in setOf("pass", "passed", "ok", "green", "done", "merged", "succeeded") ->
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        lower in setOf("fail", "failed", "error", "red", "blocked") ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        else ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
}

@Composable
internal fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun TipsCard(title: String, tips: List<String>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            tips.forEach { tip ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                    Text(
                        text = "•",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = tip,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorCard(
    title: String,
    message: String,
    tips: List<String> = emptyList(),
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    onAction: (() -> Unit)? = null,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_warning),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            tips.forEach { tip ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                    Text("•", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    Text(tip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
            if (actionLabel != null && onAction != null) {
                Button(
                    onClick = onAction,
                    enabled = actionEnabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 44.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}
