package io.github.ehabshweiki.docsreader.desktop

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ehabshweiki.docsreader.core.ChangeKind
import io.github.ehabshweiki.docsreader.core.FileChange
import io.github.ehabshweiki.docsreader.core.GitHubItem
import io.github.ehabshweiki.docsreader.core.ItemState
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.normalizeRepoUrl
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/** زر الحساب في الشريط العلوي: «الدخول إلى GitHub»، أو اسم الحساب بعد الدخول. */
@Composable
fun AccountButton(model: DesktopModel, onOpen: () -> Unit) {
    val a = model.github.account
    TextButton(onClick = onOpen) {
        Icon(Icons.Filled.AccountCircle, null, Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(a?.let { "@" + it.login } ?: "الدخول إلى GitHub", maxLines = 1)
    }
}

/**
 * نافذة الحساب. قبل الدخول: الدخول بتطبيق GitHub برمز قصير يُكتب على GitHub في المتصفح (لا كلمة مرور
 * ولا رمز يُنسخ باليد)، أو برمز وصول شخصي. بعده: المستودعات التي يصل إليها الحساب، تُستنسخ بنقرة،
 * وصفحة GitHub لاختيارها، والخروج.
 */
@Composable
fun AccountDialog(model: DesktopModel, onClose: () -> Unit) {
    val gh = model.github
    var job by remember { mutableStateOf<Job?>(null) }
    val close = {
        job?.cancel()
        gh.cancelSignIn()
        onClose()
    }
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(onClick = close) { Text("إغلاق") } },
        title = { Text(if (gh.account == null) "الدخول إلى GitHub" else "حساب GitHub") },
        text = { AccountContent(model, job, onJob = { job = it }, onClose = onClose) },
    )
}

