package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ehabshweiki.docsreader.core.ChangeKind
import io.github.ehabshweiki.docsreader.core.ChangeRow
import io.github.ehabshweiki.docsreader.core.changeFolders
import io.github.ehabshweiki.docsreader.core.changeRows
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.FileChange
import io.github.ehabshweiki.docsreader.core.FileFilterMode

/** +x −y بلوني الإضافة والحذف. اتجاهه من اليسار إلى اليمين دائماً كي لا تنقلب العلامتان في الواجهة العربية. */
@Composable
fun LineCounts(added: Int?, removed: Int?, modifier: Modifier = Modifier, prefix: String? = null) {
    if (added == null || removed == null || (added == 0 && removed == 0)) return
    Text(
        buildAnnotatedString {
            // رمز يسبق الأعداد: Σ للتراكمية في History
            if (prefix != null) append("$prefix ")
            if (added > 0) withStyle(SpanStyle(color = AddedColor)) { append("+$added") }
            if (added > 0 && removed > 0) append(" ")
            if (removed > 0) withStyle(SpanStyle(color = RemovedColor)) { append("−$removed") }
        },
        style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Ltr),
        maxLines = 1,
        modifier = modifier,
    )
}

/** مجموع السطور المضافة والمحذوفة في ملفات؛ null إن لم يكن فيها ملف نصي. */
fun totals(changes: Collection<FileChange>): Pair<Int, Int>? {
    val counted = changes.filter { it.added != null }
    if (counted.isEmpty()) return null
    return counted.sumOf { it.added!! } to counted.sumOf { it.removed!! }
}

/**
 * زر الخيارات في شاشات الملفات: التصفية، وإظهار أعداد السطور، وفتح الشجرة وطيّها. قائمة التغييرات أو
 * شجرتها تُختار من زرّين فوقها ([ListOrTree]). الخيارات محفوظة في الإعدادات فتبقى بين الشاشات.
 */
