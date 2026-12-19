package os.fusion.staple

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import android.provider.Settings
import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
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

private const val NO_FINGERPRINT = "This phone has no fingerprint set up. Decisions are signed with your fingerprint, so add one in the phone's settings, then pair."

/** Where the app is: no server yet, waiting for Warwick's yes on the board, or paired. */
private enum class Stage { Setup, Waiting, Home }

class MainActivity : FragmentActivity() {
    private lateinit var prefs: Prefs
    private lateinit var notificationStore: NotificationStore
    private val signer by lazy { KeystoreSigner.device() }
    private val decideKey by lazy { KeystoreSigner.decide() }

    private var stage by mutableStateOf(Stage.Setup)
    private var feed by mutableStateOf<Feed?>(null)
    private var loading by mutableStateOf(false)
    private var problem by mutableStateOf<String?>(null)
    private var busyId by mutableStateOf<String?>(null)
    /** Both keys' short fingerprints, read once off the main thread (reading a Keystore key can be slow). */
    private var fingerprints by mutableStateOf("…" to "…")
    private val snackbar = SnackbarHostState()
    private var confirmStartOver by mutableStateOf(false)
    private var notificationsEnabled by mutableStateOf(true)
    private var alertsAllowed by mutableStateOf(false)
    private var showNotificationRationale by mutableStateOf(false)
    private var showNotificationSettings by mutableStateOf(false)

