package os.fusion.staple

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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
        enableEdgeToEdge()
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
            Card("JARVIS's address", onClose, buttons = {
                TextButton(onClick = onClose) { Text("Cancel") }
                TextButton(onClick = { address?.let(onSave) }, enabled = address != null) { Text(if (opens) "Save and open" else "Save") }
            }) {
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
        }
        JarvisStep.Opening -> Card("Opening JARVIS", onClose, buttons = { TextButton(onClick = onClose) { Text("Cancel") } }) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        is JarvisStep.Problem -> Card("JARVIS didn't open", onClose, buttons = {
            TextButton(onClick = onClose) { Text("Close") }
            TextButton(onClick = onChange) { Text("Change address") }
            TextButton(onClick = onRetry) { Text("Try again") }
        }) { Text(step.message) }
    }
}

/** The one card this window shows. The window is see-through already, so a tap beside the card closes it, as a pop-up would. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Card(title: String, onClose: () -> Unit, buttons: @Composable () -> Unit, content: @Composable () -> Unit) {
    val quiet = remember { MutableInteractionSource() }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)).clickable(quiet, indication = null, onClickLabel = "Close", onClick = onClose)
            .safeDrawingPadding().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } },
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                content()
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { buttons() }
            }
        }
    }
}
