package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.Note
import io.github.ehabshweiki.docsreader.core.NoteFilter
import io.github.ehabshweiki.docsreader.web.NoteSelection

/*
 * لوحات الملاحظات السريعة تحت العارض، كلوحات التعليق: العبارة تبقى ظاهرة فوقها.
 */

/** لون الملاحظات، كما في العارض. */
val QuickNoteColor = Color(0xFF1A7F37)
private val GoneColor = Color(0xFF6E7781)

/** خيارات «الملاحظات المعروضة» في ⋮. */
internal val NOTE_FILTERS = listOf(
    NoteFilter.CURRENT to R.string.notes_current,
    NoteFilter.PREVIOUS to R.string.notes_previous,
    NoteFilter.BOTH to R.string.notes_both,
)

/** ملاحظة تُكتب الآن: على عبارة جديدة ([selection]) أو تعديل محفوظة ([editing]). */
class NoteDraft(val selection: NoteSelection?, val editing: Note?) {
    var body by mutableStateOf(editing?.body.orEmpty())
    val phrase: String get() = editing?.phrase ?: selection?.phrase.orEmpty()
}

/** لوحة كتابة ملاحظة: العبارة، وحقل النص يأخذ التركيز. */
@Composable
fun NoteComposer(draft: NoteDraft, maxHeight: Dp, onCancel: () -> Unit, onSave: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Panel {
        Column(Modifier.heightIn(max = maxHeight).padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (draft.editing != null) R.string.note_edit else R.string.note_new),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = QuickNoteColor,
                    modifier = Modifier.padding(start = 4.dp),
                )
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
                    Button(onClick = onSave, enabled = draft.body.isNotBlank()) { Text(stringResource(R.string.save)) }
                }
            }
            Quote("«${draft.phrase}»", maxLines = 3)
            OutlinedTextField(
                value = draft.body,
                onValueChange = { draft.body = it },
                placeholder = { Text(stringResource(R.string.note_hint)) },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).focusRequester(focus),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun stateLabel(state: String?): String? = when (state) {
    "same" -> stringResource(R.string.note_state_same)
    "changed" -> stringResource(R.string.note_state_changed)
    "removed" -> stringResource(R.string.note_state_removed)
    "gone" -> stringResource(R.string.note_state_gone)
    else -> null
}

/**
 * ملاحظات عبارة لمسها المستخدم، أو كل ملاحظات الملف: لكل منها عبارتها وحالها، وما كُتبت عليه إن
 * تغيّر، ونصها، وأزرارها. [states]: حال كل ملاحظة كما وجدها العارض.
 */
@Composable
fun NoteList(
    title: String,
    notes: List<Note>,
    states: Map<String, String>,
    maxHeight: Dp,
    onEdit: (Note) -> Unit,
    onDelete: (Note) -> Unit,
    onOpenVersion: (Note) -> Unit,
    onClose: () -> Unit,
) {
    Panel {
        Column(Modifier.heightIn(max = maxHeight)) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                notes.forEachIndexed { i, n ->
                    if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    val state = states[n.id]
                    val moved = state != null && state != "same"
                    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            stateLabel(state)?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    modifier = Modifier
                                        .background(if (state == "gone") GoneColor else QuickNoteColor, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                            Text(
                                joinParts(shortSha(n.commit), relativeTime(n.updatedAt)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                        Column(Modifier.padding(top = 6.dp)) { Quote("«${n.phrase}»", maxLines = 2) }
                        // ما كُتبت عليه، إن لم يبقَ كما كان
                        if (moved && n.context.isNotBlank()) {
                            Text(
                                stringResource(R.string.note_was_on),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            Quote(n.context, maxLines = 4)
                        }
                        Text(n.body, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp, end = 8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { onDelete(n) }) { Text(stringResource(R.string.delete)) }
                            TextButton(onClick = { onEdit(n) }) { Text(stringResource(R.string.edit)) }
                            if (moved) TextButton(onClick = { onOpenVersion(n) }) { Text(stringResource(R.string.note_open_version)) }
                        }
                    }
                }
            }
        }
    }
}