/** ما في نافذة الحساب، بحسب حال الدخول. [job] الدخول الجاري، يُلغى بـ «إلغاء» أو بإغلاق النافذة. */
@Composable
fun AccountContent(model: DesktopModel, job: Job?, onJob: (Job) -> Unit, onClose: () -> Unit) {
    val gh = model.github
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("") }
    val account = gh.account
    LaunchedEffect(account?.login) { if (account != null && gh.reachable == null) gh.loadReachable() }
    Column(Modifier.width(560.dp).heightIn(max = 560.dp)) {
        if (account == null) {
            when (val s = gh.signIn) {
                is DesktopGitHub.SignIn.Device -> DeviceCodeBox(s, model, onCancel = { job?.cancel(); gh.cancelSignIn() })
                DesktopGitHub.SignIn.Checking -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("يُسأل GitHub…", Modifier.padding(top = 8.dp))
                }
                else -> {
                    (s as? DesktopGitHub.SignIn.Failed)?.let { Text(it.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp)) }
                    if (gh.canUseApp) {
                        Text("يعرض التطبيق رمزاً قصيراً يُكتب على GitHub في المتصفح، ثم الموافقة. لا كلمة مرور ولا رمز يُنسخ باليد، والرمز يُحفظ مشفَّراً بحساب ويندوز.", style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = { onJob(scope.launch { gh.signInWithGitHub() }) }, modifier = Modifier.padding(vertical = 8.dp)) { Text("الدخول بحساب GitHub") }
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    }
                    Text("أو برمز وصول شخصي (Personal access token):", style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = token,
                            onValueChange = { token = it },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            placeholder = { Text("github_pat_… أو ghp_…") },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = { onJob(scope.launch { gh.signInWithToken(token); token = "" }) }, enabled = token.isNotBlank()) { Text("دخول") }
                    }
                }
            }
        } else {
            Text(listOfNotNull(ltr("@" + account.login), account.name?.let(::ltr)).joinToString(" · "), style = MaterialTheme.typography.titleMedium)
            Text(
                if (account.viaApp) "بتطبيق GitHub: الرمز يتجدد وحده، ومحفوظ مشفَّراً بحساب ويندوز." else "برمز وصول شخصي، محفوظ مشفَّراً بحساب ويندوز.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("المستودعات التي يصل إليها التطبيق", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = { scope.launch { gh.loadReachable() } }, enabled = !gh.reachableLoading) { Icon(Icons.Filled.Refresh, "تحديث القائمة") }
                if (account.viaApp) gh.chooseReposUrl?.let { url -> TextButton(onClick = { model.browse(url) }) { Text("اختيارها على GitHub ↗") } }
            }
            if (gh.reachableLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
            gh.reachableError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            val added = model.state.repos.map { normalizeRepoUrl(it.url).lowercase() }.toSet()
            val all = gh.reachable?.repos.orEmpty()
            if (gh.reachable != null && all.isEmpty()) Text("لا مستودعات بعد: تُختار على GitHub.", style = MaterialTheme.typography.bodySmall)
            // تصفية القائمة بالاسم أو الوصف حين تطول (P5.8)، كما في أندرويد
            if (all.size > 5) {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    singleLine = true,
                    placeholder = { Text("تصفية بالاسم أو الوصف") },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                )
            }
            val q = filter.trim()
            val repos = if (q.isEmpty()) all else all.filter { it.fullName.contains(q, ignoreCase = true) || it.description?.contains(q, ignoreCase = true) == true }
            if (q.isNotEmpty() && repos.isEmpty()) Text("لا مستودع يطابق «$q».", style = MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                items(repos, key = { it.fullName }) { r ->
                    val isAdded = normalizeRepoUrl(r.cloneUrl).lowercase() in added
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.fullName + if (r.private) "  🔒" else "", style = MaterialTheme.typography.bodyMedium.copy(textDirection = directionOf(r.fullName)))
                            r.description?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall.copy(textDirection = directionOf(it)), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        TextButton(onClick = { scope.launch { model.add(r.cloneUrl) }; onClose() }, enabled = !isAdded && model.progress == null) {
                            Text(if (isAdded) "مضاف" else "استنساخ")
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            TextButton(onClick = { scope.launch { gh.signOut() } }) { Text("الخروج من GitHub", color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun DeviceCodeBox(s: DesktopGitHub.SignIn.Device, model: DesktopModel, onCancel: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text("اكتب هذا الرمز على GitHub ثم وافق:", style = MaterialTheme.typography.bodyMedium)
        SelectionContainer {
            Text(s.userCode, fontFamily = FontFamily.Monospace, fontSize = 32.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                copy(s.userCode)
                model.browse(s.uri)
            }) { Text("نسخ الرمز وفتح GitHub") }
            TextButton(onClick = onCancel) { Text("إلغاء") }
        }
        Text(s.uri, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
        Text("بانتظار الموافقة على GitHub…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
    }
}

/** نص لاتيني (اسم، فرع) معزول باتجاهه في سطر عربي: «@ana» لا تصير «ana@». */
fun ltr(text: String): String = "\u2066$text\u2069"

/** «ملف واحد»، «ملفان»، «3 ملفات»، «11 ملفاً». */
fun fileCount(n: Int): String = when {
    n == 1 -> "ملف واحد"
    n == 2 -> "ملفان"
    n % 100 in 3..10 -> "$n ملفات"
    else -> "$n ملفاً"
}

/** «512 بايت»، «3.4 ك.ب»، «12.0 م.ب»، «1.2 غ.ب». */
fun humanSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes بايت"
    val units = listOf("ك.ب", "م.ب", "غ.ب", "ت.ب")
    var v = bytes / 1024.0
    var i = 0
    while (v >= 1024 && i < units.size - 1) { v /= 1024; i++ }
    return String.format(java.util.Locale.ROOT, "%.1f %s", v, units[i])
}

fun copy(text: String) {
    runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) }
}

/** فوق الشريط الجانبي: ملفات المستودع أو تعليقاته، ولمستودع على GitHub الـ Issues والـ Pull Requests وصفحته في المتصفح. */
@Composable
fun PaneChips(model: DesktopModel) {
    val entry = model.selected ?: return
    val gh = model.github
    val onGitHub = gh.onGitHub(entry)
    val scope = rememberCoroutineScope()
    val pane = gh.paneFor(entry)
    // ما لم يُرسل من تعليقات المستودع يُعدّ على شارته
    val unsent = model.comments.all.count { it.repoId == entry.id && !it.isSent }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(selected = pane == DesktopGitHub.Pane.FILES || pane == DesktopGitHub.Pane.UPDATE, onClick = { gh.pane = DesktopGitHub.Pane.FILES }, label = { Text("الملفات") })
        if (onGitHub) {
            FilterChip(selected = pane == DesktopGitHub.Pane.ISSUES, onClick = { gh.pane = DesktopGitHub.Pane.ISSUES; scope.launch { gh.loadList() } }, label = { Text("Issues") })
            FilterChip(selected = pane == DesktopGitHub.Pane.PULLS || pane == DesktopGitHub.Pane.CHANGES, onClick = { gh.pane = DesktopGitHub.Pane.PULLS; scope.launch { gh.loadList() } }, label = { Text("PRs") })
        }
        // سجلّ المستودع، وملفات commit منه (P5.7)
        FilterChip(
            selected = pane == DesktopGitHub.Pane.LOG || pane == DesktopGitHub.Pane.COMMIT,
            onClick = { scope.launch { model.commits.openLog() } },
            label = { Text("السجلّ") },
        )
        FilterChip(
            selected = pane == DesktopGitHub.Pane.COMMENTS,
            onClick = { gh.pane = DesktopGitHub.Pane.COMMENTS },
            label = { Text(if (unsent > 0) "التعليقات ($unsent)" else "التعليقات") },
        )
        if (onGitHub) IconButton(onClick = { gh.repoUrl(entry)?.let(model::browse) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "المستودع على GitHub") }
    }
}

/** قائمة الـ Issues أو الـ Pull Requests للمستودع المختار: المفتوح أو المغلق، والبحث فيها. */
@Composable
fun ItemsPane(model: DesktopModel, modifier: Modifier) {
    val gh = model.github
    val scope = rememberCoroutineScope()
    val key = gh.currentKey() ?: return
    LaunchedEffect(key) { gh.loadList() }
    val view = gh.lists[key]
    var typed by remember(key.repoId, key.pulls) { mutableStateOf(gh.words) }
    val ctrl = ctrlPressed()
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = !gh.closed, onClick = { gh.closed = false }, label = { Text("المفتوح") })
            FilterChip(selected = gh.closed, onClick = { gh.closed = true }, label = { Text("المغلق") })
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { scope.launch { gh.loadList(force = true) } }, enabled = view?.loading != true) { Icon(Icons.Filled.Refresh, "تحديث") }
            IconButton(onClick = { gh.listUrl()?.let(model::browse) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "فتح على GitHub") }
        }
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            singleLine = true,
            placeholder = { Text(if (key.pulls) "بحث في الـ Pull Requests" else "بحث في الـ Issues") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = { if (typed.isNotEmpty()) IconButton(onClick = { typed = ""; gh.words = "" }) { Icon(Icons.Filled.Close, "مسح") } },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter)) { gh.words = typed.trim(); true } else false
            },
        )
        if (view?.loading == true) LinearProgressIndicator(Modifier.fillMaxWidth())
        val list = view?.items.orEmpty()
        val shown = (model.location as? Location.Issue)?.takeIf { it.repoId == key.repoId }?.number
        when {
            view?.error != null && list.isEmpty() -> Message(view.error) { scope.launch { gh.loadList(force = true) } }
            view != null && !view.loading && list.isEmpty() -> Message(
                when {
                    key.words.isNotEmpty() -> "لا شيء يطابق هذا البحث."
                    key.pulls -> if (key.closed) "لا Pull Requests مغلقة." else "لا Pull Requests مفتوحة."
                    else -> if (key.closed) "لا Issues مغلقة." else "لا Issues مفتوحة."
                },
            )
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(list, key = { it.number }) { item ->
                    ContextMenuArea(items = {
                        listOf(
                            ContextMenuItem("فتح") { gh.openItem(item.number) },
                            ContextMenuItem("فتح في تبويب جديد") { gh.openItem(item.number, newTab = true) },
                            ContextMenuItem("فتح على GitHub") { model.browse(item.url) },
                            ContextMenuItem("نسخ الرابط") { copy(item.url) },
                        )
                    }) {
                        ItemRow(item, selected = item.number == shown) { gh.openItem(item.number, newTab = ctrl()) }
                    }
                    HorizontalDivider()
                }
                if (view?.error != null) item { Message(view.error) { scope.launch { gh.loadList(more = true) } } }
                else if (view?.more == true) item {
                    TextButton(onClick = { scope.launch { gh.loadList(more = true) } }, enabled = !view.loading, modifier = Modifier.fillMaxWidth()) { Text("عرض المزيد") }
                }
            }
        }
    }
}

