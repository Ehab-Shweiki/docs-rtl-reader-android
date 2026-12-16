package io.github.ehabshweiki.docsreader.desktop

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ehabshweiki.docsreader.core.LocalEntry
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.TreeFile
import io.github.ehabshweiki.docsreader.core.TreeFolder
import kotlinx.coroutines.launch
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/** شارة صغيرة لملف أو مجلد محلي: خارج git، بلا تاريخ. */
@Composable
fun LocalBadge() {
    Text(
        "محلي",
        Modifier.background(MaterialTheme.colorScheme.tertiaryContainer).padding(horizontal = 6.dp, vertical = 1.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onTertiaryContainer,
    )
}

/**
 * شجرة كل ملفات الفرع بجانب الملف المعروض (ومعها الملفات المحلية بشارتها)، كلوحة الشجرة في أندرويد: نقرة
 * على مجلد تفتحه أو تطويه، ونقرة على ملف تفتحه (ومع Ctrl في تبويب جديد). مجلدات الملف المعروض مفتوحة.
 */
@Composable
fun FileTreePane(model: DesktopModel, modifier: Modifier) {
    val tree = model.tree
    val open = model.treeOpen
    val rows = remember(tree, open) { tree?.rows(open).orEmpty() }
    val ctrl = ctrlPressed()
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                tree?.let { "${it.size} ملفاً" } ?: "",
                Modifier.weight(1f).padding(start = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconButton(onClick = model::expandAll) { Icon(Icons.Filled.UnfoldMore, "فتح الكل") }
            IconButton(onClick = model::collapseAll) { Icon(Icons.Filled.UnfoldLess, "طيّ الكل") }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(rows, key = { (if (it is TreeFolder) "d:" else "f:") + it.path }) { r ->
                val shown = r is TreeFile && model.shownPath == r.path && model.location?.repoId == model.selectedId &&
                    ((model.location as? Location.File)?.local ?: false) == r.local
                ContextMenuArea(items = {
                    when (r) {
                        is TreeFolder -> listOf(
                            ContextMenuItem(if (r.open) "طيّ" else "فتح") { model.toggleFolder(r.path) },
                            ContextMenuItem("نسخ المسار") { model.copyPath(model.selectedId, r.path) },
                        )
                        is TreeFile -> fileMenu(model, r.path, isDir = false, local = r.local) { model.openTreeFile(r) }
                    }
                }) {
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (shown) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background)
                        .clickable {
                            when (r) {
                                is TreeFolder -> model.toggleFolder(r.path)
                                is TreeFile -> model.openTreeFile(r, newTab = ctrl() && model.comparing == null)
                            }
                        }
                        .padding(start = (8 + r.depth * 16).dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (r is TreeFolder) {
                        // مفتوحاً يشير إلى الأسفل، ومطويّاً إلى اتجاه القراءة: «›» في اللغات من اليسار، و«‹» في العربية (يُعكس وحده)
                        Icon(if (r.open) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp))
                        Icon(Icons.Filled.Folder, null, Modifier.size(18.dp))
                    } else {
                        Spacer(Modifier.width(18.dp))
                        Icon(Icons.AutoMirrored.Filled.InsertDriveFile, null, Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        r.name,
                        Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (shown) FontWeight.Bold else FontWeight.Normal,
                        style = LocalTextStyle.current.copy(textDirection = directionOf(r.name)),
                    )
                    if (r is TreeFolder) {
                        Spacer(Modifier.width(6.dp))
                        Text("${r.files}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (r.local) {
                        Spacer(Modifier.width(6.dp))
                        LocalBadge()
                    }
                }
                }
            }
        }
    }
}