@Composable
fun RowScope.FilesOptions(
    env: ScreenEnv,
    withCounts: Boolean,
    /** في عرض الشجرة: فتح كل المجلدات وطيّها. */
    onExpandAll: (() -> Unit)? = null,
    onCollapseAll: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    var customDialog by remember { mutableStateOf(false) }
    val vm = env.vm
    val s = env.state.settings
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.FilterList, stringResource(R.string.file_options)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onExpandAll != null && onCollapseAll != null && s.changesAsTree) {
                DropdownMenuItem(text = { Text(stringResource(R.string.expand_all)) }, onClick = { open = false; onExpandAll() })
                DropdownMenuItem(text = { Text(stringResource(R.string.collapse_all)) }, onClick = { open = false; onCollapseAll() })
            }
            if (withCounts) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.show_line_counts)) },
                    leadingIcon = { if (s.showLineCounts) Icon(Icons.Filled.Check, null) },
                    onClick = { open = false; vm.updateSettings { it.copy(showLineCounts = !it.showLineCounts) } },
                )
            }
            if (withCounts || (onExpandAll != null && s.changesAsTree)) HorizontalDivider()
            val modes = listOf(
                FileFilterMode.ALL to R.string.filter_all,
                FileFilterMode.MARKDOWN to R.string.filter_markdown,
                FileFilterMode.CUSTOM to R.string.filter_custom,
            )
            for ((mode, label) in modes) {
                DropdownMenuItem(
                    text = { Text(if (mode == FileFilterMode.CUSTOM && s.customFilter.isNotBlank()) stringResource(label) + " (" + s.customFilter.trim() + ")" else stringResource(label)) },
                    leadingIcon = { if (s.fileFilter == mode) Icon(Icons.Filled.Check, null) },
                    onClick = {
                        open = false
                        if (mode == FileFilterMode.CUSTOM) customDialog = true else vm.updateSettings { it.copy(fileFilter = mode) }
                    },
                )
            }
        }
    }
    if (customDialog) {
        var text by remember { mutableStateOf(s.customFilter) }
        AlertDialog(
            onDismissRequest = { customDialog = false },
            title = { Text(stringResource(R.string.filter_custom_title)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.filter_custom_hint)) },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    customDialog = false
                    vm.updateSettings { it.copy(fileFilter = FileFilterMode.CUSTOM, customFilter = text) }
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { customDialog = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/**
 * قائمة جانبية بملفات المقارنة المتغيرة على هيئة شجرة: الأعداد والحالة عند كل ملف ومجلد، وفتح الكل وطيّه.
 * تُرسم في الشاشات الواسعة فقط، ويمكن إخفاؤها. [changes] null ما دامت تُقرأ.
 */
@Composable
fun ChangedFilesPanel(
    changes: List<FileChange>?,
    selected: String,
    counts: Boolean,
    onOpen: (FileChange) -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var collapsed by remember(changes) { mutableStateOf(emptySet<String>()) }
    val folders = remember(changes) { changeFolders(changes.orEmpty()) }
    val rows = remember(changes, collapsed) { changeRows(changes.orEmpty(), collapsed) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.files_panel_title, changes?.size ?: 0),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { collapsed = emptySet() }) { Icon(Icons.Filled.UnfoldMore, stringResource(R.string.expand_all)) }
            IconButton(onClick = { collapsed = folders }) { Icon(Icons.Filled.UnfoldLess, stringResource(R.string.collapse_all)) }
            IconButton(onClick = onHide) { Icon(Icons.Filled.Close, stringResource(R.string.hide_files_panel)) }
        }
        HorizontalDivider()
        if (changes == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(rows, key = { r -> if (r is ChangeRow.Folder) "d:" + r.path else "f:" + (r as ChangeRow.Leaf).change.path + r.change.kind }) { r ->
                when (r) {
                    is ChangeRow.Folder -> Row(
                        Modifier.fillMaxWidth()
                            .clickable { collapsed = if (r.collapsed) collapsed - r.path else collapsed + r.path }
                            .padding(start = (8 + r.depth * 12).dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (r.collapsed) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Filled.KeyboardArrowDown,
                            null, Modifier.size(18.dp),
                        )
                        Text(baseName(r.path), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 4.dp))
                        if (counts) LineCounts(r.added, r.removed, Modifier.padding(start = 6.dp))
                    }
                    is ChangeRow.Leaf -> {
                        val c = r.change
                        val color = when (c.kind) {
                            ChangeKind.ADDED, ChangeKind.COPIED -> AddedColor
                            ChangeKind.DELETED -> RemovedColor
                            ChangeKind.RENAMED, ChangeKind.MODIFIED -> ModifiedColor
                        }
                        val letter = when (c.kind) {
                            ChangeKind.ADDED, ChangeKind.COPIED -> "A"
                            ChangeKind.DELETED -> "D"
                            ChangeKind.RENAMED -> "R"
                            ChangeKind.MODIFIED -> "M"
                        }
                        Row(
                            Modifier.fillMaxWidth()
                                .background(if (c.path == selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                                .clickable { onOpen(c) }
                                .padding(start = (8 + r.depth * 12).dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // حالة الملف بحرف ملوَّن: مضاف A، معدَّل M، محذوف D، معاد تسميته R
                            Text(letter, color = color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.width(18.dp))
                            Text(
                                baseName(c.path),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textDecoration = if (c.kind == ChangeKind.DELETED) TextDecoration.LineThrough else null,
                                modifier = Modifier.weight(1f),
                            )
                            if (counts) LineCounts(c.added, c.removed, Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * قائمة الملفات المتغيّرة أو شجرتها، بزرّين ظاهرين فوقها حيث تُعرض (P4.37)؛ الاختيار محفوظ فيبقى بين
 * الشاشات.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListOrTree(asTree: Boolean, onChange: (Boolean) -> Unit) {
    val ways = listOf(false to (Icons.AutoMirrored.Filled.List to R.string.show_as_list), true to (Icons.Outlined.AccountTree to R.string.show_as_tree))
    SingleChoiceSegmentedButtonRow {
        ways.forEachIndexed { i, (tree, look) ->
            SegmentedButton(
                selected = asTree == tree,
                onClick = { onChange(tree) },
                shape = SegmentedButtonDefaults.itemShape(i, ways.size),
                icon = {},
            ) { Icon(look.first, stringResource(look.second), Modifier.size(18.dp)) }
        }
    }
}
