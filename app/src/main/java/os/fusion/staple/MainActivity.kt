package os.fusion.staple

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.security.Signature
import kotlin.coroutines.resume

class MainActivity : FragmentActivity() {
    private lateinit var prefs: Prefs
    private lateinit var feedCache: FeedCache
    private lateinit var notificationStore: NotificationStore
    private val signer by lazy { KeystoreSigner.device() }
    private val decideKey by lazy { KeystoreSigner.decide() }

    private var stage by mutableStateOf(Stage.Setup)
    private var feed by mutableStateOf<Feed?>(null)
    private var feedUpdatedAtMs by mutableStateOf<Long?>(null)
    private var showingCached by mutableStateOf(false)
    private var loading by mutableStateOf(false)
    private var pullRefreshing by mutableStateOf(false)
    private var problem by mutableStateOf<String?>(null)
    private var busyId by mutableStateOf<String?>(null)
    private var failedDecision by mutableStateOf<FailedDecision?>(null)
    private var answerProblem by mutableStateOf<AnswerProblem?>(null)
    /** Both keys' short fingerprints, read once off the main thread (reading a Keystore key can be slow). */
    private var fingerprints by mutableStateOf("…" to "…")
    private val snackbar = SnackbarHostState()
    private var questionLink by mutableStateOf<QuestionLink?>(null)
    /** The question whose answer is on its way to Staple. */
    private var sendingAnswerTo: String? = null
    private var confirmStartOver by mutableStateOf(false)
    private var notificationsEnabled by mutableStateOf(true)
    private var alertsAllowed by mutableStateOf(false)
    private var showNotificationRationale by mutableStateOf(false)
    private var showNotificationSettings by mutableStateOf(false)