@Composable
private fun Message(text: String, onRetry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onRetry != null) TextButton(onClick = onRetry) { Text("إعادة المحاولة") }
    }
}

/** لون حالة الـ Issue أو الـ Pull Request، كما يلوّنها GitHub. */
fun stateColor(item: GitHubItem): Color = when {
    item.state == ItemState.MERGED -> Color(0xFF8250DF)
    item.state == ItemState.CLOSED -> if (item.pull) Color(0xFFCF222E) else Color(0xFF8250DF)
    item.draft -> Color(0xFF6E7781)
    else -> Color(0xFF1A7F37)
}

@Composable
fun StateBadge(item: GitHubItem) {
    Surface(color = stateColor(item), contentColor = Color.White, shape = RoundedCornerShape(10.dp)) {
        Text(DesktopGitHub.stateWord(item), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
    }
}

@Composable
private fun ItemRow(item: GitHubItem, selected: Boolean, onOpen: () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background)
            .clickable(onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StateBadge(item)
            Text("#${item.number} · " + ltr("@" + item.author), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium.copy(textDirection = directionOf(item.title)))
        val parts = listOfNotNull(
            "حُدّث " + DesktopGitHub.time(item.updatedAt),
            item.comments.takeIf { it > 0 }?.let { "💬 $it" },
            if (item.pull && item.head != null && item.base != null) ltr("${item.head} → ${item.base}") else null,
        )
        Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (item.labels.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                item.labels.forEach { l ->
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(8.dp)) {
                        Text(l, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                    }
                }
            }
        }
    }
}