    private val notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        alertsAllowed = NeedsYouNotifier.areAlertsAllowed(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        notificationStore = NotificationStore(this)
        notificationsEnabled = notificationStore.enabled
        NeedsYouNotifier.ensureChannel(this)
        alertsAllowed = NeedsYouNotifier.areAlertsAllowed(this)
        stage = when {
            prefs.serverUrl == null || prefs.deviceId == null -> Stage.Setup
            else -> Stage.Waiting   // the first feed call says whether the board has approved it
        }
        lifecycleScope.launch { readFingerprints() }
        // Keep the 30-minute check alive for widgets and for background notifications, also after an app update.
        WidgetRefresh.syncSchedule(this)
        // Refresh on every open: each time the app comes to the front, and pick up OS notification setting changes.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                alertsAllowed = NeedsYouNotifier.areAlertsAllowed(this@MainActivity)
                refresh()
            }
        }
        setContent { StapleTheme { Screen() } }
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
            // After "Start over" these are new keys: show their fingerprints, not the old ones.
            readFingerprints()
            stage = Stage.Waiting
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = friendlyProblem(e)
        } finally { loading = false }
    }

    private suspend fun refresh() {
        val id = prefs.deviceId ?: return
        if (prefs.serverUrl == null) return
        loading = true
        try {
            val wasHome = stage == Stage.Home
            val fresh = withContext(Dispatchers.IO) { api().feed(id) }
            feed = fresh
            stage = Stage.Home; problem = null
            WidgetRefresh.show(this, snapshotOf(fresh, System.currentTimeMillis()))
            withContext(Dispatchers.IO) { NeedsYouNotifier.markSeen(this@MainActivity, fresh) }
            if (!wasHome) WidgetRefresh.syncSchedule(this)
        } catch (e: NotApprovedException) {
            stage = Stage.Waiting; problem = null
            WidgetRefresh.show(this, snapshotOfFailure(e, System.currentTimeMillis()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = friendlyProblem(e)
            WidgetRefresh.show(this, snapshotOfFailure(e, System.currentTimeMillis()))
        } finally { loading = false }
    }

    /** His fingerprint unlocks the decide key for one signature; then the signed call, the result and a fresh feed. */
    private suspend fun decide(item: NeedsYou, approve: Boolean) {
        val verb = if (approve) "Approve" else "Reject"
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
            return
        }
        val unlocked = fingerprint("$verb: ${item.title}", locked) ?: return
        busyId = item.id
        try {
            withContext(Dispatchers.IO) {
                api().decide(prefs.deviceId!!, item.id, approve) { data -> unlocked.update(data); unlocked.sign() }
            }
            snackbar.showSnackbar(if (approve) "Approved: ${item.title}" else "Rejected: ${item.title}")
            refresh()
        } catch (e: NotApprovedException) {
            stage = Stage.Waiting
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            snackbar.showSnackbar("Not sent. ${friendlyProblem(e)}")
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
        notificationStore.clearSeen()
        NeedsYouNotifier.cancel(this)
        runCatching { signer.reset() }; runCatching { decideKey.reset() }
        feed = null; problem = null; stage = Stage.Setup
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

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Screen() {
        val scope = rememberCoroutineScope()
        Scaffold(
            topBar = {
                TopAppBar(title = { Text("Staple") }, actions = {
                    Text("v${BuildConfig.VERSION_NAME}", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (stage == Stage.Home) {
                        IconButton(onClick = {
                            alertsAllowed = NeedsYouNotifier.areAlertsAllowed(this@MainActivity)
                            showNotificationSettings = true
                        }) {
                            Icon(
                                painter = painterResource(if (notificationsEnabled && alertsAllowed) R.drawable.ic_notifications else R.drawable.ic_notifications_off),
                                contentDescription = "Notifications",
                            )
                        }
                        TextButton(onClick = { confirmStartOver = true }) { Text("Start over") }
                    }
                })
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { inner ->
            Box(Modifier.padding(inner).fillMaxSize()) {
                when (stage) {
                    Stage.Setup -> SetupScreen(loading, problem, onFingerprintSettings = { openFingerprintSettings() }) { url -> scope.launch { pair(url) } }
                    Stage.Waiting -> WaitingScreen(fingerprints.first, fingerprints.second, loading, problem,
                        onCheck = { scope.launch { refresh() } }, onStartOver = { confirmStartOver = true })
                    Stage.Home -> PullToRefreshBox(isRefreshing = loading, onRefresh = { scope.launch { refresh() } }) {
                        HomeScreen(feed ?: Feed(emptyList(), emptyList()), problem, busyId) { item, approve -> scope.launch { decide(item, approve) } }
                    }
                }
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
        if (stage == Stage.Waiting) LaunchedEffect(Unit) { while (true) { delay(10_000); refresh() } }
    }
}

@Composable
private fun StapleTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
private fun SetupScreen(loading: Boolean, problem: String?, onFingerprintSettings: () -> Unit, onPair: (String) -> Unit) {
    var url by remember { mutableStateOf("") }
    val valid = normaliseServerUrl(url)
    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Pair this phone", style = MaterialTheme.typography.headlineSmall)
        Text("Enter the Staple server's private address. The phone makes its own key, asks to pair, and waits for your yes on the board.")
        OutlinedTextField(
            value = url, onValueChange = { url = it }, singleLine = true, label = { Text("Staple address") },
            placeholder = { Text("staple.your-tailnet.ts.net:3100") },
            supportingText = { Text(if (url.contains("http://")) "Only https addresses: decisions never go in the clear." else "https:// is added for you. Tailscale must be on.") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth(),
            isError = url.contains("http://"),
        )
        Button(onClick = { valid?.let(onPair) }, enabled = valid != null && !loading, modifier = Modifier.fillMaxWidth()) {
            Text(if (loading) "Asking…" else "Pair")
        }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (problem == NO_FINGERPRINT) OutlinedButton(onClick = onFingerprintSettings, modifier = Modifier.fillMaxWidth()) { Text("Add a fingerprint") }
    }
}

@Composable
private fun WaitingScreen(deviceFingerprint: String, decideFingerprint: String, loading: Boolean, problem: String?, onCheck: () -> Unit, onStartOver: () -> Unit) {
    Column(Modifier.padding(24.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Text("Waiting for your yes on the board", style = MaterialTheme.typography.headlineSmall)
        Text("Approve \"Pair this phone?\" on the Staple board. Check both keys match:")
        Text("Phone key", style = MaterialTheme.typography.labelMedium)
        Text(deviceFingerprint, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Fingerprint key", style = MaterialTheme.typography.labelMedium)
        Text(decideFingerprint, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Button(onClick = onCheck, enabled = !loading) { Text(if (loading) "Checking…" else "Check now") }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        TextButton(onClick = onStartOver) { Text("Start over") }
    }
}

@Composable
private fun HomeScreen(feed: Feed, problem: String?, busyId: String?, onDecide: (NeedsYou, Boolean) -> Unit) {
    val context = LocalContext.current
    // Only web links: a feed item can't make the phone open some other app's intent or a local file.
    val open: (String?) -> Unit = { url -> openableLink(url)?.let { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        problem?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        item { Section("Needs you", feed.needsYou.size) }
        if (feed.needsYou.isEmpty()) item { Text("Nothing needs you right now.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(feed.needsYou, key = { "n-" + it.id }) { item -> NeedsYouCard(item, busyId == item.id, open, onDecide) }
        item { Spacer(Modifier.height(8.dp)); Section("What's happening", feed.info.size) }
        if (feed.info.isEmpty()) item { Text("Nothing new.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(feed.info, key = { "i-" + it.id }) { item -> InfoRow(item, open) }
    }
}

@Composable
private fun Section(title: String, count: Int) {
    Text(if (count > 0) "$title ($count)" else title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun NeedsYouCard(item: NeedsYou, busy: Boolean, open: (String?) -> Unit, onDecide: (NeedsYou, Boolean) -> Unit) {
    Card(
        Modifier.fillMaxWidth().clickable(enabled = openableLink(item.url) != null) { open(item.url) },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium)
            if (item.detail.isNotBlank()) Text(item.detail, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Text(ago(item.createdAt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (item.decidable) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { onDecide(item, true) }, enabled = !busy) { Text(if (busy) "Sending…" else "Approve") }
                    OutlinedButton(onClick = { onDecide(item, false) }, enabled = !busy) { Text("Reject") }
                }
            } else {
                Text("Go-live is a typed yes on the board for now.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun InfoRow(item: Info, open: (String?) -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(enabled = openableLink(item.url) != null) { open(item.url) }.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (item.status.isNotBlank()) AssistChip(onClick = { open(item.url) }, label = { Text(item.status) })
            Text(item.title, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text("${item.kind} · ${ago(item.at)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider(Modifier.padding(top = 8.dp))
    }
}