    private val notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        alertsAllowed = NeedsYouNotifier.areAlertsAllowed(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        feedCache = FeedCache(this)
        notificationStore = NotificationStore(this)
        notificationsEnabled = notificationStore.enabled
        NeedsYouNotifier.ensureChannel(this)
        alertsAllowed = NeedsYouNotifier.areAlertsAllowed(this)
        val hasPairing = prefs.serverUrl != null && prefs.deviceId != null
        val cached = if (hasPairing) feedCache.load() else null
        val startup = planStartup(hasPairing = hasPairing, previouslyApproved = prefs.approved, cached = cached)
        stage = startup.stage
        feed = startup.feed
        feedUpdatedAtMs = startup.updatedAtMs
        showingCached = startup.showingCached
        // Not again when the phone is turned, or when the app comes back from the recent list.
        if (savedInstanceState == null && (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) follow(intent)
        lifecycleScope.launch { readFingerprints() }
        // Keep the 30-minute check alive for widgets and for background notifications, also after an app update.
        WidgetRefresh.syncSchedule(this)
        // Refresh on every open: each time the app comes to the front, and pick up OS notification setting changes.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                alertsAllowed = NeedsYouNotifier.areAlertsAllowed(this@MainActivity)
                refresh(fromPull = false)
            }
        }
        setContent { StapleTheme { Screen() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        follow(intent)
    }

    /** A link to one question. Coming to the front reads the list again, and that says whether it's still there. */
    private fun follow(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        questionIdFrom(intent.dataString)?.let { questionLink = QuestionLink(it, tap = System.nanoTime()) }
    }

    private fun api(): StapleApi = StapleApi(prefs.serverUrl!!, signer)

    /** Strong biometric (a fingerprint) set up on the phone? The decide key can't be made without one. */
    private fun hasStrongBiometric(): Boolean =
        BiometricManager.from(this).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    /** Both keys' fingerprints, off the main thread. Never throws: a key that can't be made shows why instead. */
    private suspend fun readFingerprints() {
        fingerprints = withContext(Dispatchers.IO) {
            val device = runCatching { keyFingerprint(signer.publicKeyBase64) }.getOrElse { "unavailable" }
            val decide = if (!hasStrongBiometric()) "add a fingerprint first"
                else runCatching { keyFingerprint(decideKey.publicKeyBase64) }.getOrElse { "unavailable" }
            device to decide
        }
    }

    private suspend fun pair(url: String) {
        if (!hasStrongBiometric()) {
            problem = NO_FINGERPRINT
            return
        }
        loading = true; problem = null
        try {
            val name = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
            // Make both keys first, so a key problem isn't reported as the server being unreachable.
            val decidePublic = try { withContext(Dispatchers.IO) { signer.publicKeyBase64; decideKey.publicKeyBase64 } }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { problem = "This phone couldn't make its keys: ${e.message ?: e.javaClass.simpleName}"; return }
            val result = withContext(Dispatchers.IO) { StapleApi(url, signer).pair(name, decidePublic) }
            prefs.serverUrl = url
            prefs.deviceId = result.deviceId
            prefs.approved = false
            feedCache.clear()
            feed = null
            feedUpdatedAtMs = null
            showingCached = false
            failedDecision = null
            // After "Start over" these are new keys: show their fingerprints, not the old ones.
            readFingerprints()
            stage = Stage.Waiting
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = friendlyProblem(e)
        } finally { loading = false }
    }

    private suspend fun refresh(fromPull: Boolean) {
        val id = prefs.deviceId ?: return
        if (prefs.serverUrl == null) return
        loading = true
        if (fromPull) pullRefreshing = true
        try {
            val wasHome = stage == Stage.Home
            val fresh = withContext(Dispatchers.IO) { api().feed(id) }
            val now = System.currentTimeMillis()
            feed = fresh
            feedUpdatedAtMs = now
            showingCached = false
            prefs.approved = true
            stage = Stage.Home
            problem = null
            if (failedDecision != null && fresh.needsYou.none { it.id == failedDecision!!.item.id }) {
                failedDecision = null
            }
            // An answer the phone never heard back about, whose question has now left the list, did arrive.
            answerProblem?.let { p -> if (!p.settled && fresh.questions.none { it.id == p.questionId }) answerProblem = null }
            val (link, gone) = linkAfterRefresh(questionLink, fresh, sending = sendingAnswerTo)
            questionLink = link
            if (gone != null) lifecycleScope.launch { snackbar.showSnackbar(gone) }
            withContext(Dispatchers.IO) { feedCache.save(fresh, now) }
            WidgetRefresh.show(this, snapshotOf(fresh, now))
            withContext(Dispatchers.IO) { NeedsYouNotifier.markSeen(this@MainActivity, fresh) }
            if (!wasHome) WidgetRefresh.syncSchedule(this)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val now = System.currentTimeMillis()
            val outcome = planRefreshFailure(currentStage = stage, hasCachedFeed = feed != null, error = e)
            stage = outcome.stage
            problem = outcome.problem
            if (outcome.clearCache) {
                feedCache.clear()
                feed = null
                feedUpdatedAtMs = null
                showingCached = false
                failedDecision = null
            }
            if (outcome.markUnapproved) {
                prefs.approved = false
            }
            WidgetRefresh.show(this, snapshotOfFailure(e, now))
        } finally {
            loading = false
            pullRefreshing = false
        }
    }

    /** His fingerprint unlocks the decide key for one signature. Null if he cancels, or after saying why it can't. */
    private suspend fun unlock(title: String): Signature? {
        val locked = try { withContext(Dispatchers.IO) { decideKey.signatureForFingerprint() } } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val why = when {
                !hasStrongBiometric() -> NO_FINGERPRINT
                // A new fingerprint on the phone invalidates the decide key: pair again.
                e is KeyPermanentlyInvalidatedException -> "A fingerprint was added or removed, so the fingerprint key no longer works. Pair this phone again."
                else -> "The fingerprint key can't be used: ${e.message ?: e.javaClass.simpleName}. Pair this phone again."
            }
            if (snackbar.showSnackbar(why, actionLabel = "Start over") == SnackbarResult.ActionPerformed) confirmStartOver = true
            return null
        }
        return fingerprint(title, locked)
    }

    /** The board has taken this phone's approval away: forget the list and wait for a new yes. */
    private fun waitForApproval() {
        failedDecision = null
        answerProblem = null
        feedCache.clear()
        feed = null
        feedUpdatedAtMs = null
        showingCached = false
        prefs.approved = false
        stage = Stage.Waiting
        problem = null
    }

    /** staple#409: one answer, signed after his fingerprint. The list is read again either way, so he sees what is true now. */
    private suspend fun answer(item: Question, answer: Answer) {
        val title = when (answer) {
            is Answer.Pick -> "Answer: ${answer.choice.label}"
            is Answer.Words -> "Answer in your own words"
        }
        val unlocked = unlock(title) ?: return
        busyId = item.id
        answerProblem = null
        val saved = try {
            sendingAnswerTo = item.id
            try {
                withContext(Dispatchers.IO) {
                    api().answer(prefs.deviceId!!, item, answer) { data -> unlocked.update(data); unlocked.sign() }
                }
            } finally { sendingAnswerTo = null }
            questionLink = questionLink?.let { if (it.id == item.id) it.copy(answered = true) else it }
            refresh(fromPull = false)
            true
        } catch (e: NotApprovedException) {
            waitForApproval()
            false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val why = answerProblemFor(item, e)
            val linked = questionLink?.id == item.id
            if (linked && !why.settled) questionLink = questionLink?.copy(unsure = true)
            if (why.settled || questionLink?.id == item.id) refresh(fromPull = false)
            // The fresh list has said it's gone, and what that may mean. "Send it again" would be wrong now.
            if (why.settled || !linked || questionLink != null) {
                answerProblem = why
                if (!why.settled && feed?.questions?.none { it.id == item.id } == true) {
                    val message = "Your answer may not have arrived. Try refreshing the list."
                    answerProblem = why.copy(message = message)
                    lifecycleScope.launch { snackbar.showSnackbar(message) }
                }
            }
            false
        } finally { busyId = null }
        if (saved) snackbar.showSnackbar("Answer saved: ${item.question}")
    }