/** ملفات Pull Request المتغيرة في الشريط الجانبي: نقرة تفتح الملف مقارنةً بما كان عند نقطة التفرّع. */
@Composable
fun PullFilesPane(model: DesktopModel, modifier: Modifier) {
    val gh = model.github
    val p = gh.pullFiles ?: return
    val ctrl = ctrlPressed()
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { gh.pane = DesktopGitHub.Pane.PULLS }) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "قائمة الـ Pull Requests") }
            Column(Modifier.weight(1f)) {
                val title = "#${p.item.number} ${p.item.title}"
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall.copy(textDirection = directionOf(title)))
                val branches = if (p.item.head != null && p.item.base != null) " · " + ltr("${p.item.head} → ${p.item.base}") else ""
                Text(fileCount(p.files.size) + branches, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val shown = (model.location as? Location.Diff)?.takeIf { it.rev == p.to }?.path
        ChangedFilesList(p.files, shown, onCopy = { model.copyPath(p.repoId, it) }, onNewTab = { f -> gh.openPullFile(f, newTab = true) }) { f -> gh.openPullFile(f, newTab = ctrl()) }
    }
}

/**
 * ملفات تغيّرت بين نسختين: علامة نوع التغيير، والمسار، وأعداد السطور؛ نقرة تفتح الملف مقارنةً، والنقر الأيمن
 * قائمة فيها فتحه في تبويب جديد ([onNewTab]) ونسخ مساره.
 */
