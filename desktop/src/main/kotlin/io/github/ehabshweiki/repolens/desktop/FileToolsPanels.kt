package io.github.ehabshweiki.repolens.desktop

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatTextdirectionLToR
import androidx.compose.material.icons.filled.FormatTextdirectionRToL
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection as UiTextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ehabshweiki.repolens.core.Location
import io.github.ehabshweiki.repolens.core.PathParts
import io.github.ehabshweiki.repolens.core.TextDirection
import java.time.Instant

/**
 * «مقارنة مع…» للملف المفتوح (P5.9)، كورقة أندرويد: ملف آخر، أو آخر قراءة، أو فرع، أو commit من سجلّه.
 * الاختيار يفتح الملف بنسخته مقارنةً بما اختير.
 */
@Composable
fun CompareWithDialog(model: DesktopModel, onClose: () -> Unit) {
    val loc = model.location
    val choices by produceState<DesktopModel.CompareChoices?>(null, loc) { value = model.compareChoices() }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text(tr("إلغاء", "Cancel")) } },
        title = { Text(tr("مقارنة مع…", "Compare with…")) },
        text = {
            Column(Modifier.width(520.dp).heightIn(max = 560.dp)) {
                // ملف آخر: يُختار من القائمة أو الشجرة، كما كان زرّه
                if (loc is Location.File) {
                    ChoiceRow(tr("ملف آخر…", "Another file…"), tr("يُختار من القائمة أو الشجرة بعدها", "Then pick it from the list or the tree")) {
                        onClose()
                        model.startCompare()
                    }
                }
                val c = choices
                if (c == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp))
                    return@Column
                }
                LazyColumn(Modifier.fillMaxWidth()) {
                    c.lastRead?.let { mark ->
                        item {
                            ChoiceRow(DesktopModel.LAST_READ, DATE.format(Instant.ofEpochMilli(mark.at)) + " · " + mark.commit.take(7)) {
                                onClose()
                                model.compareAgainst(mark.commit, c.path, DesktopModel.LAST_READ)
                            }
                        }
                    }
                    if (c.branches.isNotEmpty()) {
                        item { Section(tr("الفروع", "Branches")) }
                        items(c.branches, key = { "b:$it" }) { b ->
                            ChoiceRow(b, null, ltr = true) {
                                onClose()
                                model.compareAgainst(b, c.path, b)
                            }
                        }
                    }
                    item { Section(tr("سجلّ الملف", "File history")) }
                    items(c.history, key = { "c:" + it.commit.id }) { fc ->
                        val moved = if (fc.path != c.path) tr(" · كان ${fc.path}", " · formerly ${fc.path}") else ""
                        ChoiceRow(fc.commit.shortMessage, listOf(fc.commit.authorName, formatTime(fc.commit.time), fc.commit.shortId).joinToString(" · ") + moved) {
                            onClose()
                            model.compareAgainst(fc.commit.id, fc.path, model.commitLabel(fc))
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun Section(text: String) {
    Text(
        text,
        Modifier.padding(top = 12.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun ChoiceRow(title: String, sub: String?, ltr: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp, horizontal = 4.dp)) {
        Text(
            title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium.copy(textDirection = if (ltr) UiTextDirection.Ltr else directionOf(title)),
        )
        sub?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

private val DIRECTIONS: List<Pair<TextDirection, String>>
    get() = listOf(
        TextDirection.AUTO to tr("تلقائي", "Auto"),
        TextDirection.RTL to tr("من اليمين لليسار", "Right to left"),
        TextDirection.LTR to tr("من اليسار لليمين", "Left to right"),
    )

/**
 * اتجاه النص لهذا الملف وحده (P5.9)، كزرّ أندرويد: أيقونته بالاتجاه الذي رُسم به، وقائمته الثلاثة. ملف حدّد
 * اتجاهه بنفسه (dir: في رأسه) يُذكر ذلك ولا يُغيَّر من القائمة.
 */
@Composable
fun DirectionButton(model: DesktopModel, shownDir: String?, fromFile: Boolean) {
    var open by remember { mutableStateOf(false) }
    val current = model.fileDirection() ?: return
    IconButton(onClick = { open = true }) {
        Icon(if (shownDir == "ltr") Icons.Filled.FormatTextdirectionLToR else Icons.Filled.FormatTextdirectionRToL, tr("اتجاه النص لهذا الملف", "Text direction for this file"))
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (fromFile) DropdownMenuItem(text = { Text(tr("محدَّد في الملف (dir:)", "Set in the file (dir:)")) }, onClick = { open = false }, enabled = false)
            DIRECTIONS.forEach { (d, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    leadingIcon = { RadioButton(selected = current == d, onClick = null) },
                    onClick = {
                        open = false
                        model.setFileDirection(d)
                    },
                    enabled = !fromFile,
                )
            }
            HorizontalDivider()
            Text(
                tr("لهذا الملف وحده؛ الافتراضي في الإعدادات.", "For this file only; the default is in Settings."),
                Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * شريط المسار فوق العارض (P5.9، كـ P4.7 في أندرويد): اسم المستودع ثم مجلدات الملف ثم اسمه. نقرة على جزء
 * تفتح مجلده في الشريط الجانبي، ونقرة يمنى تنسخ المسار حتى ذلك الجزء مسبوقاً باسم المستودع.
 */
@Composable
fun PathBar(model: DesktopModel) {
    val loc = model.location ?: return
    val path = when (loc) {
        is Location.File -> loc.path
        is Location.Diff -> loc.path
        else -> return
    }
    val local = (loc as? Location.File)?.local == true || (loc as? Location.Diff)?.localNew == true
    val root = model.state.repo(loc.repoId)?.name ?: return
    val parts = PathParts.split(path)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PathPart(root, bold = false, onOpen = { model.showFolder("") }, copyText = root)
        parts.forEachIndexed { i, name ->
            Text(" › ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val last = i == parts.lastIndex
            val dir = parts.take(i + 1).joinToString("/")
            PathPart(
                name,
                bold = last,
                // الملف نفسه معروض: نقرته تُظهر مجلده؛ والملف المحلي في مجلده المحلي من القائمة نفسها
                onOpen = { model.showFolder(if (last) parts.dropLast(1).joinToString("/") else dir) },
                copyText = PathParts.copyText(root, path, i),
            )
        }
        if (local) Text("  " + DesktopModel.LOCAL_BADGE, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun PathPart(name: String, bold: Boolean, onOpen: () -> Unit, copyText: String) {
    ContextMenuArea(items = { listOf(ContextMenuItem(tr("نسخ المسار حتى هنا", "Copy path up to here")) { copy(copyText) }) }) {
        Text(
            name,
            Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onOpen).padding(horizontal = 2.dp, vertical = 2.dp),
            maxLines = 1,
            style = MaterialTheme.typography.labelMedium.copy(textDirection = directionOf(name)),
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
        )
    }
}
