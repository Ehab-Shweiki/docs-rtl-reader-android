@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.ehabshweiki.docsreader.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.FormatTextdirectionLToR
import androidx.compose.material.icons.filled.FormatTextdirectionRToL
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.AppState
import io.github.ehabshweiki.docsreader.core.FileCommit
import io.github.ehabshweiki.docsreader.core.FileKind
import io.github.ehabshweiki.docsreader.core.FileKinds
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.ReadMark
import io.github.ehabshweiki.docsreader.core.RepoEntry
import io.github.ehabshweiki.docsreader.core.TextDirection
import io.github.ehabshweiki.docsreader.web.ViewerRequests
import io.github.ehabshweiki.docsreader.web.ViewerSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ViewerScreen(env: ScreenEnv, loc: Location) {
    val vm = env.vm
    val repo = env.state.repo(loc.repoId) ?: return
    val context = LocalContext.current
    val path = when (loc) {
        is Location.File -> loc.path
        is Location.Diff -> loc.path
        else -> return
    }
    val rev = when (loc) {
        is Location.File -> loc.rev
        is Location.Diff -> loc.rev
        else -> null
    }
    val webView = remember(env.tab.id) { env.pool.get(env.tab.id) }
    val ui = webView.ui
    val isMarkdown = FileKinds.isMarkdown(path)
    val direction = ViewerRequests.direction(env.state, repo.id, path)
    var sinceRead by remember(loc) { mutableStateOf<ReadMark?>(null) }
    var picker by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var dirMenu by remember { mutableStateOf(false) }
    val labels = remember { ViewerRequests.labels(context) }

    // بناء طلب العرض (قراءة من Git خارج الخيط الرئيسي) ثم عرضه
    LaunchedEffect(loc, env.state.settings, direction, repo.branch, repo.lastFetchedAt) {
        val spec: ViewerSpec? = withContext(Dispatchers.IO) {
            val git = vm.repos.get(repo.id) ?: return@withContext null
            ViewerRequests.build(env.state, git, repo, loc, env.tab.current.scrollY, labels)
        }
        if (spec == null) {
            ui.loading = false
            ui.error = context.getString(R.string.label_missing)
            return@LaunchedEffect
        }
        webView.show(spec.key, spec.json)
        // «ما تغيّر منذ آخر قراءة» للملفات المعروضة بآخر نسخة من الفرع
        if (loc is Location.File && loc.rev == null && spec.blob != null && spec.kind != FileKind.BINARY) {
            val prev = env.state.readMarks[AppState.fileKey(repo.id, path)]
            if (prev != null && prev.blob != spec.blob) sinceRead = prev
            vm.markRead(repo.id, path, spec.commit, spec.blob)
        }
    }

    val subtitle = when (loc) {
        is Location.Diff -> stringResource(R.string.compare_with_label, loc.baseLabel ?: shortSha(loc.baseRev).ifEmpty { "∅" })
        else -> joinParts(repo.name, rev?.let { shortSha(it) } ?: repo.branch, path.substringBeforeLast('/', ""))
    }

    ScreenScaffold(
        title = baseName(path),
        subtitle = subtitle,
        canGoBack = env.tab.canGoBack,
        onBack = { vm.back() },
        tabCount = env.tabCount,
        onShowTabs = env.showTabs,
        busy = ui.loading,
        actions = {
            if (loc is Location.Diff) {
                IconButton(onClick = { webView.gotoChange(-1) }) { Icon(Icons.Filled.KeyboardArrowUp, stringResource(R.string.prev_change)) }
                IconButton(onClick = { webView.gotoChange(1) }) { Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.next_change)) }
            } else {
                IconButton(onClick = { vm.navigate(Location.History(repo.id, path, rev)) }) { Icon(Icons.Filled.History, stringResource(R.string.file_history)) }
                IconButton(onClick = { picker = true }) { Icon(Icons.AutoMirrored.Filled.CompareArrows, stringResource(R.string.compare_with)) }
            }
            if (isMarkdown && !(loc is Location.File && loc.asSource) && !(loc is Location.Diff && loc.asText)) {
                Box {
                    IconButton(onClick = { dirMenu = true }) {
                        Icon(
                            if (ui.dir == "ltr") Icons.Filled.FormatTextdirectionLToR else Icons.Filled.FormatTextdirectionRToL,
                            stringResource(R.string.direction),
                        )
                    }
                    DirectionMenu(dirMenu, direction, ui.dirSource == "frontmatter", onDismiss = { dirMenu = false }) {
                        vm.setDirection(repo.id, path, it)
                        dirMenu = false
                    }
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    when (loc) {
                        is Location.File -> if (isMarkdown) {
                            DropdownMenuItem(
                                text = { Text(stringResource(if (loc.asSource) R.string.view_rendered else R.string.view_source)) },
                                onClick = { menu = false; vm.replace(loc.copy(asSource = !loc.asSource)) },
                            )
                        }
                        is Location.Diff -> {
                            DropdownMenuItem(text = { Text(stringResource(R.string.compare_with)) }, onClick = { menu = false; picker = true })
                            if (isMarkdown) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(if (loc.asText) R.string.rendered else R.string.text_diff)) },
                                    onClick = { menu = false; vm.replace(loc.copy(asText = !loc.asText)) },
                                )
                                if (!loc.asText) {
                                    val word = env.state.settings.granularity == "word"
                                    DropdownMenuItem(
                                        text = { Text(stringResource(if (word) R.string.margin_bars_only else R.string.highlight_words)) },
                                        onClick = { menu = false; vm.updateSettings { it.copy(granularity = if (word) "block" else "word") } },
                                    )
                                }
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.view_version)) },
                                onClick = { menu = false; vm.navigate(Location.File(repo.id, path, loc.rev)) },
                            )
                            DropdownMenuItem(text = { Text(stringResource(R.string.file_history)) }, onClick = { menu = false; vm.navigate(Location.History(repo.id, path, loc.rev)) })
                        }
                        else -> Unit
                    }
                    DropdownMenuItem(text = { Text(stringResource(R.string.copy_path)) }, onClick = { menu = false; copyText(context, path) })
                    webUrl(repo, rev ?: repo.branch, path)?.let { url ->
                        DropdownMenuItem(text = { Text(stringResource(R.string.share_link)) }, onClick = { menu = false; share(context, url) })
                    }
                }
            }
        },
    ) {
        if (loc is Location.Diff) DiffInfoBar(ui.stats, ui.loading)
        sinceRead?.let { mark ->
            Surface(color = MaterialTheme.colorScheme.tertiaryContainer) {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.NewReleases, null, Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.changed_since_read, relativeTime(mark.at)),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    TextButton(onClick = {
                        sinceRead = null
                        vm.navigate(Location.Diff(repo.id, path, null, baseRev = mark.commit, baseLabel = context.getString(R.string.last_read)))
                    }) { Text(stringResource(R.string.show_changes)) }
                }
            }
        }
        ui.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
        key(env.tab.id) {
            AndroidView(
                factory = { webView.apply { detach() } },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    if (picker) {
        ComparePicker(env, repo, loc, path, rev) { picker = false }
    }
}

@Composable
private fun DirectionMenu(expanded: Boolean, current: TextDirection, fromFile: Boolean, onDismiss: () -> Unit, onSelect: (TextDirection) -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (fromFile) {
            DropdownMenuItem(text = { Text(stringResource(R.string.dir_from_file)) }, onClick = onDismiss, enabled = false)
        }
        for ((d, label) in listOf(TextDirection.AUTO to R.string.dir_auto, TextDirection.RTL to R.string.dir_rtl, TextDirection.LTR to R.string.dir_ltr)) {
            DropdownMenuItem(
                text = { Text(stringResource(label)) },
                leadingIcon = { RadioButton(selected = current == d, onClick = null) },
                onClick = { onSelect(d) },
                enabled = !fromFile,
            )
        }
    }
}

