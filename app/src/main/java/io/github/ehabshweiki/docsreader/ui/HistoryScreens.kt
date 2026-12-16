@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package io.github.ehabshweiki.docsreader.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import io.github.ehabshweiki.docsreader.core.FileHistory
import io.github.ehabshweiki.docsreader.core.HistoryCounts
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.PathType
import io.github.ehabshweiki.docsreader.core.RepoEntry
import io.github.ehabshweiki.docsreader.core.changeFolders
import io.github.ehabshweiki.docsreader.core.changeRows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** سجلّ ملف (مع تتبّع إعادة التسمية) أو مجلد. */
@Composable
fun HistoryScreen(env: ScreenEnv, loc: Location.History) {
    val vm = env.vm
    val repo = env.state.repo(loc.repoId) ?: return
    data class Data(val commits: List<FileCommit>, val isDir: Boolean, val shallow: Boolean)
    val data by produceState<Data?>(null, loc, repo.branch, repo.lastFetchedAt) {
        value = withContext(Dispatchers.IO) {
            val git = vm.repos.get(repo.id) ?: return@withContext Data(emptyList(), false, false)
            val rev = loc.rev ?: repo.branch
            Data(git.fileHistory(rev, loc.path, 500), git.pathType(rev, loc.path) == PathType.DIR, git.isShallow)
        }
    }
    HistoryView(
        env, repo,
        title = stringResource(R.string.history) + ": " + baseName(loc.path),
        subtitle = joinParts(repo.name, loc.path),
        details = listOf(stringResource(R.string.detail_repo) to repo.name, stringResource(R.string.detail_path) to loc.path),
        commits = data?.commits,
        kind = if (data?.isDir == true) HistoryKind.DIR else HistoryKind.FILE,
        scope = loc.path,
        rev = loc.rev,
        shallow = data?.shallow == true,
    )
}

/** سجلّ commits المستودع: الضغط على أي commit يعرض الملفات التي غيّرها. */
@Composable
fun LogScreen(env: ScreenEnv, loc: Location.Log) {
    val vm = env.vm
    val repo = env.state.repo(loc.repoId) ?: return
    data class Data(val commits: List<FileCommit>, val shallow: Boolean)
    val data by produceState<Data?>(null, loc, repo.branch, repo.lastFetchedAt) {
        value = withContext(Dispatchers.IO) {
            val git = vm.repos.get(repo.id) ?: return@withContext Data(emptyList(), false)
            Data(git.log(loc.rev ?: repo.branch, 1000).map { FileCommit(it, "") }, git.isShallow)
        }
    }
    HistoryView(
        env, repo,
        title = stringResource(R.string.commits),
        subtitle = joinParts(repo.name, loc.rev?.let { shortSha(it) } ?: repo.branch),
        details = listOf(stringResource(R.string.detail_repo) to repo.name),
        commits = data?.commits,
        kind = HistoryKind.REPO,
        scope = "",
        rev = loc.rev,
        shallow = data?.shallow == true,
    )
}

private enum class HistoryKind { REPO, DIR, FILE }

/**
 * قائمة commits مشتركة بين سجلّ المستودع وسجلّ المجلد والملف:
 * - لمسة على commit تفتح تغييراته، ولمسة مطوّلة تفتح قائمته. وفي سجلّ ملف (P4.39) تفتح اللمسة الملف مقارنةً
 *   بين نسخته في ذلك الـ commit والمرجع، وهو النسخة الحالية (أول السجلّ، مظلَّلة) ما لم يُختر غيره.
 * - «مقارنة مع commit آخر» تنتظر لمسة على الآخر من القائمة نفسها، ثم تفتح كل ما بينهما؛ وفي سجلّ ملف
 *   الملف وحده بين النسختين.
 * - تحت كل commit أعداد السطور: لكل commit وحده، وتراكمية بين هذا الـ commit والمرجع (الأحدث ما لم يُختر
 *   غيره)، ومعها رقم الـ commit على الفرع. ما يظهر منها يضبطه زر الخيارات.
 */
