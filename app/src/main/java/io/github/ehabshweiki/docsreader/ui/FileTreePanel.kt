package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.EntryKind
import io.github.ehabshweiki.docsreader.core.FileFilters
import io.github.ehabshweiki.docsreader.core.FileTree
import io.github.ehabshweiki.docsreader.core.RepoEntry
import io.github.ehabshweiki.docsreader.core.TreeFile
import io.github.ehabshweiki.docsreader.core.TreeFolder
import io.github.ehabshweiki.docsreader.core.TreeRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** عرض الشاشة الذي تبقى عنده اللوحة الجانبية بجانب المحتوى؛ وما دونه (الهاتف) تُفتح فوقه. */
const val SIDE_PANEL_MIN_WIDTH_DP = 720

/** الشاشة تتسع للوحة جانبية بجانب المحتوى (لوح، سطح مكتب، هاتف بالعرض الواسع). */
@Composable
fun wideForSidePanel(): Boolean = LocalConfiguration.current.screenWidthDp >= SIDE_PANEL_MIN_WIDTH_DP

/**
 * شجرة ملفات النسخة [rev] (null: رأس الفرع، ومعها الملفات المحلية)، بتصفية الملفات المختارة.
 * تُقرأ ما دامت ظاهرة [on]، وتبقى ما بقيت النسخة فلا تُقرأ من جديد مع كل ملف يُفتح منها.
 */
@Composable
fun rememberFileTree(env: ScreenEnv, repo: RepoEntry, rev: String?, on: Boolean): FileTree? {
    val vm = env.vm
    val s = env.state.settings
    val localChanges by vm.localChanges.collectAsStateWithLifecycle()
    val tree by produceState<FileTree?>(null, repo.id, rev, repo.branch, repo.lastFetchedAt, on, s.fileFilter, s.customFilter, if (rev == null) localChanges else 0) {
        if (!on) return@produceState
        value = withContext(Dispatchers.IO) {
            val git = vm.repos.get(repo.id) ?: return@withContext null
            val matches = { p: String -> FileFilters.matches(s.fileFilter, s.customFilter, p) }
            val local = if (rev == null) vm.repos.local(repo.id)?.all().orEmpty().filter(matches) else emptyList()
            FileTree(git.allFiles(rev ?: repo.branch).filter(matches), local)
        }
    }
    return tree
}

/** المجلدات المفتوحة في الشجرة: [reveal] (مجلدات الملف المفتوح، أو المجلد المفتوح نفسه) تُفتح كلما تغيّرت. */
@Composable
fun rememberTreeOpen(repoId: String, rev: String?, reveal: Set<String>): MutableState<Set<String>> {
    val open = remember(repoId, rev) { mutableStateOf(reveal) }
    LaunchedEffect(reveal) { open.value = open.value + reveal }
    return open
}

/**
 * المحتوى ولوحة جانبية: في الشاشة الواسعة بجانبه، وفي الهاتف فوقه من جهة البداية، ولمسة خارجها
 * تطويها ([onDismiss]). [content] يأخذ ما بقي، بقياساته.
 */
@Composable
fun SidePanelLayout(
    on: Boolean,
    wide: Boolean,
    onDismiss: () -> Unit,
    panel: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    Row(modifier) {
        if (on && wide) {
            panel(Modifier.width(300.dp).fillMaxHeight())
            VerticalDivider()
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
            content()
            if (on && !wide) {
                Box(
                    Modifier.fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.32f))
                        .clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss),
                )
                Surface(Modifier.fillMaxHeight().width(min(320.dp, maxWidth * 0.85f)).align(Alignment.TopStart), shadowElevation = 8.dp) {
                    panel(Modifier.fillMaxSize())
                }
            }
        }
    }
}

/**
 * شجرة ملفات النسخة بجانب ملف مفتوح (لا مقارنة) أو مجلد: المجلدات تُفتح وتُطوى باللمس، و[selected]
 * (الملف أو المجلد المفتوح) مميَّز ويظهر في القائمة كلما تغيّر. الضغط المطوّل على صف يفتح قائمته [menu].
 */
@Composable
fun FileTreePanel(
    tree: FileTree?,
    selected: String,
    open: Set<String>,
    onToggle: (String) -> Unit,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    onOpen: (TreeFile) -> Unit,
    menu: @Composable ColumnScope.(TreeRow, () -> Unit) -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember(tree, open) { tree?.rows(open).orEmpty() }
    val list = rememberLazyListState()
    val selectedAt = rows.indexOfFirst { it.path == selected }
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
            IconButton(onClick = onExpandAll, enabled = tree != null) { Icon(Icons.Filled.UnfoldMore, stringResource(R.string.expand_all)) }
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
                TreeRowItem(r, r.path == selected, onClick = {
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
