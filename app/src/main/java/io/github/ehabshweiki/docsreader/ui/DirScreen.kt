@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ehabshweiki.docsreader.OpKind
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.ChangeKind
import io.github.ehabshweiki.docsreader.core.EntryKind
import io.github.ehabshweiki.docsreader.core.FileChange
import io.github.ehabshweiki.docsreader.core.FileFilterMode
import io.github.ehabshweiki.docsreader.core.FileFilters
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.PathFound
import io.github.ehabshweiki.docsreader.core.PathParts
import io.github.ehabshweiki.docsreader.core.PathSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** صف في قائمة مجلد: ما فيه، وعلامة تغييره إن كانت الشجرة معلَّمة. ما حُذف يُعرض شبحاً (ghost) في مجلده. */
internal data class DirRow(
    val name: String,
    val path: String,
    val kind: EntryKind,
    val change: ChangeKind? = null,
    val ghost: Boolean = false,
    /** للمجلد: عدد الملفات المتغيرة تحته. */
    val files: Int = 0,
    val added: Int? = null,
    val removed: Int? = null,
    /** الاسم السابق لملف أُعيدت تسميته: بدايته في المقارنة. */
    val oldPath: String? = null,
)

private class DirData(val rows: List<DirRow>, val tip: String?, val totals: Pair<Int, Int>?, val changedFiles: Int)

/** ما يُبحث فيه تحت المسار المفتوح: أسماء ملفات النسخة، وما حُذف في المقارنة، وتغييراتها لتلوين النتائج. */
private class SearchIndex(val files: List<String>, val deleted: List<String>, val changes: List<FileChange>)

/** نتائج البحث صفوفاً كصفوف الشجرة (بعلاماتها وأعدادها)، و[total] عدد المطابقات كلها. */
internal class SearchResult(val rows: List<DirRow>, val total: Int)

