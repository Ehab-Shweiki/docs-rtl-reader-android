@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ehabshweiki.docsreader.OpKind
import io.github.ehabshweiki.docsreader.Operation
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.RepoEntry
import io.github.ehabshweiki.docsreader.core.RepoSort
import io.github.ehabshweiki.docsreader.core.RepoSorting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(env: ScreenEnv) {
    val vm = env.vm
    val ops by vm.operations.collectAsStateWithLifecycle()
    val comments by vm.comments.collectAsStateWithLifecycle()
    val remote by vm.remoteComments.collectAsStateWithLifecycle()
    var branchFor by remember { mutableStateOf<RepoEntry?>(null) }
    var deleteFor by remember { mutableStateOf<RepoEntry?>(null) }

    ScreenScaffold(
        title = stringResource(R.string.app_name),
        canGoBack = env.tab.canGoBack,
        onBack = { vm.back() },
        tabCount = env.tabCount,
        onShowTabs = env.showTabs,
        busy = ops.values.any { it.kind == OpKind.FETCH },
        actions = {
            // الفرز بلا معنى لمستودع واحد
            if (env.state.repos.size > 1) RepoSortButton(env.state.settings.repoSort, env.state.settings.repoSortAscending, vm::chooseRepoSort)
            if (env.state.repos.isNotEmpty()) {
                IconButton(onClick = { vm.fetchAll() }) { Icon(Icons.Filled.Refresh, stringResource(R.string.update_all)) }
            }
            // يظهر الزر ما دام هناك ما يُعرض: تعليقات المستخدم، أو نقاشات قُرئت من GitHub
            if (comments.isNotEmpty() || remote.values.any { it.isNotEmpty() }) {
                IconButton(onClick = { vm.navigate(Location.Comments) }) {
                    // الشارة تعدّ ما لم يُرسل بعد
                    val unsent = comments.count { !it.isSent }
                    BadgedBox(badge = { if (unsent > 0) Badge { Text(unsent.toString()) } }) {
                        Icon(Icons.AutoMirrored.Outlined.Comment, stringResource(R.string.comments))
                    }
                }
            }
            IconButton(onClick = { vm.navigate(Location.Settings) }) { Icon(Icons.Filled.Settings, stringResource(R.string.settings)) }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { vm.navigate(Location.AddRepo) },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text(stringResource(R.string.add_repo)) },
            )
        },
    ) {
        if (env.state.repos.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.no_repos), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            val settings = env.state.settings
            val sortedRepos = remember(env.state.repos, settings.repoSort, settings.repoSortAscending) {
                RepoSorting.sort(env.state.repos, settings.repoSort, settings.repoSortAscending)
            }
            LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(sortedRepos, key = { it.id }) { repo ->
                    RepoCard(
                        repo = repo,
                        op = ops[repo.id],
                        onOpen = { vm.navigate(Location.Dir(repo.id)) },
                        onOpenNewTab = { vm.navigate(Location.Dir(repo.id), newTab = true, background = true) },
                        onUpdate = { vm.fetch(repo.id) },
                        onCancel = { vm.cancelOperation(repo.id) },
                        onBranch = { branchFor = repo },
                        onLog = { vm.navigate(Location.Log(repo.id)) },
                        onDelete = { deleteFor = repo },
                        showCounts = env.state.settings.showLineCounts,
                        onShowUpdate = {
                            repo.lastUpdate?.let { u -> vm.navigate(Location.Changes(repo.id, u.fromRev, u.toRev, repo.name)) }
                        },
                    )
                }
            }
        }
    }

    branchFor?.let { repo ->
        BranchDialog(env, repo, onDismiss = { branchFor = null }) { b ->
            vm.switchBranch(repo.id, b)
            branchFor = null
        }
    }
    deleteFor?.let { repo ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text(repo.name) },
            text = {
                val n = comments.count { it.repoId == repo.id && !it.isSent }
                val question = stringResource(R.string.delete_repo_confirm, repo.name)
                val alsoComments = stringResource(R.string.delete_repo_comments, n)
                Text(if (n > 0) "$question $alsoComments" else question)
            },
            confirmButton = { TextButton(onClick = { vm.deleteRepo(repo.id); deleteFor = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { deleteFor = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** زر الفرز: قائمة بالترتيبات الثلاثة؛ اختيار القائم منها يعكس اتجاهه، والسهم يبيّن الاتجاه الحالي. */
@Composable
private fun RepoSortButton(sort: RepoSort, ascending: Boolean, onChoose: (RepoSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.AutoMirrored.Filled.Sort, stringResource(R.string.sort_repos)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf(
                RepoSort.ADDED to R.string.sort_added,
                RepoSort.OPENED to R.string.sort_opened,
                RepoSort.NAME to R.string.sort_name,
            ).forEach { (option, label) ->
                val chosen = option == sort
                DropdownMenuItem(
                    text = { Text(stringResource(label), fontWeight = if (chosen) FontWeight.SemiBold else null) },
                    trailingIcon = if (!chosen) null else ({
                        // السهم للأعلى: تصاعدي (الأقدم أو أول الأبجدية أولاً)، وللأسفل: تنازلي
                        Icon(
                            if (ascending) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                            stringResource(if (ascending) R.string.sort_ascending else R.string.sort_descending),
                            Modifier.size(18.dp),
                        )
                    }),
                    onClick = { open = false; onChoose(option) },
                )
            }
        }
    }
}

@Composable
private fun RepoCard(
    repo: RepoEntry,
    op: Operation?,
    onOpen: () -> Unit,
    onOpenNewTab: () -> Unit,
    onUpdate: () -> Unit,
    onCancel: () -> Unit,
    onBranch: () -> Unit,
    onLog: () -> Unit,
    onDelete: () -> Unit,
    onShowUpdate: () -> Unit,
    showCounts: Boolean,
) {
    val cloning = op?.kind == OpKind.CLONE
    var menu by remember { mutableStateOf(false) }
    ElevatedCard(Modifier.fillMaxWidth().clickable(enabled = !cloning, onClick = onOpen)) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(repo.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        repo.url.removePrefix("https://"),
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!cloning) {
                    IconButton(onClick = onUpdate, enabled = op == null) { Icon(Icons.Filled.Refresh, stringResource(R.string.update)) }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.open_in_new_tab)) }, onClick = { menu = false; onOpenNewTab() })
                            DropdownMenuItem(text = { Text(stringResource(R.string.commits)) }, leadingIcon = { Icon(Icons.Filled.History, null) }, onClick = { menu = false; onLog() })
                            DropdownMenuItem(text = { Text(stringResource(R.string.switch_branch)) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.CallSplit, null) }, onClick = { menu = false; onBranch() })
                            DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, leadingIcon = { Icon(Icons.Outlined.Delete, null) }, onClick = { menu = false; onDelete() })
                        }
                    }
                }
            }
            if (op != null) {
                Spacer(Modifier.size(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            op.progress.task.ifEmpty { stringResource(if (cloning) R.string.cloning else R.string.fetching) },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        val p = op.progress.percent
                        if (p != null) LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth())
                        else LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
                }
            } else {
                // FlowRow: حين يضيق السطر ينزل نص «آخر تحديث» إلى سطر تحته بدل أن يلتف حرفاً حرفاً،
                // والفرع الطويل يُقتطع بنقاط ولا يتمدد رأسياً
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    AssistChip(
                        onClick = onBranch,
                        label = { Text(repo.branch, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.CallSplit, null, Modifier.size(16.dp)) },
                    )
                    Text(
                        repo.lastFetchedAt?.let { stringResource(R.string.last_updated, relativeTime(it)) } ?: stringResource(R.string.never_updated),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                repo.lastUpdate?.takeIf { it.changedFiles > 0 && it.branch == repo.branch }?.let { u ->
                    // الأعداد تنزل تحت الجملة حين يضيق السطر
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onShowUpdate, contentPadding = PaddingValues(horizontal = 0.dp)) {
                            Icon(Icons.Outlined.NewReleases, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            // ما جاء في الخلفية ولم يُفتح المستودع بعده: بارز، ويقول إنه منذ آخر فتح
                            if (u.unseen) Text(stringResource(R.string.files_changed_unseen, u.changedFiles), fontWeight = FontWeight.Bold)
                            else Text(stringResource(R.string.files_changed, u.changedFiles))
                        }
                        if (showCounts) LineCounts(u.added, u.removed)
                    }
                }
            }
        }
    }
}

@Composable
fun BranchDialog(env: ScreenEnv, repo: RepoEntry, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val branches by produceState<List<String>?>(null, repo.id) {
        value = withContext(Dispatchers.IO) { env.vm.repos.get(repo.id)?.branches().orEmpty() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.switch_branch)) },
        text = {
            val list = branches
            if (list == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LazyColumn(Modifier.heightIn(max = 400.dp)) {
                items(list) { b ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = b == repo.branch, onClick = { onSelect(b) }).padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = b == repo.branch, onClick = { onSelect(b) })
                        Text(b, style = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
