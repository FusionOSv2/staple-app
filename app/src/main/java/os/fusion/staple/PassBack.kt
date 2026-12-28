package os.fusion.staple

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** staple#504: this was sent back to its asker once already, and is now asked again in new words. */
data class PassedBack(val at: String, val reason: String?)

/** What goes back to the agent who asked. [wording] stands for exactly what he was looking at. It is never a yes or a no. */
data class PassBack(val kind: String, val id: String, val title: String, val wording: String)

fun NeedsYou.toPassBack() = PassBack("approval", id, title, wording ?: "")
fun Question.toPassBack() = PassBack("question", id, question, wording)

/** The most Staple keeps of a reason. */
const val MAX_REASON = 4000

/** Why passing it back didn't go through, in the same box as an answer's problem. */
fun passBackProblemFor(item: PassBack, e: Throwable): AnswerProblem {
    val refused = e is ApiException && e.status in 400..499
    val message = when {
        e is ApiException && e.status == 404 -> "This is no longer there, so nothing was saved."
        e is ApiException && e.status == 409 -> "${e.message?.trimEnd('.')}."
        refused -> "${friendlyProblem(e).trimEnd('.')}. Nothing was saved."
        else -> "${friendlyProblem(e)} It may not have arrived. Press Pass back again: it's only ever saved once."
    }
    return AnswerProblem(item.id, item.title, message, settled = refused, passingBack = true)
}

/** Whether a card's box is open. Kept if the wording changes while he types, and shut again on one that has been asked again. */
@Composable
internal fun rememberPassBackOpen(id: String, before: PassedBack?): MutableState<Boolean> =
    rememberSaveable(id, before?.at) { mutableStateOf(false) }

/** The box for a reason, in place of the card's own buttons while it's open. It sends with the box empty too. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PassBackBox(item: PassBack, before: PassedBack?, busy: Boolean, onSend: (PassBack, String?) -> Unit, onCancel: () -> Unit) {
    var reason by rememberSaveable(item.id, before?.at) { mutableStateOf("") }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "It leaves your list and goes back to the agent who asked. It isn't a yes or a no.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        OutlinedTextField(
            value = reason,
            onValueChange = { reason = it.take(MAX_REASON) },
            enabled = !busy,
            label = { Text("Why? (optional)") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onSend(item, reason.takeIf { it.isNotBlank() }) },
                enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
            ) { Text(if (busy) "Sending…" else "Pass back") }
            TextButton(onClick = onCancel, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
        }
    }
}

@Composable
internal fun PassBackButton(busy: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Pass back") }
}

@Composable
internal fun PassedBackBefore(before: PassedBack?) {
    if (before != null) Text(
        text = if (before.reason == null) "Passed back before, no reason given" else "Passed back before: “${before.reason}”",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.tertiary,
    )
}