    /** The signed call, the result and a fresh feed. */
    private suspend fun decide(item: NeedsYou, approve: Boolean) {
        val verb = if (approve) "Approve" else "Reject"
        val unlocked = unlock("$verb: ${item.title}") ?: return
        busyId = item.id
        try {
            withContext(Dispatchers.IO) {
                api().decide(prefs.deviceId!!, item.id, approve) { data -> unlocked.update(data); unlocked.sign() }
            }
            if (failedDecision?.item?.id == item.id) failedDecision = null
            snackbar.showSnackbar(if (approve) "Approved: ${item.title}" else "Rejected: ${item.title}")
            refresh(fromPull = false)
        } catch (e: NotApprovedException) {
            waitForApproval()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failedDecision = FailedDecision(item = item, approve = approve, message = friendlyProblem(e))
        } finally { busyId = null }
    }

    /** The unlocked signature after a strong-biometric fingerprint, or null if he cancels or it fails. */
    private suspend fun fingerprint(title: String, locked: Signature): Signature? = suspendCancellableCoroutine { done ->
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (done.isActive) done.resume(result.cryptoObject?.signature)
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (done.isActive) done.resume(null)
                if (errorCode != BiometricPrompt.ERROR_USER_CANCELED && errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON && errorCode != BiometricPrompt.ERROR_CANCELED)
                    lifecycleScope.launch { snackbar.showSnackbar("Fingerprint: $errString") }
            }
            // A finger that doesn't match: the prompt stays open and he can try again.
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle("Your fingerprint signs this decision")
                .setAllowedAuthenticators(BIOMETRIC_STRONG)
                .setNegativeButtonText("Cancel")
                .build(),
            BiometricPrompt.CryptoObject(locked),
        )
    }

    private fun startOver() {
        confirmStartOver = false
        showNotificationRationale = false
        showNotificationSettings = false
        prefs.clear()
        feedCache.clear()
        notificationStore.clearSeen()
        NeedsYouNotifier.cancel(this)
        runCatching { signer.reset() }; runCatching { decideKey.reset() }
        feed = null
        feedUpdatedAtMs = null
        showingCached = false
        problem = null
        failedDecision = null
        answerProblem = null
        busyId = null
        stage = Stage.Setup
        WidgetRefresh.show(this, WidgetSnapshot(WidgetStatus.NotPaired))
        WidgetRefresh.syncSchedule(this)
        fingerprints = "…" to "…"
    }

    private fun applyNotificationsEnabled(enabled: Boolean) {
        notificationStore.enabled = enabled
        notificationsEnabled = enabled
        WidgetRefresh.syncSchedule(this)
        if (!enabled) {
            NeedsYouNotifier.cancel(this)
        } else if (shouldPromptForNotifications(
                needsRuntimePermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                hasPermission = NeedsYouNotifier.hasRuntimePermission(this),
                alreadyAsked = notificationStore.permissionAsked,
                notificationsEnabled = true,
            )
        ) {
            notificationStore.permissionAsked = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        alertsAllowed = NeedsYouNotifier.areAlertsAllowed(this)
    }

    private fun openNotificationSettings() {
        val notifSettings = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        runCatching { startActivity(notifSettings) }.recoverCatching {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
    }

    /** The phone's own screen for adding a fingerprint (or its security settings on phones without that shortcut). */
    private fun openFingerprintSettings() {
        val enrol = Intent(Settings.ACTION_BIOMETRIC_ENROLL).putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, BIOMETRIC_STRONG)
        runCatching { startActivity(enrol) }.recoverCatching { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
    }

    @Composable
    private fun Screen() {
        val scope = rememberCoroutineScope()
        StapleScreenScaffold(
            stage = stage,
            versionName = BuildConfig.VERSION_NAME,
            notificationsActive = notificationsEnabled && alertsAllowed,
            snackbar = snackbar,
            onOpenNotifications = {
                alertsAllowed = NeedsYouNotifier.areAlertsAllowed(this@MainActivity)
                showNotificationSettings = true
            },
            onRefresh = { scope.launch { refresh(fromPull = false) } },
            onStartOver = { confirmStartOver = true },
            onJarvisAddress = { startActivity(JarvisActivity.intent(this, door = null)) },
        ) {
            when (stage) {
                Stage.Setup -> SetupScreen(
                    loading = loading,
                    problem = problem,
                    onFingerprintSettings = { openFingerprintSettings() },
                    onPair = { url -> scope.launch { pair(url) } },
                )
                Stage.Waiting -> WaitingScreen(
                    deviceFingerprint = fingerprints.first,
                    decideFingerprint = fingerprints.second,
                    loading = loading,
                    problem = problem,
                    onCheck = { scope.launch { refresh(fromPull = false) } },
                    onStartOver = { confirmStartOver = true },
                )
                Stage.Loading -> LoadingScreen(
                    onStartOver = { confirmStartOver = true },
                )
                Stage.Unreachable -> UnreachableScreen(
                    message = problem ?: "Can't reach Staple. Is Tailscale on?",
                    loading = loading,
                    onRetry = { scope.launch { refresh(fromPull = false) } },
                    onStartOver = { confirmStartOver = true },
                )
                Stage.Home -> HomeScreen(
                    feed = feed ?: Feed(emptyList(), emptyList()),
                    loading = loading,
                    pullRefreshing = pullRefreshing,
                    showingCached = showingCached,
                    updatedAtLabel = updatedLabel(feedUpdatedAtMs),
                    problem = problem,
                    busyId = busyId,
                    failedDecision = failedDecision,
                    onRefresh = { scope.launch { refresh(fromPull = true) } },
                    onDecide = { item, approve -> scope.launch { decide(item, approve) } },
                    onDismissFailedDecision = { failedDecision = null },
                    answerProblem = answerProblem,
                    onAnswer = { item, given -> scope.launch { answer(item, given) } },
                    onDismissAnswerProblem = { answerProblem = null },
                    questionLink = questionLink?.takeIf { it.found },
                )
            }
        }
        if (confirmStartOver) AlertDialog(
            onDismissRequest = { confirmStartOver = false },
            title = { Text("Start over?") },
            text = { Text("This phone forgets its keys and asks to pair again. You'll approve it on the board, as the first time.") },
            confirmButton = { TextButton(onClick = { startOver() }) { Text("Start over") } },
            dismissButton = { TextButton(onClick = { confirmStartOver = false }) { Text("Cancel") } },
        )
        if (showNotificationRationale) AlertDialog(
            onDismissRequest = {
                showNotificationRationale = false
                notificationStore.permissionAsked = true
            },
            title = { Text("Get notified when something needs you?") },
            text = { Text("Staple checks quietly about every 30 minutes over Tailscale and sends one notification when something new needs you. No Google push is used. You can turn this off anytime here.") },
            confirmButton = {
                TextButton(onClick = {
                    showNotificationRationale = false
                    notificationStore.permissionAsked = true
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showNotificationRationale = false
                    notificationStore.permissionAsked = true
                }) { Text("Not now") }
            },
        )
        if (showNotificationSettings) AlertDialog(
            onDismissRequest = { showNotificationSettings = false },
            title = { Text("Notifications") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Background alerts", style = MaterialTheme.typography.titleSmall)
                            Text("Checks about every 30 minutes over Tailscale. No Google push.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = notificationsEnabled, onCheckedChange = { applyNotificationsEnabled(it) })
                    }
                    when {
                        !notificationsEnabled -> Text(
                            "Off. The home-screen widget still updates if you have one.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        !alertsAllowed -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Notifications are turned off in Android settings.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            OutlinedButton(onClick = { openNotificationSettings() }, modifier = Modifier.fillMaxWidth()) {
                                Text("Open notification settings")
                            }
                        }
                        else -> Text(
                            "On. You'll get one alert when something new needs you.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showNotificationSettings = false }) { Text("Done") } },
        )
        // Ask once on Home (Android 13+) why notifications are used, and never nag if declined.
        if (stage == Stage.Home) LaunchedEffect(stage) {
            if (shouldPromptForNotifications(
                    needsRuntimePermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                    hasPermission = NeedsYouNotifier.hasRuntimePermission(this@MainActivity),
                    alreadyAsked = notificationStore.permissionAsked,
                    notificationsEnabled = notificationsEnabled,
                )
            ) {
                showNotificationRationale = true
            }
        }
        // While waiting for his yes on the board, look again every 10 seconds.
        if (stage == Stage.Waiting) LaunchedEffect(Unit) { while (true) { delay(10_000); refresh(fromPull = false) } }
    }
}
