package os.fusion.staple

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the small JARVIS window is showing. */
internal sealed interface JarvisStep {
    data class Address(val typed: String) : JarvisStep
    data object Opening : JarvisStep
    data class Problem(val message: String) : JarvisStep
}

/**
 * staple#404: a widget button lands here. It checks JARVIS answers, then hands over to JARVIS's own page; if it can't be
 * reached it says so. With no address yet it asks for one, once. Started with no door, it only changes the address.
 */
class JarvisActivity : ComponentActivity() {
    private lateinit var store: JarvisStore
    private var door: JarvisDoor? = null
    private var step by mutableStateOf<JarvisStep>(JarvisStep.Opening)
    private var checking: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = JarvisStore(this)
        door = JarvisDoor.entries.firstOrNull { it.name == intent.getStringExtra(DOOR) }
        go()
        setContent {
            StapleTheme {
                JarvisDialog(
                    step = step,
                    opens = door != null,
                    onSave = { store.address = it; if (door == null) finish() else go() },
                    onRetry = { go() },
                    onChange = { step = JarvisStep.Address(store.address.orEmpty()) },
                    onClose = { finish() },
                )
            }
        }
    }

    private fun go() {
        val address = store.address
        val to = door
        if (address == null || to == null) { step = JarvisStep.Address(address.orEmpty()); return }
        step = JarvisStep.Opening
        checking?.cancel()
        checking = lifecycleScope.launch {
            val problem = withContext(Dispatchers.IO) { jarvisProblem(address) }
            if (problem != null) { step = JarvisStep.Problem(problem); return@launch }
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(jarvisLink(address, to))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                finish()
            } catch (e: ActivityNotFoundException) {
                step = JarvisStep.Problem("There's no browser on this phone to open JARVIS with.")
            }
        }
    }

    companion object {
        private const val DOOR = "door"
        fun intent(context: Context, door: JarvisDoor?): Intent = Intent(context, JarvisActivity::class.java)
            .putExtra(DOOR, door?.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}

@Composable
internal fun JarvisDialog(
    step: JarvisStep,
    opens: Boolean,
    onSave: (String) -> Unit,
    onRetry: () -> Unit,
    onChange: () -> Unit,
    onClose: () -> Unit,
) {
    when (step) {
        is JarvisStep.Address -> {
            var typed by remember(step) { mutableStateOf(step.typed) }
            val address = jarvisAddress(typed)
            val hasHttp = typed.contains("http://", ignoreCase = true)
            AlertDialog(
                onDismissRequest = onClose,
                title = { Text("JARVIS's address") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("The address you open JARVIS at. It stays on this phone.")
                        OutlinedTextField(
                            value = typed,
                            onValueChange = { typed = it },
                            singleLine = true,
                            label = { Text("Address") },
                            isError = hasHttp,
                            supportingText = { Text(if (hasHttp) "Only https addresses." else "https:// is added for you.") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                },
                confirmButton = { TextButton(onClick = { address?.let(onSave) }, enabled = address != null) { Text(if (opens) "Save and open" else "Save") } },
                dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
            )
        }
        JarvisStep.Opening -> AlertDialog(
            onDismissRequest = onClose,
            title = { Text("Opening JARVIS") },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = onClose) { Text("Cancel") } },
        )
        is JarvisStep.Problem -> AlertDialog(
            onDismissRequest = onClose,
            title = { Text("JARVIS didn't open") },
            text = { Text(step.message) },
            confirmButton = { TextButton(onClick = onRetry) { Text("Try again") } },
            dismissButton = {
                TextButton(onClick = onChange) { Text("Change address") }
                TextButton(onClick = onClose) { Text("Close") }
            },
        )
    }
}
