package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.Comment
import io.github.ehabshweiki.docsreader.core.CommentTarget
import io.github.ehabshweiki.docsreader.core.CommentType
import io.github.ehabshweiki.docsreader.core.GitHubErrorKind
import io.github.ehabshweiki.docsreader.core.SendFailure
import io.github.ehabshweiki.docsreader.core.LineRange

/*
 * لوحات التعليق تُرسم داخل الشاشة تحت العارض، لا في نافذة حوار: يبقى النص المعلَّق عليه ظاهراً
 * فوقها أثناء الكتابة.
 */

val NoteColor = Color(0xFF9A6700)

fun commentTypeLabel(type: CommentType): Int = when (type) {
    CommentType.NOTE -> R.string.comment_type_note
    CommentType.QUESTION -> R.string.comment_type_question
    CommentType.SUGGESTION -> R.string.comment_type_suggestion
    CommentType.ERROR -> R.string.comment_type_error
}

/** الألوان نفسها التي تأخذها شارات التعليق في العارض. */
fun commentTypeColor(type: CommentType): Color = when (type) {
    CommentType.NOTE -> NoteColor
    CommentType.QUESTION -> ModifiedColor
    CommentType.SUGGESTION -> AddedColor
    CommentType.ERROR -> RemovedColor
}

/** «السطر 6» أو «السطور 3-4». علامة الاتجاه تمنع انقلاب المدى إلى «4-3» بعد كلمة عربية. */
@Composable
fun linesLabel(range: LineRange): String =
    stringResource(if (range.count == 1) R.string.comment_line else R.string.comment_lines, "‎$range‎")

/**
 * حالة إرسال التعليق: «لم يُرسل بعد»، «ينتظر الإرسال»، «تعليق مراجعة على Pull Request رقم 7»...
 * [sendable] خطأ لمستودع ليس على GitHub: تعليقه يبقى على الجهاز.
 */
@Composable
fun commentStatus(c: Comment, sending: Boolean, sendable: Boolean): String {
    val sent = c.sent
    // معرّف النص يُختار أولاً ثم يُقرأ بنداء واحد (انظر الملاحظة في CommentComposer)
    val id = when {
        sent != null -> when (sent.target) {
            CommentTarget.REVIEW -> R.string.comment_sent_review
            CommentTarget.COMMIT -> R.string.comment_sent_commit
            CommentTarget.ISSUE -> R.string.comment_sent_issue
        }
        sending -> R.string.comment_status_sending
        c.queued -> R.string.comment_status_queued
        !sendable -> R.string.comment_status_local
        else -> R.string.comment_not_sent
    }
    return stringResource(id, sent?.number ?: 0)
}

/** سبب رفض GitHub لتعليق، وما يستطيع المستخدم فعله. */
@Composable
fun failureText(f: SendFailure): String {
    val permission = f.permission
    val (id, arg) = when {
        f.status == 410 -> R.string.send_fail_issues_off to ""
        f.kind == GitHubErrorKind.FORBIDDEN && permission != null ->
            (if (permission.startsWith("pull_requests=read")) R.string.send_fail_pull_permission else R.string.send_fail_permission) to permission
        f.kind == GitHubErrorKind.NOT_FOUND -> R.string.send_fail_not_found to ""
        else -> R.string.send_fail_forbidden to f.message
    }
    return stringResource(id, arg)
}

/** السطور المختارة ونصها بعد القراءة من المستودع؛ كلاهما null إن لم يكن فيها نص. */
data class Quoted(val range: LineRange?, val text: String?)

/** ما يكتبه المستخدم في لوحة التعليق قبل الحفظ. */
class CommentDraft(editing: Comment?) {
    var type by mutableStateOf(editing?.type ?: CommentType.NOTE)
    var body by mutableStateOf(editing?.body.orEmpty())
    /** null ما دام المستخدم لم يعدّل النص المقترح: يبدأ من نص السطور نفسها. */
    var suggestion by mutableStateOf(editing?.suggestion)
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column {
            HorizontalDivider()
            content()
        }
    }
}

/** في وضع التعليق قبل اختيار شيء: ما المطلوب، وكيف يُلغى. */
@Composable
fun CommentHint(onCancel: () -> Unit) {
    Panel {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AddComment, null, Modifier.size(20.dp))
            Text(stringResource(R.string.comment_hint), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
            TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
        }
    }
}

/**
 * لوحة كتابة تعليق جديد أو تعديل تعليق محفوظ.
 * [quote] نص السطور، أو null ما دام يُقرأ. [onExtend] غير null لتعليق جديد: يوسّع السطور أو يقلّصها.
 */
