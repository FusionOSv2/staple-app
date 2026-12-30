package os.fusion.staple

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** staple#409: one choice the asker offered. [pick] marks the one the asker would make. */
data class Choice(val id: String, val label: String, val detail: String, val pick: Boolean)

/** A question an agent has put to Warwick. [wording] stands for exactly what is shown, and goes back with the answer. */
data class Question(
    val id: String,
    val card: String,
    val cardTitle: String,
    val askedBy: String?,
    val question: String,
    val because: String,
    val choices: List<Choice>,
    val ownWords: Boolean,
    /** False for a question the phone can't answer; it's still listed, so it isn't missed. */
    val canAnswer: Boolean,
    val neededBy: String?,
    val askedAt: String,
    val wording: String,
    val url: String?,
    val canPassBack: Boolean = false,
    val passedBack: PassedBack? = null,
) {
    val asker: String get() = askedBy ?: "An agent"
}

sealed interface Answer {
    data class Pick(val choice: Choice) : Answer
    /** Sent exactly as typed. */
    data class Words(val text: String) : Answer
}

/** An answer, or a question passed back, that didn't go through. [settled] means Staple has said no for good, so sending it again won't help. */
data class AnswerProblem(val questionId: String, val question: String, val message: String, val settled: Boolean, val passingBack: Boolean = false)

/** Staple's own reason when it refused. When the phone never heard back, it can't say the answer wasn't saved. */
fun answerProblemFor(question: Question, e: Throwable): AnswerProblem {
    val refused = e is ApiException && e.status in 400..499
    val message = when {
        e is ApiException && e.status == 404 -> "This question is no longer there, so nothing was saved."
        e is ApiException && e.status == 409 -> "${e.message?.trimEnd('.')}."
        refused -> "${friendlyProblem(e).trimEnd('.')}. Nothing was saved."
        else -> "${friendlyProblem(e)} Your answer may not have arrived. Send it again: it's only ever saved once."
    }
    return AnswerProblem(question.id, question.question, message, settled = refused)
}

/** "Needed by Mon 28 Dec, 09:00", or "Was needed by …" once that has passed. */
fun neededByLabel(iso: String?, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String? {
    val at = iso?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
    val day = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.UK).withZone(zone).format(at)
    return if (at.isBefore(now)) "Was needed by $day" else "Needed by $day"
}

/** The option for his own words. No choice from the server has this id. */
private const val OWN_WORDS = "own words"

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuestionCard(
    item: Question,
    busy: Boolean,
    problem: AnswerProblem?,
    open: (String?) -> Unit,
    onAnswer: (Question, Answer) -> Unit,
    onDismissProblem: () -> Unit,
    now: Instant,
    onPassBack: (PassBack, String?) -> Unit = { _, _ -> },
) {
    var passingBack by rememberPassBackOpen(item.id, item.passedBack)
    val answering = item.canAnswer && !passingBack
    // A choice belongs to the wording it was made on; his own words are kept even if the question changes.
    var chosen by rememberSaveable(item.id, item.wording) { mutableStateOf<String?>(null) }
    var words by rememberSaveable(item.id) { mutableStateOf("") }
    val writing = item.ownWords && (chosen == OWN_WORDS || item.choices.isEmpty())
    val answer: Answer? = when {
        !item.canAnswer -> null
        writing -> words.takeIf { it.isNotBlank() }?.let { Answer.Words(it) }
        else -> item.choices.firstOrNull { it.id == chosen }?.let { Answer.Pick(it) }
    }
    val needed = neededByLabel(item.neededBy, now)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(
            width = if (problem != null) 1.5.dp else 1.dp,
            color = if (problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StatusPill(
                    text = "Question",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                if (needed != null) StatusPill(
                    text = needed,
                    containerColor = if (needed.startsWith("Was")) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = if (needed.startsWith("Was")) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                Text(
                    text = listOf(item.asker, ago(item.askedAt, now)).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
            Text(item.question, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            PassedBackBefore(item.passedBack)
            if (item.choices.isNotEmpty()) Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in item.choices) ChoiceRow(
                    label = c.label,
                    detail = c.detail,
                    pickedBy = if (c.pick) item.asker else null,
                    selected = chosen == c.id,
                    enabled = answering && !busy,
                    onSelect = { chosen = c.id },
                )
                if (item.ownWords) ChoiceRow(
                    label = "Answer in my own words",
                    detail = "",
                    pickedBy = null,
                    selected = chosen == OWN_WORDS,
                    enabled = answering && !busy,
                    onSelect = { chosen = OWN_WORDS },
                )
            }
            if (item.because.isNotBlank()) Text(
                text = "Why ${item.asker} would pick it: ${item.because}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (writing && answering) OutlinedTextField(
                value = words,
                onValueChange = { words = it },
                enabled = !busy,
                label = { Text("Your answer") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            if (problem != null) AnswerProblemBox(problem, about = null, onDismiss = onDismissProblem)
            if (!item.canAnswer) Text(
                text = "This one can't be answered here. Open it on the board.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (passingBack && item.canPassBack) PassBackBox(item.toPassBack(), item.passedBack, busy, onPassBack, onCancel = { passingBack = false })
            else if (item.canAnswer || item.canPassBack) FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (item.canAnswer) Button(
                    onClick = { answer?.let { onAnswer(item, it) } },
                    enabled = answer != null && !busy,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) { Text(if (busy) "Sending…" else "Send answer") }
                if (item.canPassBack) PassBackButton(busy, onClick = { passingBack = true })
            }
            Text(
                text = listOf(item.card, item.cardTitle).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (openableLink(item.url) != null) TextButton(onClick = { open(item.url) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (item.canAnswer) "Open the card" else "Open it on the board") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceRow(label: String, detail: String, pickedBy: String?, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = null, enabled = enabled)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.align(Alignment.CenterVertically))
                    if (pickedBy != null) StatusPill(
                        text = "$pickedBy would pick this",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
                if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** [about] names the question when its card has already left the list. */
@Composable
internal fun AnswerProblemBox(problem: AnswerProblem, about: String?, onDismiss: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val title = when {
                problem.passingBack -> if (problem.settled) "It wasn't passed back" else "It may not have been passed back"
                else -> if (problem.settled) "Your answer wasn't saved" else "Your answer may not have been sent"
            }
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (about != null) Text(about, style = MaterialTheme.typography.bodyMedium)
            Text(problem.message, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 44.dp)) {
                Text("Dismiss", color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}