/** إحصاءات المقارنة: مضاف / معدّل / محذوف. */
@Composable
private fun DiffInfoBar(stats: io.github.ehabshweiki.docsreader.web.DiffStats?, loading: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            stats == null -> if (!loading) Text("—")
            stats.total == 0 -> Text(stringResource(R.string.no_changes), style = MaterialTheme.typography.labelLarge)
            else -> {
                StatChip("+${stats.added} ${stringResource(R.string.added)}", AddedColor)
                StatChip("~${stats.modified} ${stringResource(R.string.modified)}", ModifiedColor)
                StatChip("−${stats.removed} ${stringResource(R.string.removed)}", RemovedColor)
            }
        }
    }
    HorizontalDivider()
}

@Composable
private fun StatChip(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier
            .background(color.copy(alpha = 0.18f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** اختيار الجهة الأخرى للمقارنة: آخر قراءة، فرع آخر، أو أي commit من سجلّ الملف. */
@Composable
private fun ComparePicker(env: ScreenEnv, repo: RepoEntry, loc: Location, path: String, rev: String?, onDismiss: () -> Unit) {
    val vm = env.vm
    val context = LocalContext.current
    data class Options(val branches: List<String>, val history: List<FileCommit>)
    val options by produceState<Options?>(null, repo.id, path, rev) {
        value = withContext(Dispatchers.IO) {
            val git = vm.repos.get(repo.id) ?: return@withContext Options(emptyList(), emptyList())
            Options(git.branches().filter { it != repo.branch || rev != null }, git.fileHistory(rev ?: repo.branch, path, 200))
        }
    }
    val mark = env.state.readMarks[AppState.fileKey(repo.id, path)]

    fun choose(baseRev: String, basePath: String, label: String) {
        onDismiss()
        val target = Location.Diff(repo.id, path, rev, baseRev = baseRev, basePath = basePath, baseLabel = label)
        if (loc is Location.Diff) vm.replace(target.copy(asText = loc.asText)) else vm.navigate(target)
    }

    // ارتفاع ثابت منذ البداية: الورقة لا تعيد حساب موضعها حين يكبر محتواها بعد التحميل
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
      Column(Modifier.fillMaxHeight(0.85f)) {
        Text(stringResource(R.string.compare_with), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
        val o = options
        if (o == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
            return@Column
        }
        LazyColumn(Modifier.padding(bottom = 24.dp)) {
            if (mark != null) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.last_read)) },
                        supportingContent = { Text(joinParts(relativeTime(mark.at), shortSha(mark.commit))) },
                        modifier = Modifier.clickable { choose(mark.commit, path, context.getString(R.string.last_read)) },
                    )
                }
            }
            if (o.branches.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.branches)) }
                items(o.branches) { b ->
                    ListItem(headlineContent = { Text(b) }, modifier = Modifier.clickable { choose(b, path, b) })
                }
            }
            item { SectionHeader(stringResource(R.string.file_history)) }
            items(o.history) { fc ->
                CommitRow(fc) { choose(fc.commit.id, fc.path, shortSha(fc.commit.id) + " " + fc.commit.shortMessage.take(40)) }
            }
        }
      }
    }
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
fun CommitRow(fc: FileCommit, onClick: () -> Unit) {
    val c = fc.commit
    ListItem(
        headlineContent = { Text(c.shortMessage, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text(joinParts(c.authorName, relativeTime(c.time * 1000), c.shortId), style = MaterialTheme.typography.bodySmall)
            }
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

private fun copyText(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("path", text))
}

private fun share(context: Context, url: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
    context.startActivity(Intent.createChooser(send, null))
}

/** رابط الملف على المنصة (GitHub/GitLab/Gitea لها الصيغة نفسها تقريباً). */
fun webUrl(repo: RepoEntry, rev: String, path: String): String? {
    val r = repo.remote ?: return null
    val sep = if (r.host.contains("gitlab")) "/-/blob/" else "/blob/"
    return "https://${r.host}/${r.owner}/${r.name}$sep$rev/" + path.split('/').joinToString("/") { android.net.Uri.encode(it) }
}