@Composable
fun CommentComposer(
    draft: CommentDraft,
    range: LineRange?,
    quote: String?,
    onExtend: ((Int) -> Unit)?,
    maxHeight: Dp,
    noText: Boolean = false,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    val suggesting = draft.type == CommentType.SUGGESTION
    val changedText = suggesting && draft.suggestion != null && draft.suggestion != quote
    val canSave = quote != null && range != null && (draft.body.isNotBlank() || changedText)
    // النصوص تُحسب هنا لا داخل معاملات العناصر: استدعاء مشروط هناك أفسد شجرة الواجهة عند تغيّر السطور
    val lines = if (range != null) linesLabel(range) else ""
    val noTextLabel = stringResource(R.string.comment_no_text)
    // المعاينة سطران فقط: الأسطر الفارغة بين الكتل لا تأخذ مكان النص
    val preview = quote?.lineSequence()?.filter { it.isNotBlank() }?.joinToString("\n") ?: if (noText) noTextLabel else "…"
    Panel {
        // الرأس (السطور والحفظ) ثابت، والحقول تحته تُمرَّر إن ضاقت المساحة
        Column(Modifier.heightIn(max = maxHeight).padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    lines,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 4.dp),
                )
                if (onExtend != null) {
                    IconButton(onClick = { onExtend(-1) }) { Icon(Icons.Filled.Remove, stringResource(R.string.comment_shrink)) }
                    IconButton(onClick = { onExtend(1) }) { Icon(Icons.Filled.Add, stringResource(R.string.comment_extend)) }
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
                    Button(onClick = onSave, enabled = canSave) { Text(stringResource(R.string.save)) }
                }
            }
          Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Quote(preview, maxLines = 2)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (type in CommentType.entries) {
                    FilterChip(
                        selected = draft.type == type,
                        onClick = { draft.type = type },
                        label = { Text(stringResource(commentTypeLabel(type))) },
                    )
                }
            }
            OutlinedTextField(
                value = draft.body,
                onValueChange = { draft.body = it },
                label = { Text(stringResource(R.string.comment_body)) },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth(),
            )
            if (suggesting) {
                OutlinedTextField(
                    value = draft.suggestion ?: quote.orEmpty(),
                    onValueChange = { draft.suggestion = it },
                    label = { Text(stringResource(R.string.comment_suggestion)) },
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
          }
        }
    }
}

@Composable
private fun Quote(text: String, maxLines: Int, mono: Boolean = false) {
    Text(
        text,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodySmall,
        fontFamily = if (mono) FontFamily.Monospace else null,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

/** نوع التعليق بلونه، ثم سطوره وحالة إرساله ووقته. */
@Composable
fun CommentMeta(comment: Comment, status: String, extra: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(commentTypeLabel(comment.type)),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            modifier = Modifier.background(commentTypeColor(comment.type), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
        )
        Text(
            joinParts(extra, status, relativeTime(comment.sent?.at ?: comment.updatedAt)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** التعليقات التي على الكتلة التي لمس المستخدم شارتها. [sendable]: المستودع على GitHub. */
@Composable
fun CommentList(
    comments: List<Comment>,
    rangeOf: (Comment) -> LineRange,
    maxHeight: Dp,
    sending: Set<String>,
    sendable: Boolean,
    onEdit: (Comment) -> Unit,
    onDelete: (Comment) -> Unit,
    onSend: (Comment) -> Unit,
    onOpen: (Comment) -> Unit,
    onClose: () -> Unit,
) {
    Panel {
        Column(Modifier.heightIn(max = maxHeight)) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.comments), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
            }
          Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            comments.forEachIndexed { i, c ->
                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                Column(Modifier.padding(start = 16.dp, end = 8.dp)) {
                    val busy = c.id in sending
                    CommentMeta(c, commentStatus(c, busy, sendable), linesLabel(rangeOf(c)))
                    if (c.body.isNotEmpty()) Text(c.body, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp, end = 8.dp))
                    c.suggestion?.let {
                        Text(stringResource(R.string.comment_suggestion), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                        Column(Modifier.padding(end = 8.dp)) { Quote(it, maxLines = 6, mono = true) }
                    }
                    c.failure?.let {
                        Text(failureText(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp, end = 8.dp))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { onDelete(c) }, enabled = !busy) { Text(stringResource(R.string.delete)) }
                        if (c.isSent) {
                            TextButton(onClick = { onOpen(c) }) { Text(stringResource(R.string.open_on_github)) }
                        } else {
                            TextButton(onClick = { onEdit(c) }, enabled = !busy) { Text(stringResource(R.string.edit)) }
                            if (sendable) TextButton(onClick = { onSend(c) }, enabled = !busy) { Text(stringResource(R.string.send)) }
                        }
                    }
                }
            }
          }
        }
    }
}
