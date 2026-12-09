@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ehabshweiki.docsreader.AppViewModel
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.ChangeKind
import io.github.ehabshweiki.docsreader.core.ChangeRow
import io.github.ehabshweiki.docsreader.core.CommitInfo
import io.github.ehabshweiki.docsreader.core.FileChange
import io.github.ehabshweiki.docsreader.core.FileCommit
import io.github.ehabshweiki.docsreader.core.FileFilterMode
import io.github.ehabshweiki.docsreader.core.FileFilters
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.PathType
import io.github.ehabshweiki.docsreader.core.changeRows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** سجلّ ملف (مع تتبّع إعادة التسمية) أو مجلد. */
@Composable
fun HistoryScreen(env: ScreenEnv, loc: Location.History) {
    val vm = env.vm
    val repo = env.state.repo(loc.repoId) ?: return
    val context = LocalContext.current
    data class Data(val commits: List<FileCommit>, val isDir: Boolean, val shallow: Boolean)
    val data by produceState<Data?>(null, loc, repo.branch, repo.lastFetchedAt) {
        value = withContext(Dispatchers.IO) {
            val git = vm.repos.get(repo.id) ?: return@withContext Data(emptyList(), false, false)
            val rev = loc.rev ?: repo.branch
            Data(git.fileHistory(rev, loc.path, 500), git.pathType(rev, loc.path) == PathType.DIR, git.isShallow)
        }
    }
    ScreenScaffold(
        title = stringResource(R.string.history) + ": " + baseName(loc.path),
        subtitle = joinParts(repo.name, loc.path),
        canGoBack = env.tab.canGoBack,
        onBack = { vm.back() },
        tabCount = env.tabCount,
        onShowTabs = env.showTabs,
        busy = data == null,
        details = listOf(stringResource(R.string.detail_repo) to repo.name, stringResource(R.string.detail_path) to loc.path),
    ) {
        val d = data ?: return@ScreenScaffold
        LazyColumn(contentPadding = PaddingValues(bottom = 48.dp)) {
            itemsIndexed(d.commits, key = { _, fc -> fc.commit.id }) { i, fc ->
                var menu by remember { mutableStateOf(false) }
                val previous = d.commits.getOrNull(i + 1)
                Box {
                    CommitRow(fc, commitCounts(env, repo.id, fc.commit, if (d.isDir) loc.path else fc.path)) {
                        if (d.isDir) vm.navigate(Location.Changes(repo.id, fc.commit.parents.firstOrNull(), fc.commit.id, fc.commit.shortMessage))
                        else menu = true
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.view_version)) }, onClick = {
                            menu = false
                            vm.navigate(Location.File(repo.id, fc.path, fc.commit.id))
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.compare_previous)) }, onClick = {
                            menu = false
                            val parent = fc.commit.parents.firstOrNull()
                            vm.navigate(
                                Location.Diff(
                                    repo.id, fc.path, fc.commit.id,
                                    baseRev = parent,
                                    basePath = previous?.path ?: fc.path,
                                    baseLabel = parent?.let { shortSha(it) },
                                ),
                            )
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.compare_current)) }, onClick = {
                            menu = false
                            vm.navigate(Location.Diff(repo.id, loc.path, loc.rev, baseRev = fc.commit.id, basePath = fc.path, baseLabel = shortSha(fc.commit.id) + " " + fc.commit.shortMessage.take(40)))
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.view_changes)) }, onClick = {
                            menu = false
                            vm.navigate(Location.Changes(repo.id, fc.commit.parents.firstOrNull(), fc.commit.id, fc.commit.shortMessage))
                        })
                    }
                }
                if (previous != null && previous.path != fc.path) {
                    Text(
                        context.getString(R.string.renamed_from, previous.path),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
                    )
                }
            }
            if (d.shallow) item { ShallowNote() }
        }
    }
}

