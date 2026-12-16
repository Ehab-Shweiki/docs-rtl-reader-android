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
import androidx.compose.runtime.mutableStateListOf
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
import io.github.ehabshweiki.docsreader.core.NotePart
import io.github.ehabshweiki.docsreader.core.NoteSelection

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

/** عبارة في ملاحظة تُكتب. [key] لعبارة جديدة تبقى مظلَّلة في العارض حتى الحفظ، وnull لعبارة محفوظة. */
class DraftPart(val part: NotePart, val key: String?)

/**
 * ملاحظة تُكتب الآن: جديدة على العبارة [selection] من النسخة [commit]، أو تعديل محفوظة ([editing]).
 * تُضاف إليها عبارات أخرى يظلّلها المستخدم وهي مفتوحة، فتشترك في نصها وتاريخها.
 */
class NoteDraft(selection: NoteSelection?, val editing: Note?, commit: String?) {
    var body by mutableStateOf(editing?.body.orEmpty())
    val parts = mutableStateListOf<DraftPart>().apply {
        editing?.parts?.forEach { add(DraftPart(it, null)) }
        if (selection != null && commit != null) add(DraftPart(selection.toPart(commit), "k0"))
    }
    private var next = 1

    /** العبارة المحدَّدة في العارض هي إحدى عبارات الملاحظة. */
    fun has(sel: NoteSelection) = parts.any { sel.sameAs(it.part) }

    /** تُضاف عبارة؛ يعود باسمها لتبقى مظلَّلة في العارض. */
    fun add(sel: NoteSelection, commit: String): String {
        val key = "k${next++}"
        parts.add(DraftPart(sel.toPart(commit), key))
        return key
    }
}

/** ترتيب عبارة من ملاحظة متعددة العبارات، كما في شارتها في العارض. */
@Composable
private fun PartIndex(i: Int, count: Int) {
    if (count < 2) return
    Text(
        "${i + 1}/$count",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = QuickNoteColor,
        modifier = Modifier.padding(end = 6.dp, top = 6.dp),
    )
}

/**
 * لوحة كتابة ملاحظة: عباراتها (تُزال واحدة إن كانت أكثر من واحدة)، وزر يضيف العبارة التي
 * يحدّدها المستخدم الآن في العارض ([selection])، وحقل النص يأخذ التركيز.
 */
@Composable
fun NoteComposer(
    draft: NoteDraft,
    selection: NoteSelection?,
    maxHeight: Dp,
    onAdd: (NoteSelection) -> Unit,
    onRemove: (Int) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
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
                    Button(onClick = onSave, enabled = draft.body.isNotBlank() && draft.parts.isNotEmpty()) { Text(stringResource(R.string.save)) }
                }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                draft.parts.forEachIndexed { i, p ->
                    Row(verticalAlignment = Alignment.Top) {
                        PartIndex(i, draft.parts.size)
                        Column(Modifier.weight(1f)) { Quote("«${p.part.phrase}»", maxLines = 3) }
                        if (draft.parts.size > 1) {
                            IconButton(onClick = { onRemove(i) }) { Icon(Icons.Filled.Close, stringResource(R.string.note_remove_phrase)) }
                        }
                    }
                }
            }
            // عبارة أخرى محدَّدة في العارض: تُضاف إلى هذه الملاحظة
            if (selection != null && !draft.has(selection)) {
                TextButton(onClick = { onAdd(selection) }) { Text("+ " + stringResource(R.string.note_add_phrase)) }
            } else {
                Text(
                    stringResource(R.string.note_more_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
            }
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
 * ملاحظات عبارة لمسها المستخدم، أو كل ملاحظات الملف: لكل منها عباراتها وحالها، وما كُتبت عليه إن
 * تغيّر، ونصها، وأزرارها. [states]: حال كل ملاحظة كما وجدها العارض، و[partStates] حال كل عبارة منها.
 * عبارات الملاحظة الواحدة تُعرض متتالية بترتيبها (1/3) كما في شاراتها، تحت تاريخ واحد.
 * [drawn]: ما رسمه العارض منها؛ لكل منها «الانتقال إليها» ([onGoTo]).
 */
@Composable
fun NoteList(
    title: String,
    notes: List<Note>,
    states: Map<String, String>,
    partStates: Map<String, List<String>>,
    drawn: Set<String>,
    maxHeight: Dp,
    onEdit: (Note) -> Unit,
    onDelete: (Note) -> Unit,
    onGoTo: (Note) -> Unit,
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
                        val parts = n.parts
                        val each = partStates[n.id].orEmpty()
                        // حال العبارات إن اختلفت: لكل عبارة حالها تحتها
                        val mixed = parts.size > 1 && each.filter { it.isNotEmpty() }.distinct().size > 1
                        parts.forEachIndexed { k, p ->
                            val partState = each.getOrNull(k)?.takeIf { it.isNotEmpty() } ?: state
                            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Top) {
                                PartIndex(k, parts.size)
                                Column(Modifier.weight(1f)) {
                                    Quote("«${p.phrase}»", maxLines = 2)
                                    if (mixed) {
                                        stateLabel(partState)?.let {
                                            Text(it, style = MaterialTheme.typography.labelSmall, color = if (partState == "gone") GoneColor else QuickNoteColor)
                                        }
                                    }
                                    // ما كُتبت عليه، إن لم يبقَ كما كان
                                    if (partState != null && partState != "same" && p.context.isNotBlank()) {
                                        Text(
                                            stringResource(R.string.note_was_on),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 4.dp),
                                        )
                                        Quote(p.context, maxLines = if (parts.size > 1) 2 else 4)
                                    }
                                }
                            }
                        }
                        Text(n.body, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp, end = 8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { onDelete(n) }) { Text(stringResource(R.string.delete)) }
                            TextButton(onClick = { onEdit(n) }) { Text(stringResource(R.string.edit)) }
                            if (n.id in drawn) TextButton(onClick = { onGoTo(n) }) { Text(stringResource(R.string.note_go_to)) }
                            if (moved) TextButton(onClick = { onOpenVersion(n) }) { Text(stringResource(R.string.note_open_version)) }
                        }
                    }
                }
            }
        }
    }
}