@Composable
private fun HistoryView(
    env: ScreenEnv,
    repo: RepoEntry,
    title: String,
    subtitle: String?,
    details: List<Pair<String, String>>,
    commits: List<FileCommit>?,
    kind: HistoryKind,
    scope: String,
    rev: String?,
    shallow: Boolean,
) {
    val vm = env.vm
    val s = env.state.settings
    val context = LocalContext.current
    var pick by remember { mutableStateOf<FileCommit?>(null) }
    var reference by remember { mutableStateOf<FileCommit?>(null) }
    var menuOf by remember { mutableStateOf<String?>(null) }
    var options by remember { mutableStateOf(false) }
    // وصف مقارنة الـ commit بأبيه، كرأس شاشة تغييراته، من قائمته دون فتحها (P4.38)
    var describe by remember { mutableStateOf<FileCommit?>(null) }
    val branchRev = rev ?: repo.branch
    // الأرقام تُحسب مرة لكل فرع؛ وفي استنساخ سطحي يبدأ العدّ من حدّه فلا تُعرض
    val numbers by produceState(emptyMap<String, Int>(), repo.id, branchRev, repo.lastFetchedAt, s.showCommitNumbers, shallow) {
        value = if (!s.showCommitNumbers || shallow) emptyMap() else withContext(Dispatchers.IO) {
            vm.repos.get(repo.id)?.commitNumbers(branchRev).orEmpty()
        }
    }
    BackHandler(enabled = pick != null) { pick = null }

    ScreenScaffold(
        title = title,
        subtitle = subtitle,
        canGoBack = env.tab.canGoBack,
        onBack = { vm.back() },
        tabCount = env.tabCount,
        onShowTabs = env.showTabs,
        busy = commits == null,
        details = details,
        actions = {
            Box {
                IconButton(onClick = { options = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.history_options)) }
                DropdownMenu(expanded = options, onDismissRequest = { options = false }) {
                    for ((mode, label) in HISTORY_COUNTS) {
                        DropdownMenuItem(
                            text = { Text(stringResource(label)) },
                            leadingIcon = { if (s.historyCounts == mode) Icon(Icons.Filled.Check, null) },
                            onClick = { options = false; vm.updateSettings { it.copy(historyCounts = mode) } },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.show_line_counts)) },
                        leadingIcon = { if (s.showLineCounts) Icon(Icons.Filled.Check, null) },
                        onClick = { options = false; vm.updateSettings { it.copy(showLineCounts = !it.showLineCounts) } },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.history_numbers)) },
                        leadingIcon = { if (s.showCommitNumbers) Icon(Icons.Filled.Check, null) },
                        onClick = { options = false; vm.updateSettings { it.copy(showCommitNumbers = !it.showCommitNumbers) } },
                    )
                    if (reference != null) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.history_reset_reference)) }, onClick = { options = false; reference = null })
                    }
                    // سجلّ الملف أو المجلد أو المستودع نفسه على موقعه (P4.28، P4.33)
                    vm.site(repo)?.let { site ->
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.open_on_site, site.name)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) },
                            onClick = { options = false; vm.openOnWeb(repo, env.tab.current.location) },
                        )
                    }
                    SettingsMenuItem { options = false }
                }
            }
        },
    ) {
        val list = commits ?: return@ScreenScaffold
        pick?.let { first ->
            Surface(color = MaterialTheme.colorScheme.tertiaryContainer) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(if (kind == HistoryKind.FILE) R.string.history_pick_file_banner else R.string.history_pick_banner, first.commit.shortId),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                    )
                    TextButton(onClick = { pick = null }) { Text(stringResource(R.string.cancel)) }
                }
            }
        }
        // يفتح كل ما بين الـ commit الأول المختار والآخر، والأقدم منهما أصل المقارنة
        fun finishPick(other: FileCommit) {
            val first = pick ?: return
            pick = null
            if (first.commit.id == other.commit.id) return
            val a = list.indexOfFirst { it.commit.id == first.commit.id }
            val b = list.indexOfFirst { it.commit.id == other.commit.id }
            // في سجلّ ملف: الملف وحده بين النسختين، كلٌّ بمساره فيها (P4.39)
            if (kind == HistoryKind.FILE) {
                vm.navigate(FileHistory.between(repo.id, first, other, list))
                return
            }
            val (older, newer) = if (a > b) first to other else other to first
            vm.navigate(Location.Changes(repo.id, older.commit.id, newer.commit.id, context.getString(R.string.compare_commits_title)))
        }
        fun changesOf(fc: FileCommit) = vm.navigate(Location.Changes(repo.id, fc.commit.parents.firstOrNull(), fc.commit.id, fc.commit.shortMessage))
        val refIndex = reference?.let { r -> list.indexOfFirst { it.commit.id == r.commit.id } }?.takeIf { it >= 0 } ?: 0
        val ownOn = s.showLineCounts && s.historyCounts != HistoryCounts.CUMULATIVE
        val cumulativeOn = s.showLineCounts && s.historyCounts != HistoryCounts.COMMIT
        LazyColumn(state = rememberEntryList(env), contentPadding = PaddingValues(bottom = 48.dp)) {
            itemsIndexed(list, key = { _, fc -> fc.commit.id }) { i, fc ->
                val previous = list.getOrNull(i + 1)
                val ref = list.getOrNull(refIndex)
                val path = when (kind) { HistoryKind.FILE -> fc.path; HistoryKind.DIR -> scope; HistoryKind.REPO -> null }
                val own = commitCounts(env, repo.id, fc.commit, path, ownOn)
                // التراكمي بين هذا الـ commit والمرجع: الأقدم منهما أصل والأحدث وجهة
                val older = if (ref == null || i >= refIndex) fc else ref
                val newer = if (ref == null || i >= refIndex) ref ?: fc else fc
                val cumulative = rangeCounts(env, repo.id, older.commit.id, newer.commit.id, if (kind == HistoryKind.FILE) newer.path else path, cumulativeOn && i != refIndex)
                Box {
                    CommitRow(
                        fc, own, cumulative,
                        // في سجلّ ملف المرجع ظاهر دائماً: «الحالية» أول السجلّ، أو ما اختير مرجعاً
                        tag = when {
                            i != refIndex -> null
                            kind == HistoryKind.FILE && reference == null -> stringResource(R.string.history_current_tag)
                            reference != null -> stringResource(R.string.history_reference_tag)
                            else -> null
                        },
                        number = numbers[fc.commit.id],
                        selected = pick?.commit?.id == fc.commit.id,
                        onLongClick = { menuOf = fc.commit.id },
                    ) {
                        when {
                            pick != null -> finishPick(fc)
                            kind == HistoryKind.FILE -> FileHistory.tap(repo.id, scope, rev, list, i, refIndex)?.let(vm::navigate)
                            else -> changesOf(fc)
                        }
                    }
                    DropdownMenu(expanded = menuOf == fc.commit.id, onDismissRequest = { menuOf = null }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(if (kind == HistoryKind.FILE) R.string.history_compare_file_with else R.string.history_compare_with)) },
                            onClick = { menuOf = null; pick = fc },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.history_use_reference)) },
                            onClick = { menuOf = null; reference = fc.takeIf { i != 0 } },
                        )
                        DropdownMenuItem(text = { Text(stringResource(R.string.view_changes)) }, onClick = { menuOf = null; changesOf(fc) })
                        DropdownMenuItem(text = { Text(stringResource(R.string.compare_details)) }, onClick = { menuOf = null; describe = fc })
                        DropdownMenuItem(text = { Text(stringResource(R.string.browse_commit_tree)) }, onClick = {
                            menuOf = null
                            vm.navigate(Location.Dir(repo.id, "", fc.commit.id, mark = true, base = fc.commit.parents.firstOrNull()))
                        })
                        if (kind == HistoryKind.FILE) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.view_version)) }, onClick = {
                                menuOf = null
                                vm.navigate(FileHistory.version(repo.id, fc))
                            })
                            DropdownMenuItem(text = { Text(stringResource(R.string.compare_previous)) }, onClick = {
                                menuOf = null
                                vm.navigate(FileHistory.withPrevious(repo.id, fc, previous))
                            })
                            if (i != 0) DropdownMenuItem(text = { Text(stringResource(R.string.compare_current)) }, onClick = {
                                menuOf = null
                                vm.navigate(FileHistory.withCurrent(repo.id, scope, rev, fc))
                            })
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.copy_commit_id)) }, onClick = { menuOf = null; copyText(context, fc.commit.id) })
                        vm.site(repo)?.let { site ->
                            DropdownMenuItem(text = { Text(stringResource(R.string.open_on_site, site.name)) }, onClick = {
                                menuOf = null
                                vm.openOnWeb(repo, Location.Changes(repo.id, null, fc.commit.id))
                            })
                        }
                    }
                }
                if (kind == HistoryKind.FILE && previous != null && previous.path != fc.path) {
                    Text(
                        context.getString(R.string.renamed_from, previous.path),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
                    )
                }
            }
            if (shallow) item { ShallowNote() }
        }
        val pathLabel = stringResource(R.string.detail_path)
        val comparedLabel = stringResource(R.string.detail_compared)
        val rootLabel = stringResource(R.string.commit_root)
        describe?.let { fc ->
            val parent = fc.commit.parents.firstOrNull()
            val where = if (kind == HistoryKind.FILE) fc.path else scope
            val rest = listOfNotNull(
                where.takeIf { kind != HistoryKind.REPO && it.isNotEmpty() }?.let { pathLabel to it },
                if (parent == null) comparedLabel to rootLabel else null,
            )
            TitleDetails(
                title = fc.commit.shortMessage,
                subtitle = stringResource(R.string.compare_details),
                details = commitDetails(vm, repo.id, fc.commit.id, repo.name, rest, compareRev = parent, branch = repo.branch),
                onDismiss = { describe = null },
            )
        }
    }
}

