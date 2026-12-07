package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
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
fun LineCounts(added: Int?, removed: Int?, modifier: Modifier = Modifier) {
    if (added == null || removed == null || (added == 0 && removed == 0)) return
    Text(
        buildAnnotatedString {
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
 * زر الخيارات في شاشات الملفات: التصفية، وإظهار أعداد السطور، وقائمة/شجرة للتغييرات.
 * الخيارات محفوظة في الإعدادات فتبقى بين الشاشات.
 */
@Composable
fun RowScope.FilesOptions(env: ScreenEnv, withViewToggle: Boolean, withCounts: Boolean) {
    var open by remember { mutableStateOf(false) }
    var customDialog by remember { mutableStateOf(false) }
    val vm = env.vm
    val s = env.state.settings
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.FilterList, stringResource(R.string.file_options)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (withViewToggle) {
                DropdownMenuItem(
                    text = { Text(stringResource(if (s.changesAsTree) R.string.show_as_list else R.string.show_as_tree)) },
                    onClick = { open = false; vm.updateSettings { it.copy(changesAsTree = !it.changesAsTree) } },
                )
            }
            if (withCounts) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.show_line_counts)) },
                    leadingIcon = { if (s.showLineCounts) Icon(Icons.Filled.Check, null) },
                    onClick = { open = false; vm.updateSettings { it.copy(showLineCounts = !it.showLineCounts) } },
                )
            }
            if (withViewToggle || withCounts) HorizontalDivider()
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
