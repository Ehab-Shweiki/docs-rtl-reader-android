@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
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
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(env: ScreenEnv) {
    val vm = env.vm
    val ops by vm.operations.collectAsStateWithLifecycle()
    val prefill by vm.addRepoPrefill.collectAsStateWithLifecycle()
    val comments by vm.comments.collectAsStateWithLifecycle()
    val remote by vm.remoteComments.collectAsStateWithLifecycle()
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var branchFor by remember { mutableStateOf<RepoEntry?>(null) }
    var deleteFor by remember { mutableStateOf<RepoEntry?>(null) }
    LaunchedEffect(prefill) { if (prefill != null) showAdd = true }

    ScreenScaffold(
        title = stringResource(R.string.app_name),
        canGoBack = env.tab.canGoBack,
        onBack = { vm.back() },
        tabCount = env.tabCount,
        onShowTabs = env.showTabs,
        busy = ops.values.any { it.kind == OpKind.FETCH },
        actions = {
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
                onClick = { showAdd = true },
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
            LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(env.state.repos, key = { it.id }) { repo ->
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
                        onShowUpdate = {
                            repo.lastUpdate?.let { u -> vm.navigate(Location.Changes(repo.id, u.fromRev, u.toRev, repo.name)) }
                        },
                    )
                }
            }
        }
    }

    if (showAdd) {
        AddRepoDialog(
            initialUrl = prefill.orEmpty(),
            onDismiss = { showAdd = false; vm.addRepoPrefill.value = null },
            onClone = { url, branch, shallow ->
                showAdd = false
                vm.addRepoPrefill.value = null
                vm.addRepo(url, branch, shallow)
            },
        )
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = onBranch,
                        label = { Text(repo.branch, maxLines = 1) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.CallSplit, null, Modifier.size(16.dp)) },
                    )
                    Text(
                        repo.lastFetchedAt?.let { stringResource(R.string.last_updated, relativeTime(it)) } ?: stringResource(R.string.never_updated),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                repo.lastUpdate?.takeIf { it.changedFiles > 0 && it.branch == repo.branch }?.let { u ->
                    TextButton(onClick = onShowUpdate, contentPadding = PaddingValues(horizontal = 0.dp)) {
                        Icon(Icons.Outlined.NewReleases, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.files_changed, u.changedFiles))
                    }
                }
            }
        }
    }
}

@Composable
private fun AddRepoDialog(initialUrl: String, onDismiss: () -> Unit, onClone: (String, String?, Boolean) -> Unit) {
    var url by rememberSaveable { mutableStateOf(initialUrl) }
    var branch by rememberSaveable { mutableStateOf("") }
    var shallow by rememberSaveable { mutableStateOf(false) }
    val ltr = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_repo)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.repo_url)) },
                    placeholder = { Text(stringResource(R.string.repo_url_hint), style = ltr) },
                    singleLine = true,
                    textStyle = ltr,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = branch,
                    onValueChange = { branch = it },
                    label = { Text(stringResource(R.string.branch_optional)) },
                    singleLine = true,
                    textStyle = ltr,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { shallow = !shallow },
                ) {
                    Checkbox(checked = shallow, onCheckedChange = { shallow = it })
                    Text(stringResource(R.string.shallow_clone), style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onClone(url, branch.ifBlank { null }, shallow) }, enabled = url.isNotBlank()) {
                Text(stringResource(R.string.clone))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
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
