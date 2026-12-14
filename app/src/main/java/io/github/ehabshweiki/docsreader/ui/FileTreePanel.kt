package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.EntryKind
import io.github.ehabshweiki.docsreader.core.FileTree
import io.github.ehabshweiki.docsreader.core.TreeFile
import io.github.ehabshweiki.docsreader.core.TreeFolder
import io.github.ehabshweiki.docsreader.core.TreeRow

/**
 * شجرة ملفات النسخة بجانب ملف مفتوح (لا مقارنة): المجلدات تُفتح وتُطوى باللمس، والملف المفتوح
 * مميَّز ويظهر في القائمة كلما تغيّر. الضغط المطوّل على صف يفتح قائمته [menu]، كما في شاشة الملفات.
 */
@Composable
fun FileTreePanel(
    tree: FileTree?,
    selected: String,
    open: Set<String>,
    onToggle: (String) -> Unit,
    onCollapseAll: () -> Unit,
    onOpen: (TreeFile) -> Unit,
    menu: @Composable ColumnScope.(TreeRow, () -> Unit) -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember(tree, open) { tree?.rows(open).orEmpty() }
    val list = rememberLazyListState()
    val selectedAt = rows.indexOfFirst { it is TreeFile && it.path == selected }
    // الملف المفتوح يُمرَّر إليه إن لم يكن ظاهراً: عند فتح ملف آخر، وحين تظهر مجلداته
    LaunchedEffect(selected, tree, selectedAt >= 0) {
        if (selectedAt >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == selectedAt }) {
            list.scrollToItem((selectedAt - 3).coerceAtLeast(0))
        }
    }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.files_tree_title, tree?.size ?: 0),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onCollapseAll) { Icon(Icons.Filled.UnfoldLess, stringResource(R.string.collapse_all)) }
            IconButton(onClick = onHide) { Icon(Icons.Filled.Close, stringResource(R.string.hide_files_tree)) }
        }
        HorizontalDivider()
        if (tree == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), state = list) {
            items(rows, key = { r -> (if (r is TreeFolder) "d:" else "f:") + r.path }) { r ->
                TreeRowItem(r, r is TreeFile && r.path == selected, onClick = {
                    when (r) {
                        is TreeFolder -> onToggle(r.path)
                        is TreeFile -> onOpen(r)
                    }
                }, menu = menu)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TreeRowItem(r: TreeRow, selected: Boolean, onClick: () -> Unit, menu: @Composable ColumnScope.(TreeRow, () -> Unit) -> Unit) {
    var showMenu by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    Box {
        Row(
            Modifier.fillMaxWidth()
                .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                .combinedClickable(onClick = onClick, onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    showMenu = true
                })
                .padding(start = (8 + r.depth * 12).dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (r) {
                is TreeFolder -> {
                    Icon(if (r.open) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp))
                    Icon(Icons.Filled.Folder, null, Modifier.padding(start = 2.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
                }
                is TreeFile -> Icon(entryIcon(r.name, EntryKind.FILE), null, Modifier.padding(start = 20.dp).size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                r.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 6.dp),
            )
            if (r.local) {
                Text(
                    stringResource(R.string.local_short),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            menu(r) { showMenu = false }
        }
    }
}