/** صف ملف أو مجلد محلي في قائمة المجلد: بشارته، ولملفٍّ زرّ حذف يسأل قبل الحذف. */
@Composable
fun LocalEntryRow(model: DesktopModel, e: LocalEntry) {
    val ctrl = ctrlPressed()
    var ask by remember { mutableStateOf(false) }
    val shown = (model.location as? Location.File)?.let { it.local && it.path == e.path } == true
    ContextMenuArea(items = {
        fileMenu(model, e.path, e.isDir, local = true) { model.openLocal(e) } +
            (if (e.isDir) emptyList() else listOf(ContextMenuItem("حذف الملف المحلي…") { ask = true }))
    }) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (shown) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background)
            .clickable { model.openLocal(e, newTab = !e.isDir && ctrl() && model.comparing == null) }
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (e.isDir) Icons.Filled.Folder else Icons.AutoMirrored.Filled.InsertDriveFile, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            e.name,
            Modifier.weight(1f, fill = false).padding(vertical = 5.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = LocalTextStyle.current.copy(textDirection = directionOf(e.name)),
        )
        Spacer(Modifier.width(6.dp))
        LocalBadge()
        Spacer(Modifier.weight(1f))
        if (!e.isDir) IconButton(onClick = { ask = true }, Modifier.size(32.dp)) { Icon(Icons.Filled.Delete, "حذف الملف المحلي", Modifier.size(18.dp)) }
    }
    }
    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text("حذف الملف المحلي") },
            text = { Text("يُحذف «${e.name}» من هذا الجهاز. ليس في git، فلا يعود بتحديث.") },
            confirmButton = { TextButton(onClick = { ask = false; model.deleteLocal(e.path) }) { Text("حذف") } },
            dismissButton = { TextButton(onClick = { ask = false }) { Text("إلغاء") } },
        )
    }
}

/** نافذة النظام لاختيار ملفات تُضاف محلياً إلى المجلد المفتوح. */
fun chooseLocalFiles(): List<File> {
    val d = FileDialog(null as Frame?, "إضافة ملفات محلية", FileDialog.LOAD)
    d.isMultipleMode = true
    d.isVisible = true
    return d.files?.toList().orEmpty()
}

/** نافذة النظام لاختيار مكان الصفحة المصدَّرة، باسمها المقترح؛ null إن أُلغيت. */
fun chooseExportFile(name: String): File? {
    val d = FileDialog(null as Frame?, "حفظ الصفحة", FileDialog.SAVE)
    d.file = name
    d.isVisible = true
    val file = d.file ?: return null
    val dir = d.directory ?: return null
    return File(dir, file)
}

/**
 * تصدير المعروض صفحة HTML تُفتح في أي متصفح، كما في أندرويد: شكل المقارنة (يبدأ بما يُعرض)، وتفاصيل
 * المستودع (لا تُضمَّن إلا بإذن)، ثم نافذة الحفظ.
 */
@Composable
fun ExportDialog(model: DesktopModel, viewer: ChromiumViewer, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var layout by remember { mutableStateOf(viewer.ui.layout) }
    var details by remember { mutableStateOf(false) }
    val diff = model.location is Location.Diff
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("تصدير صفحة HTML") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("صفحة واحدة بالتنسيق والألوان، تُفتح في أي متصفح دون التطبيق.")
                if (diff && layout != null) {
                    Text("شكل المقارنة", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(layout == "inline", { layout = "inline" }, label = { Text("موحّد") })
                        FilterChip(layout == "under", { layout = "under" }, label = { Text("موحّد، تحت السطر") })
                        FilterChip(layout == "split", { layout = "split" }, label = { Text("جنباً إلى جنب") })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(details, { details = it })
                    Text("تضمين تفاصيل المستودع: اسمه، والفروع والـ commits المقارَنة، وروابط ملفاته على المنصة", style = MaterialTheme.typography.bodyMedium)
                }
                model.exportName(details)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val name = model.exportName(details) ?: return@TextButton onClose()
                onClose()
                val file = chooseExportFile(name) ?: return@TextButton
                scope.launch { model.export(details, layout.takeIf { diff }, file) { viewer.export(it) } }
            }) { Text("حفظ…") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("إلغاء") } },
    )
}