/** (المضاف، المحذوف) في commit، يُحسب حين يظهر صفّه فقط؛ null ما دام يُحسب أو إن أُخفيت الأعداد. */
@Composable
private fun commitCounts(env: ScreenEnv, repoId: String, c: CommitInfo, path: String?): Pair<Int, Int>? {
    val on = env.state.settings.showLineCounts
    val counts by produceState<Pair<Int, Int>?>(null, repoId, c.id, path, on) {
        value = if (!on) null else withContext(Dispatchers.IO) { env.vm.repos.get(repoId)?.commitLineCounts(c, path) }
    }
    return if (on) counts else null
}

@Composable
private fun ShallowNote() {
    Text(
        stringResource(R.string.shallow_history_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(16.dp),
    )
}

/** سجلّ commits المستودع: الضغط على أي commit يعرض الملفات التي غيّرها. */
@Composable
fun LogScreen(env: ScreenEnv, loc: Location.Log) {
    val vm = env.vm
    val repo = env.state.repo(loc.repoId) ?: return
    data class Data(val commits: List<CommitInfo>, val shallow: Boolean)
    val data by produceState<Data?>(null, loc, repo.branch, repo.lastFetchedAt) {
        value = withContext(Dispatchers.IO) {
            val git = vm.repos.get(repo.id) ?: return@withContext Data(emptyList(), false)
            Data(git.log(loc.rev ?: repo.branch, 1000), git.isShallow)
        }
    }
    ScreenScaffold(
        title = stringResource(R.string.commits),
        subtitle = joinParts(repo.name, loc.rev?.let { shortSha(it) } ?: repo.branch),
        canGoBack = env.tab.canGoBack,
        onBack = { vm.back() },
        tabCount = env.tabCount,
        onShowTabs = env.showTabs,
        busy = data == null,
        details = listOf(stringResource(R.string.detail_repo) to repo.name),
    ) {
        val d = data ?: return@ScreenScaffold
        LazyColumn(contentPadding = PaddingValues(bottom = 48.dp)) {
            itemsIndexed(d.commits, key = { _, c -> c.id }) { _, c ->
                CommitRow(FileCommit(c, ""), commitCounts(env, repo.id, c, null)) {
                    vm.navigate(Location.Changes(repo.id, c.parents.firstOrNull(), c.id, c.shortMessage))
                }
            }
            if (d.shallow) item { ShallowNote() }
        }
    }
}

/** الملفات التي تغيّرت بين نسختين: قائمة أو شجرة، بأعداد السطور، وبتصفية تُحفظ في الإعدادات. */
@Composable
fun ChangesScreen(env: ScreenEnv, loc: Location.Changes) {
    val vm = env.vm
    val repo = env.state.repo(loc.repoId) ?: return
    val context = LocalContext.current
    val s = env.state.settings
    val changes by produceState<List<FileChange>?>(null, loc) {
        value = withContext(Dispatchers.IO) { vm.repos.get(repo.id)?.changedFiles(loc.fromRev, loc.toRev, withStats = true).orEmpty() }
    }
    val shown = remember(changes, s.fileFilter, s.customFilter) {
        changes?.filter { FileFilters.matches(s.fileFilter, s.customFilter, it.path) }
    }
    var collapsed by remember { mutableStateOf(emptySet<String>()) }
    val range = if (loc.fromRev == null) shortSha(loc.toRev) else "${shortSha(loc.fromRev)} → ${shortSha(loc.toRev)}"
    ScreenScaffold(
        title = loc.title ?: stringResource(R.string.view_changes),
        subtitle = joinParts(repo.name, range),
        canGoBack = env.tab.canGoBack,
        onBack = { vm.back() },
        tabCount = env.tabCount,
        onShowTabs = env.showTabs,
        busy = changes == null,
        details = commitDetails(
            vm, repo.id, loc.toRev,
            listOf(stringResource(R.string.detail_repo) to repo.name, stringResource(R.string.detail_compared) to (loc.fromRev?.let { shortSha(it) } ?: stringResource(R.string.commit_root))),
        ),
        actions = { FilesOptions(env, withViewToggle = true, withCounts = true) },
    ) {
        val all = changes ?: return@ScreenScaffold
        val list = shown.orEmpty()
        // كل ملفات هذا الـ commit، لا المتغيّر منها فقط، مع علامات ما تغيّر
        TextButton(
            onClick = { vm.navigate(Location.Dir(repo.id, "", loc.toRev, mark = true, base = loc.fromRev)) },
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Icon(Icons.Filled.Folder, null, Modifier.size(18.dp))
            Text("  " + stringResource(R.string.browse_commit_tree))
        }
        val sum = totals(list)
        Text(
            joinParts(
                stringResource(R.string.files_count, list.size),
                if (s.fileFilter != FileFilterMode.ALL) stringResource(R.string.filter_showing, list.size, all.size) else null,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        if (s.showLineCounts && sum != null) LineCounts(sum.first, sum.second, Modifier.padding(horizontal = 16.dp))
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(if (all.isEmpty()) R.string.no_changes else R.string.filter_none))
            }
            return@ScreenScaffold
        }
        fun target(c: FileChange) = Location.Diff(
            repo.id, c.path, loc.toRev,
            baseRev = loc.fromRev,
            basePath = c.oldPath ?: c.path,
            baseLabel = loc.fromRev?.let { shortSha(it) } ?: context.getString(R.string.commit_root),
            deleted = c.newPath == null,
        )
        LazyColumn(contentPadding = PaddingValues(bottom = 48.dp)) {
            if (!s.changesAsTree) {
                itemsIndexed(list, key = { _, c -> c.path + c.kind }) { _, c ->
                    ChangeItem(c, 0, showDir = true, counts = s.showLineCounts, target = target(c), vm = vm)
                }
            } else {
                items(changeRows(list, collapsed), key = { r -> if (r is ChangeRow.Folder) "d:" + r.path else "f:" + (r as ChangeRow.Leaf).change.path + r.change.kind }) { r ->
                    when (r) {
                        is ChangeRow.Folder -> ListItem(
                            headlineContent = { Text(baseName(r.path), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(stringResource(R.string.files_count, r.files), style = MaterialTheme.typography.bodySmall) },
                            leadingContent = {
                                Icon(
                                    if (r.collapsed) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Filled.KeyboardArrowDown,
                                    null,
                                )
                            },
                            trailingContent = if (s.showLineCounts) ({ LineCounts(r.added, r.removed) }) else null,
                            modifier = Modifier
                                .padding(start = (r.depth * 16).dp)
                                .clickable { collapsed = if (r.collapsed) collapsed - r.path else collapsed + r.path },
                        )
                        is ChangeRow.Leaf -> ChangeItem(r.change, r.depth, showDir = false, counts = s.showLineCounts, target = target(r.change), vm = vm)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangeItem(c: FileChange, depth: Int, showDir: Boolean, counts: Boolean, target: Location.Diff, vm: AppViewModel) {
    val context = LocalContext.current
    val (icon, color) = when (c.kind) {
        ChangeKind.ADDED, ChangeKind.COPIED -> Icons.Filled.AddCircleOutline to AddedColor
        ChangeKind.DELETED -> Icons.Filled.RemoveCircleOutline to RemovedColor
        ChangeKind.RENAMED -> Icons.Filled.DriveFileRenameOutline to ModifiedColor
        ChangeKind.MODIFIED -> Icons.Filled.Edit to ModifiedColor
    }
    ListItem(
        headlineContent = { Text(baseName(c.path), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            val dir = if (showDir) c.path.substringBeforeLast('/', "") else ""
            val extra = if (c.kind == ChangeKind.RENAMED) context.getString(R.string.renamed_from, c.oldPath) else dir
            if (extra.isNotEmpty()) Text(extra, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        },
        leadingContent = { Icon(icon, null, tint = color, modifier = Modifier.size(22.dp)) },
        trailingContent = if (counts) ({ LineCounts(c.added, c.removed) }) else null,
        modifier = Modifier
            .padding(start = (depth * 16).dp)
            .combinedClickable(
                onClick = { vm.navigate(target) },
                onLongClick = { vm.navigate(target, newTab = true, background = true) },
            ),
    )
}