@Composable
fun DirScreen(env: ScreenEnv, loc: Location.Dir) {
    val vm = env.vm
    val repo = env.state.repo(loc.repoId) ?: return
    val ops by vm.operations.collectAsStateWithLifecycle()
    val op = ops[repo.id]
    val rev = loc.rev ?: repo.branch
    val s = env.state.settings
    var branchDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val data by produceState<DirData?>(null, loc, repo.branch, repo.lastFetchedAt, s.fileFilter, s.customFilter) {
        value = withContext(Dispatchers.IO) {
            val git = vm.repos.get(repo.id) ?: return@withContext DirData(emptyList(), null, null, 0)
            val tip = git.resolveCommit(rev)?.name
            val listing = git.listDir(rev, loc.path) ?: emptyList()
            val filtering = s.fileFilter != FileFilterMode.ALL
            val matches = { p: String -> FileFilters.matches(s.fileFilter, s.customFilter, p) }
            // مجلد بلا ملف يطابق التصفية لا يظهر: تُحسب المجلدات التي فيها مطابق من أسماء كل الملفات
            val matchDirs: Set<String>? = if (!filtering) null else git.allFiles(rev).filter(matches).flatMapTo(HashSet()) { f ->
                val parts = f.split('/')
                (1 until parts.size).map { parts.take(it).joinToString("/") }
            }
            val changes = if (loc.mark) git.changedFiles(loc.base, rev, withStats = true).filter { matches(it.path) } else emptyList()
            val byPath = changes.associateBy { it.path }
            val prefix = if (loc.path.isEmpty()) "" else loc.path + "/"
            fun under(dir: String) = changes.filter { it.path.startsWith("$dir/") }

            val rows = ArrayList<DirRow>()
            for (e in listing) {
                when (e.kind) {
                    EntryKind.DIR -> {
                        if (matchDirs != null && e.path !in matchDirs) continue
                        val inside = under(e.path)
                        val t = totals(inside)
                        rows += DirRow(e.name, e.path, e.kind, files = inside.size, added = t?.first, removed = t?.second)
                    }
                    EntryKind.FILE, EntryKind.SYMLINK -> {
                        if (filtering && !matches(e.path)) continue
                        rows += DirRow(e.name, e.path, e.kind, change = byPath[e.path]?.kind, added = byPath[e.path]?.added, removed = byPath[e.path]?.removed, oldPath = byPath[e.path]?.oldPath)
                    }
                    EntryKind.SUBMODULE -> if (!filtering) rows += DirRow(e.name, e.path, e.kind)
                }
            }
            // المحذوفات في هذا المجلد (ملفات) أو تحته (مجلد كله حُذف)
            val known = rows.mapTo(HashSet()) { it.path }
            for (d in changes.filter { it.kind == ChangeKind.DELETED && it.path.startsWith(prefix) }) {
                val rel = d.path.removePrefix(prefix)
                if ('/' !in rel) {
                    if (d.path !in known) rows += DirRow(rel, d.path, EntryKind.FILE, ChangeKind.DELETED, ghost = true, added = d.added, removed = d.removed)
                } else {
                    val dir = prefix + rel.substringBefore('/')
                    if (known.add(dir)) {
                        val inside = under(dir)
                        val t = totals(inside)
                        rows += DirRow(rel.substringBefore('/'), dir, EntryKind.DIR, ChangeKind.DELETED, ghost = true, files = inside.size, added = t?.first, removed = t?.second)
                    }
                }
            }
            val sorted = rows.sortedWith(compareBy<DirRow> { it.kind != EntryKind.DIR }.thenBy { it.name.lowercase() })
            DirData(sorted, tip, totals(changes), changes.size)
        }
    }

    // البحث بالاسم: يُغلق عند الانتقال إلى موضع آخر (مجلد من نتيجة مثلاً)
    var searching by remember(loc) { mutableStateOf(false) }
    var query by rememberSaveable(loc) { mutableStateOf("") }
    BackHandler(enabled = searching) { searching = false }

    val index by produceState<SearchIndex?>(null, searching, loc, repo.branch, repo.lastFetchedAt, s.fileFilter, s.customFilter) {
        if (!searching) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            val git = vm.repos.get(repo.id) ?: return@withContext SearchIndex(emptyList(), emptyList(), emptyList())
            val matches = { p: String -> FileFilters.matches(s.fileFilter, s.customFilter, p) }
            val changes = if (loc.mark) git.changedFiles(loc.base, rev, withStats = true).filter { matches(it.path) } else emptyList()
            SearchIndex(
                git.allFiles(rev).filter(matches),
                changes.filter { it.kind == ChangeKind.DELETED }.map { it.path },
                changes,
            )
        }
    }
    val result by produceState<SearchResult?>(null, index, query) {
        val ix = index
        if (ix == null || query.isBlank()) {
            value = null
            return@produceState
        }
        delay(150) // ينتظر انقطاع الكتابة قبل أن يبحث
        value = withContext(Dispatchers.Default) {
            val found = PathSearch.find(ix.files, ix.deleted, loc.path, query)
            SearchResult(searchRows(found, ix), found.total)
        }
    }

    val tipLabel = data?.tip?.let { shortSha(it) }
    ScreenScaffold(
        title = if (loc.path.isEmpty()) repo.name else baseName(loc.path),
        subtitle = when {
            loc.rev == null -> joinParts(repo.name, repo.branch, tipLabel?.let { "@$it" })
            else -> joinParts(repo.name, "@" + shortSha(data?.tip ?: loc.rev))
        },
        canGoBack = env.tab.canGoBack,
        onBack = { vm.back() },
        tabCount = env.tabCount,
        onShowTabs = env.showTabs,
        busy = op?.kind == OpKind.FETCH || data == null,
        details = commitDetails(
            vm, repo.id, data?.tip,
            listOf(stringResource(R.string.detail_repo) to repo.name, stringResource(R.string.detail_path) to loc.path.ifEmpty { "/" }) +
                (if (loc.mark && loc.base == null) listOf(stringResource(R.string.detail_compared) to stringResource(R.string.commit_root)) else emptyList()),
            compareRev = if (loc.mark) loc.base else null,
            branch = repo.branch,
        ),
        actions = {
            IconButton(onClick = { searching = true }) { Icon(Icons.Filled.Search, stringResource(R.string.search_names)) }
            IconButton(onClick = { vm.fetch(repo.id) }, enabled = op == null) { Icon(Icons.Filled.Refresh, stringResource(R.string.update)) }
            IconButton(onClick = {
                vm.navigate(if (loc.path.isEmpty()) Location.Log(repo.id, loc.rev) else Location.History(repo.id, loc.path, loc.rev))
            }) { Icon(Icons.Filled.History, stringResource(R.string.history)) }
            if (loc.rev == null) {
                IconButton(onClick = { branchDialog = true }) { Icon(Icons.AutoMirrored.Filled.CallSplit, stringResource(R.string.switch_branch)) }
            }
            FilesOptions(env, withViewToggle = false, withCounts = loc.mark)
        },
    ) {
        Breadcrumbs(repo.name, loc.path, onOpen = { path -> vm.navigate(loc.copy(path = path)) }, onCopy = vm::copyToClipboard)
        HorizontalDivider()
        if (loc.path.isEmpty() && loc.rev == null && !searching) {
            repo.lastUpdate?.takeIf { it.changedFiles > 0 && it.branch == repo.branch }?.let { u ->
                TextButton(
                    onClick = { vm.navigate(Location.Changes(repo.id, u.fromRev, u.toRev, repo.name)) },
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    Icon(Icons.Outlined.NewReleases, null, Modifier.size(18.dp))
                    Text("  " + joinParts(stringResource(R.string.files_changed, u.changedFiles), relativeTime(u.at)))
                    if (s.showLineCounts) LineCounts(u.added, u.removed, Modifier.padding(start = 8.dp))
                }
            }
        }
        val d = data
        if (loc.mark && d != null) {
            // ماذا تعني العلامات، ومقارنةً بماذا
            Text(
                joinParts(
                    stringResource(R.string.marked_against, loc.base?.let { shortSha(it) } ?: stringResource(R.string.commit_root)),
                    stringResource(R.string.files_count, d.changedFiles),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            if (s.showLineCounts) d.totals?.let { LineCounts(it.first, it.second, Modifier.padding(horizontal = 16.dp)) }
        }
        val rootLabel = stringResource(R.string.commit_root)
        val openRow: (DirRow, Boolean) -> Unit = { e, newTab ->
            rowTarget(repo.id, loc, e, rootLabel)?.let { vm.navigate(it, newTab = newTab, background = newTab) }
        }
        val prefix = if (loc.path.isEmpty()) "" else loc.path + "/"
        when {
            searching -> DirSearchPane(
                scope = loc.path.ifEmpty { repo.name },
                query = query,
                onQuery = { query = it },
                onClose = { searching = false },
                loading = index == null || (query.isNotBlank() && result == null),
                result = result,
                filterOn = s.fileFilter != FileFilterMode.ALL,
                onOpenFirst = { result?.rows?.firstOrNull()?.let { openRow(it, false) } },
            ) { e ->
                // أين يقع داخل المسار المفتوح: مجلده، إن لم يكن في المجلد المفتوح نفسه
                val parent = e.path.removePrefix(prefix).substringBeforeLast('/', "").ifEmpty { null }
                DirRowItem(e, loc.mark, s.showLineCounts, parent, openRow)
            }
            d == null -> Unit
            d.rows.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(if (s.fileFilter != FileFilterMode.ALL) R.string.filter_none else R.string.empty_dir))
            }
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 48.dp)) {
                items(d.rows, key = { (if (it.ghost) "g:" else "") + it.path }) { e ->
                    DirRowItem(e, loc.mark, s.showLineCounts, null, openRow)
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

/** الموضع الذي يفتحه صف: يتبع القواعد نفسها في الشجرة وفي نتائج البحث. */
private fun rowTarget(repoId: String, loc: Location.Dir, e: DirRow, rootLabel: String): Location? {
    val baseLabel = loc.base?.let { shortSha(it) } ?: rootLabel
    return when {
        e.ghost && e.kind == EntryKind.DIR -> Location.Dir(repoId, e.path, loc.base)
        e.ghost -> Location.Diff(repoId, e.path, loc.rev, baseRev = loc.base, basePath = e.path, baseLabel = baseLabel, deleted = true)
        e.kind == EntryKind.DIR -> loc.copy(path = e.path)
        // في شجرة commit: الملف الذي تغيّر يُفتح مقارنةً مباشرة بما قبله؛ وبلا مقارنة من «عرض هذه النسخة»
        (e.kind == EntryKind.FILE || e.kind == EntryKind.SYMLINK) && loc.mark && e.change != null ->
            Location.Diff(repoId, e.path, loc.rev, baseRev = loc.base, basePath = e.oldPath ?: e.path, baseLabel = baseLabel)
        e.kind == EntryKind.FILE || e.kind == EntryKind.SYMLINK -> Location.File(repoId, e.path, loc.rev)
        else -> null
    }
}

/** صف في الشجرة أو في نتائج البحث. [parent]: مجلده داخل المسار المفتوح، يُعرض في النتائج وحدها. */
@Composable
internal fun DirRowItem(e: DirRow, mark: Boolean, showCounts: Boolean, parent: String?, open: (DirRow, newTab: Boolean) -> Unit) {
    val color = when (e.change) {
        ChangeKind.ADDED, ChangeKind.COPIED -> AddedColor
        ChangeKind.DELETED -> RemovedColor
        ChangeKind.MODIFIED, ChangeKind.RENAMED -> ModifiedColor
        null -> if (e.kind == EntryKind.DIR && e.files > 0) ModifiedColor else null
    }
    val status: (@Composable () -> Unit)? = when {
        e.kind == EntryKind.SUBMODULE -> ({ Text(stringResource(R.string.submodule)) })
        e.kind == EntryKind.DIR && e.files > 0 -> ({ Text(stringResource(R.string.dir_changed_files, e.files), style = MaterialTheme.typography.bodySmall) })
        e.change != null -> ({
            Text(
                stringResource(when (e.change) {
                    ChangeKind.ADDED, ChangeKind.COPIED -> R.string.added
                    ChangeKind.DELETED -> R.string.removed
                    else -> R.string.modified
                }),
                style = MaterialTheme.typography.bodySmall,
                color = color ?: Color.Unspecified,
            )
        })
        else -> null
    }
    ListItem(
        headlineContent = {
            Text(
                e.name,
                fontWeight = if (e.name.startsWith("README", ignoreCase = true)) FontWeight.SemiBold else null,
                textDecoration = if (e.ghost) TextDecoration.LineThrough else null,
                color = if (e.ghost) RemovedColor else Color.Unspecified,
            )
        },
        supportingContent = if (parent == null && status == null) null else ({
            Column {
                if (parent != null) {
                    Text(
                        parent,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                status?.invoke()
            }
        }),
        leadingContent = {
            Icon(
                entryIcon(e.name, e.kind),
                null,
                tint = color ?: if (e.kind == EntryKind.DIR) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = if (mark && showCounts && (e.added != null)) ({ LineCounts(e.added, e.removed) }) else null,
        modifier = Modifier.combinedClickable(
            enabled = e.kind != EntryKind.SUBMODULE,
            onClick = { open(e, false) },
            onLongClick = { open(e, true) },
        ),
    )
}

/** يحوّل نتائج البحث إلى صفوف كصفوف الشجرة، بعلامات التغيير وأعداده إن كانت المقارنة معلَّمة. */
private fun searchRows(found: PathFound, ix: SearchIndex): List<DirRow> {
    val byPath = ix.changes.associateBy { it.path }
    return found.hits.map { h ->
        if (h.isDir) {
            val inside = ix.changes.filter { it.path.startsWith(h.path + "/") }
            val t = totals(inside)
            DirRow(h.name, h.path, EntryKind.DIR, if (h.deleted) ChangeKind.DELETED else null, ghost = h.deleted, files = inside.size, added = t?.first, removed = t?.second)
        } else {
            val c = byPath[h.path]
            DirRow(h.name, h.path, EntryKind.FILE, c?.kind, ghost = h.deleted, added = c?.added, removed = c?.removed, oldPath = c?.oldPath)
        }
    }
}

/**
 * مسار المجلد كأزرار: الضغط على أي جزء يفتحه، والضغط المطوّل ينسخ المسار حتى ذلك الجزء ([PathParts.copyText]).
 * [onCopy] يستلم النص ليضعه في الحافظة؛ الشريط لا يلمس خدمات النظام بنفسه.
 */
@Composable
fun Breadcrumbs(root: String, path: String, onOpen: (String) -> Unit, onCopy: (String) -> Unit) {
    val parts = PathParts.split(path)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(), reverseScrolling = false).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Crumb(root, current = parts.isEmpty(), onClick = { onOpen("") }, onLongClick = { onCopy(PathParts.copyText(root, path, -1)) })
        parts.forEachIndexed { i, part ->
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, // ينقلب تلقائياً في الواجهة العربية
                null,
                Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Crumb(
                part,
                current = i == parts.lastIndex,
                onClick = { onOpen(parts.take(i + 1).joinToString("/")) },
                onLongClick = { onCopy(PathParts.copyText(root, path, i)) },
            )
        }
    }
}

/**
 * جزء من شريط المسار. الجزء الأخير (المفتوح الآن) لا ينتقل عند لمسه لكنه ينسخ عند الضغط المطوّل،
 * ولذلك لا يُعطَّل كما يُعطَّل الزر العادي (فالمعطَّل لا يستقبل أي ضغط).
 */
@Composable
private fun Crumb(text: String, current: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(
        Modifier
            .heightIn(min = 40.dp)
            .clip(MaterialTheme.shapes.small)
            .combinedClickable(
                role = Role.Button,
                onClick = { if (!current) onClick() },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            maxLines = 1,
            style = MaterialTheme.typography.labelLarge,
            color = if (current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
            fontWeight = if (current) FontWeight.SemiBold else null,
        )
    }
}