@Composable
fun ChangedFilesList(files: List<FileChange>, shown: String?, onCopy: (String) -> Unit, onNewTab: ((FileChange) -> Unit)? = null, onOpen: (FileChange) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(files, key = { it.path }) { f ->
            ContextMenuArea(items = {
                buildList {
                    add(ContextMenuItem("فتح") { onOpen(f) })
                    onNewTab?.let { add(ContextMenuItem("فتح في تبويب جديد") { it(f) }) }
                    add(ContextMenuItem("نسخ المسار") { onCopy(f.path) })
                }
            }) {
            Row(
                Modifier.fillMaxWidth()
                    .background(if (f.path == shown) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background)
                    .clickable { onOpen(f) }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val (mark, color) = when (f.kind) {
                    ChangeKind.ADDED, ChangeKind.COPIED -> "+" to Color(0xFF1A7F37)
                    ChangeKind.DELETED -> "−" to Color(0xFFCF222E)
                    ChangeKind.RENAMED -> "→" to Color(0xFF0969DA)
                    ChangeKind.MODIFIED -> "~" to Color(0xFF0969DA)
                }
                Text(mark, color = color, fontWeight = FontWeight.Bold, modifier = Modifier.width(16.dp))
                // المسار بجانب علامته (يمين اللوحة) ولو كان لاتينياً، والأعداد في طرفها الآخر
                Text(f.path, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Right, style = MaterialTheme.typography.bodyMedium.copy(textDirection = directionOf(f.path)))
                if (f.added != null || f.removed != null) {
                    Text("+${f.added ?: 0} −${f.removed ?: 0}", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            }
        }
    }
}

/** ما تغيّر في آخر تحديث للمستودع، في الشريط الجانبي: نقرة تفتح الملف مقارنةً بما كان قبل التحديث. */
@Composable
fun UpdateFilesPane(model: DesktopModel, modifier: Modifier) {
    val u = model.updateFiles ?: return
    val ctrl = ctrlPressed()
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { model.github.pane = DesktopGitHub.Pane.FILES }) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "الملفات") }
            Column(Modifier.weight(1f)) {
                Text("ما تغيّر في آخر تحديث", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                val range = ltr("${u.from?.take(7) ?: "…"} → ${u.to.take(7)}")
                Text(
                    fileCount(u.files.size) + " · " + ltr(formatTime(u.record.at / 1000)) + " · " + range,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val shown = (model.location as? Location.Diff)?.takeIf { it.rev == u.to && it.repoId == u.repoId }?.path
        ChangedFilesList(u.files, shown, onCopy = { model.copyPath(u.repoId, it) }, onNewTab = { f -> model.openUpdateFile(f, newTab = true) }) { f -> model.openUpdateFile(f, newTab = ctrl()) }
    }
}

/**
 * ما فوق العارض لصفحة Issue أو Pull Request: الرجوع والتقدّم، والعنوان وحاله، وقراءتها من جديد، والرد،
 * وفتحها على GitHub، وللـ Pull Request ملفاته المتغيرة.
 */
@Composable
fun IssueBar(model: DesktopModel, loc: Location.Issue, replying: Boolean, onReply: () -> Unit) {
    val gh = model.github
    val scope = rememberCoroutineScope()
    val view = gh.view(loc)
    val item = view?.item
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = model::back, enabled = model.tab?.canGoBack == true) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع (Alt+←)") }
        IconButton(onClick = model::forward, enabled = model.tab?.canGoForward == true) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "تقدّم (Alt+→)") }
        if (item != null) StateBadge(item)
        val title = item?.let { "#${it.number} ${it.title}" } ?: "#${loc.number}"
        Text(
            title,
            Modifier.weight(1f).padding(horizontal = 8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // بجانب حاله ولو كان العنوان لاتينياً
            textAlign = TextAlign.Right,
            style = MaterialTheme.typography.titleSmall.copy(textDirection = directionOf(title)),
        )
        if (item?.pull == true) {
            TextButton(onClick = { scope.launch { gh.openPullFiles(item) } }, enabled = model.progress == null) {
                Icon(Icons.AutoMirrored.Filled.CompareArrows, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(item.changedFiles?.let { "الملفات المتغيرة ($it)" } ?: "الملفات المتغيرة", maxLines = 1, softWrap = false)
            }
        }
        TextButton(onClick = onReply, enabled = item != null && !replying) {
            Icon(Icons.Outlined.AddComment, null, Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("رد", maxLines = 1)
        }
        IconButton(onClick = { scope.launch { gh.loadItem(loc.repoId, loc.number, force = true) } }, enabled = view?.loading != true) { Icon(Icons.Filled.Refresh, "قراءتها من جديد") }
        IconButton(onClick = { gh.webUrl(loc)?.let(model::browse) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "فتح على GitHub") }
    }
    if (view == null || view.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    view?.error?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    HorizontalDivider()
}

/** الرد في محادثة Issue أو Pull Request: يُكتب بجانب الصفحة ويُرسل بالحساب. */
@Composable
fun ReplyPane(model: DesktopModel, loc: Location.Issue, onOpenAccount: () -> Unit, onClose: () -> Unit, modifier: Modifier) {
    val gh = model.github
    val scope = rememberCoroutineScope()
    var body by remember(loc) { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    Column(modifier.padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("رد على #${loc.number}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            IconButton(onClick = onClose, enabled = !sending) { Icon(Icons.Filled.Close, "إغلاق") }
        }
        if (gh.account == null) {
            Text("كتابة الرد تحتاج تسجيل الدخول إلى GitHub.", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onOpenAccount, modifier = Modifier.padding(top = 8.dp)) { Text("الدخول إلى GitHub") }
            return@Column
        }
        OutlinedTextField(
            value = body,
            onValueChange = { body = it },
            minLines = 6,
            placeholder = { Text("نص الرد (Markdown)") },
            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = directionOf(body)),
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onClose, enabled = !sending) { Text("إلغاء") }
            Button(
                onClick = {
                    sending = true
                    scope.launch {
                        val ok = gh.reply(loc.repoId, loc.number, body)
                        sending = false
                        if (ok) {
                            body = ""
                            onClose()
                        }
                    }
                },
                enabled = body.isNotBlank() && !sending,
            ) { Text(if (sending) "يُرسل…" else "إرسال") }
        }
    }
}
