@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ehabshweiki.docsreader.OpKind
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.EntryKind
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.TreeEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DirScreen(env: ScreenEnv, loc: Location.Dir) {
    val vm = env.vm
    val repo = env.state.repo(loc.repoId) ?: return
    val ops by vm.operations.collectAsStateWithLifecycle()
    val op = ops[repo.id]
    val rev = loc.rev ?: repo.branch
    var branchDialog by remember { mutableStateOf(false) }

    val entries by produceState<List<TreeEntry>?>(null, loc, repo.branch, repo.lastFetchedAt) {
        value = withContext(Dispatchers.IO) { vm.repos.get(repo.id)?.listDir(rev, loc.path) ?: emptyList() }
    }

    ScreenScaffold(
        title = if (loc.path.isEmpty()) repo.name else baseName(loc.path),
        subtitle = if (loc.rev != null) joinParts(repo.name, "@" + shortSha(loc.rev)) else joinParts(repo.name, repo.branch),
        canGoBack = env.tab.canGoBack,
        onBack = { vm.back() },
        tabCount = env.tabCount,
        onShowTabs = env.showTabs,
        busy = op?.kind == OpKind.FETCH || entries == null,
        actions = {
            IconButton(onClick = { vm.fetch(repo.id) }, enabled = op == null) { Icon(Icons.Filled.Refresh, stringResource(R.string.update)) }
            IconButton(onClick = {
                vm.navigate(if (loc.path.isEmpty()) Location.Log(repo.id, loc.rev) else Location.History(repo.id, loc.path, loc.rev))
            }) { Icon(Icons.Filled.History, stringResource(R.string.history)) }
            if (loc.rev == null) {
                IconButton(onClick = { branchDialog = true }) { Icon(Icons.AutoMirrored.Filled.CallSplit, stringResource(R.string.switch_branch)) }
            }
        },
    ) {
        Breadcrumbs(repo.name, loc.path) { path -> vm.navigate(loc.copy(path = path)) }
        HorizontalDivider()
        if (loc.path.isEmpty() && loc.rev == null) {
            repo.lastUpdate?.takeIf { it.changedFiles > 0 && it.branch == repo.branch }?.let { u ->
                TextButton(
                    onClick = { vm.navigate(Location.Changes(repo.id, u.fromRev, u.toRev, repo.name)) },
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    Icon(Icons.Outlined.NewReleases, null, Modifier.size(18.dp))
                    Text("  " + joinParts(stringResource(R.string.files_changed, u.changedFiles), relativeTime(u.at)))
                }
            }
        }
        val list = entries
        when {
            list == null -> Unit
            list.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.empty_dir)) }
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 48.dp)) {
                items(list, key = { it.path }) { e ->
                    val target: Location? = when (e.kind) {
                        EntryKind.DIR -> Location.Dir(repo.id, e.path, loc.rev)
                        EntryKind.FILE, EntryKind.SYMLINK -> Location.File(repo.id, e.path, loc.rev)
                        EntryKind.SUBMODULE -> null
                    }
                    ListItem(
                        headlineContent = {
                            Text(e.name, fontWeight = if (e.name.startsWith("README", ignoreCase = true)) FontWeight.SemiBold else null)
                        },
                        supportingContent = if (e.kind == EntryKind.SUBMODULE) ({ Text(stringResource(R.string.submodule)) }) else null,
                        leadingContent = {
                            Icon(
                                entryIcon(e.name, e.kind),
                                null,
                                tint = if (e.kind == EntryKind.DIR) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        modifier = Modifier.combinedClickable(
                            enabled = target != null,
                            onClick = { target?.let { vm.navigate(it) } },
                            onLongClick = { target?.let { vm.navigate(it, newTab = true, background = true) } },
                        ),
                    )
                }
            }
        }
    }
    if (branchDialog) {
        BranchDialog(env, repo, onDismiss = { branchDialog = false }) { b ->
            vm.switchBranch(repo.id, b)
            branchDialog = false
        }
    }
}

/** مسار المجلد كأزرار: الضغط على أي جزء يفتحه. */
@Composable
fun Breadcrumbs(root: String, path: String, onOpen: (String) -> Unit) {
    val parts = if (path.isEmpty()) emptyList() else path.split('/')
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(), reverseScrolling = false).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = { onOpen("") }) { Text(root, maxLines = 1) }
        parts.forEachIndexed { i, part ->
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, // ينقلب تلقائياً في الواجهة العربية
                null,
                Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { onOpen(parts.take(i + 1).joinToString("/")) }, enabled = i < parts.lastIndex) {
                Text(part, maxLines = 1)
            }
        }
    }
}