/** (المضاف، المحذوف) في commit، يُحسب حين يظهر صفّه فقط؛ null ما دام يُحسب أو إن أُخفيت الأعداد. */
@Composable
private fun commitCounts(env: ScreenEnv, repoId: String, c: CommitInfo, path: String?, enabled: Boolean): Pair<Int, Int>? {
    val counts by produceState<Pair<Int, Int>?>(null, repoId, c.id, path, enabled) {
        value = if (!enabled) null else withContext(Dispatchers.IO) { env.vm.repos.get(repoId)?.commitLineCounts(c, path) }
    }
    return if (enabled) counts else null
}

/** السطور المضافة والمحذوفة تراكمياً بين نسختين (الأقدم أصل)، بالطريقة نفسها. */
@Composable
private fun rangeCounts(env: ScreenEnv, repoId: String, older: String, newer: String, path: String?, enabled: Boolean): Pair<Int, Int>? {
    val counts by produceState<Pair<Int, Int>?>(null, repoId, older, newer, path, enabled) {
        value = if (!enabled || older == newer) null else withContext(Dispatchers.IO) { env.vm.repos.get(repoId)?.lineCountsBetween(older, newer, path) }
    }
    return if (enabled) counts else null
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
    // كم commit بين الطرفين (لا يظهر إن لم يكن بينهما شيء)
    val between by produceState<Int?>(null, loc) {
        value = loc.fromRev?.let { from -> withContext(Dispatchers.IO) { vm.repos.get(repo.id)?.commitsBetween(from, loc.toRev) } }
    }
    val range = if (loc.fromRev == null) shortSha(loc.toRev) else "${shortSha(loc.fromRev)} → ${shortSha(loc.toRev)}"
    ScreenScaffold(
        title = loc.title ?: stringResource(R.string.view_changes),
        subtitle = joinParts(repo.name, range, between?.takeIf { it > 0 }?.let { stringResource(R.string.commits_between_short, it) }),
        canGoBack = env.tab.canGoBack,
        onBack = { vm.back() },
        tabCount = env.tabCount,
        onShowTabs = env.showTabs,
        busy = changes == null,
        details = commitDetails(
            vm, repo.id, loc.toRev, repo.name,
            (if (loc.fromRev == null) listOf(stringResource(R.string.detail_compared) to stringResource(R.string.commit_root)) else emptyList()),
            compareRev = loc.fromRev,
            branch = repo.branch,
        ),
        actions = {
            // الـ commit أو المقارنة على GitHub (P4.28)
            vm.site(repo)?.let { site ->
                IconButton(onClick = { vm.openOnWeb(repo, loc) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.open_on_site, site.name)) }
            }
            FilesOptions(
                env, withCounts = true,
                onExpandAll = { collapsed = emptySet() },
                onCollapseAll = { collapsed = changeFolders(changes.orEmpty()) },
            )
            SettingsOnlyMenu()
        },
    ) {
        val all = changes ?: return@ScreenScaffold
        val list = shown.orEmpty()
        // كل ملفات هذا الـ commit، لا المتغيّر منها فقط، مع علامات ما تغيّر
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { vm.navigate(Location.Dir(repo.id, "", loc.toRev, mark = true, base = loc.fromRev)) }) {
                Icon(Icons.Filled.Folder, null, Modifier.size(18.dp))
                Text("  " + stringResource(R.string.browse_commit_tree))
            }
            Spacer(Modifier.weight(1f))
            ListOrTree(s.changesAsTree) { t -> vm.updateSettings { it.copy(changesAsTree = t) } }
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
        LazyColumn(state = rememberEntryList(env), contentPadding = PaddingValues(bottom = 48.dp)) {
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

/** ملف متغيّر في قائمة التغييرات: اللمسة تفتح مقارنته، والضغط المطوّل قائمته (تبويب جديد، نسخته، مساره). */
@Composable
private fun ChangeItem(c: FileChange, depth: Int, showDir: Boolean, counts: Boolean, target: Location.Diff, vm: AppViewModel) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val (icon, color) = when (c.kind) {
        ChangeKind.ADDED, ChangeKind.COPIED -> Icons.Filled.AddCircleOutline to AddedColor
        ChangeKind.DELETED -> Icons.Filled.RemoveCircleOutline to RemovedColor
        ChangeKind.RENAMED -> Icons.Filled.DriveFileRenameOutline to ModifiedColor
        ChangeKind.MODIFIED -> Icons.Filled.Edit to ModifiedColor
    }
    Box {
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
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    menu = true
                },
            ),
    )
    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
        DropdownMenuItem(text = { Text(stringResource(R.string.open_in_new_tab)) }, onClick = { menu = false; vm.navigate(target, newTab = true, background = true) })
        if (!target.deleted) {
            DropdownMenuItem(text = { Text(stringResource(R.string.view_version)) }, onClick = { menu = false; vm.navigate(Location.File(target.repoId, target.path, target.rev)) })
        }
        DropdownMenuItem(text = { Text(stringResource(R.string.copy_path)) }, onClick = { menu = false; vm.copyPath(target.repoId, c.path) })
    }
    }
}
