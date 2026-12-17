package io.github.ehabshweiki.repolens.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ehabshweiki.repolens.R
import io.github.ehabshweiki.repolens.core.Comment
import io.github.ehabshweiki.repolens.core.CommentTarget
import io.github.ehabshweiki.repolens.core.CommentText
import io.github.ehabshweiki.repolens.core.RemoteThread
import io.github.ehabshweiki.repolens.core.RepoEntry
import io.github.ehabshweiki.repolens.core.SentIndex

/** تعليقات مستودع: ما كتبه المستخدم، ثم النقاشات التي قُرئت من GitHub. */
private class RepoComments(val repo: RepoEntry, val mine: List<Comment>, val threads: List<RemoteThread>)

/**
 * كل تعليقات المستخدم، مجموعةً حسب المستودع: ما لم يُرسل أولاً ثم ما أُرسل، والأحدث أولاً.
 * من هنا تُرسَل إلى GitHub، ويظهر ما صار إليه كل تعليق وسبب رفضه إن رُفض.
 * وتحتها نقاشات GitHub لكل مستودع، الأحدث نشاطاً أولاً: لمسة تفتح الملف عند سطورها.
 */
@Composable
fun CommentsScreen(env: ScreenEnv) {
    val vm = env.vm
    val all by vm.comments.collectAsStateWithLifecycle()
    val sending by vm.sending.collectAsStateWithLifecycle()
    // مستودعات بترتيبها في الصفحة الرئيسية؛ تعليقات مستودع محذوف تُحذف معه
    val remote by vm.remoteComments.collectAsStateWithLifecycle()
    val summaries by vm.readSummary.collectAsStateWithLifecycle()
    val groups = env.state.repos.mapNotNull { repo ->
        val mine = all.filter { it.repoId == repo.id }
            .sortedWith(compareBy<Comment> { it.isSent }.thenByDescending { it.sent?.at ?: it.updatedAt })
        // تعليق أرسله المستخدم ولم يردّ عليه أحد معروض أعلاه: لا يُكرَّر نقاشاً
        val sentIds = mine.mapNotNull { c -> c.sent?.let { it.target to it.remoteId } }.toSet()
        val threads = RemoteThread.of(remote[repo.id].orEmpty())
            .filterNot { t -> t.comments.size == 1 && (t.root.target to t.root.id as Long?) in sentIds }
            .sortedByDescending { t -> t.comments.maxOf { it.createdAt } }
        // ما قُرئ يُذكر ولو لم يوجد تعليق: يعرف المستخدم أن القراءة تمت وماذا شملت
        if (mine.isEmpty() && threads.isEmpty() && repo.id !in summaries) null else RepoComments(repo, mine, threads)
    }
    val unsent = all.count { !it.isSent }
    // ما يخرج بزر «إرسال الكل»: كل ما لم يُرسل من مستودعات GitHub، ومنه ما رُفض من قبل
    val toSend = all.filter { !it.isSent && it.id !in sending && vm.canSend(it.repoId) }
    var menuFor by remember { mutableStateOf<String?>(null) }

    ScreenScaffold(
        title = stringResource(R.string.comments),
        subtitle = if (unsent == 0) null else stringResource(R.string.comments_unsent, unsent),
        canGoBack = env.tab.canGoBack,
        onBack = { vm.back() },
        tabCount = env.tabCount,
        onShowTabs = env.showTabs,
        busy = sending.isNotEmpty(),
        actions = {
            if (toSend.isNotEmpty()) {
                IconButton(onClick = { vm.sendComments(toSend.map { it.id }, asIssue = null) }) {
                    Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.send_all))
                }
            }
            SettingsOnlyMenu()
        },
    ) {
        if (groups.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.comments_empty), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
            }
            return@ScreenScaffold
        }
        // مستودعات لتعليقاتها بلا حساب GitHub: تُرسَل بحساب كل مستودع وحده، فيُختار له حساب
        val orphans = toSend.map { it.repoId }.distinct().filterNot { vm.hasGitHubAccount(it) }
        orphans.firstOrNull()?.let { first ->
            val name = env.state.repos.firstOrNull { it.id == first }?.name.orEmpty()
            Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.send_sign_in, name), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.chooseAccountFor.value = first }) { Text(stringResource(R.string.repo_account)) }
                }
            }
        }
        LazyColumn(state = rememberEntryList(env)) {
            for (group in groups) {
                val repo = group.repo
                val comments = group.mine
                val sendable = vm.canSend(repo.id)
                item(key = "repo:${repo.id}") {
                    SectionHeader(repo.name)
                    summaries[repo.id]?.let { r ->
                        // ما تعذّرت قراءته يُكتب «؟»: لا يُظنّ أن لا شيء هناك
                        val unknown = "؟"
                        Text(
                            if (r.pull != null) stringResource(R.string.read_summary_pull, r.pull, r.reviewComments, r.conversation?.toString() ?: unknown)
                            else stringResource(R.string.read_summary_no_pull, r.branch),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        Text(
                            stringResource(R.string.read_summary_other, r.commitComments?.toString() ?: unknown, r.issues?.toString() ?: unknown),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                    if (!sendable && comments.isNotEmpty()) {
                        Text(
                            stringResource(R.string.send_github_only),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
                items(comments, key = { it.id }) { c ->
                    val busy = c.id in sending
                    ListItem(
                        overlineContent = { CommentMeta(c, commentStatus(c, busy, sendable)) },
                        headlineContent = {
                            Text(c.body.ifEmpty { c.suggestion.orEmpty() }, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = {
                            Column {
                                Text(joinParts(c.path, linesLabel(c.range)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                c.failure?.let { Text(failureText(it, c.replyTo != null), color = MaterialTheme.colorScheme.error) }
                            }
                        },
                        trailingContent = {
                            Box {
                                IconButton(onClick = { menuFor = c.id }, enabled = !busy) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
                                DropdownMenu(expanded = menuFor == c.id, onDismissRequest = { menuFor = null }) {
                                    val sent = c.sent
                                    if (sent != null) {
                                        DropdownMenuItem(text = { Text(stringResource(R.string.open_on_github)) }, onClick = { menuFor = null; vm.openUrl(sent.url) })
                                    } else if (sendable) {
                                        DropdownMenuItem(text = { Text(stringResource(R.string.send)) }, onClick = { menuFor = null; vm.sendComments(listOf(c.id)) })
                                        // الردّ يذهب إلى نقاشه وحده
                                        if (c.replyTo == null) {
                                            DropdownMenuItem(text = { Text(stringResource(R.string.send_as_issue)) }, onClick = { menuFor = null; vm.sendComments(listOf(c.id), asIssue = true) })
                                        }
                                    }
                                    DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = { menuFor = null; vm.deleteComment(c.id) })
                                }
                            }
                        },
                        modifier = Modifier.clickable { vm.openComment(c) },
                    )
                }
                if (group.threads.isNotEmpty()) {
                    item(key = "github:${repo.id}") {
                        Text(
                            stringResource(R.string.comments_on_github, group.threads.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                        )
                    }
                    val sentIndex = SentIndex(comments)
                    items(group.threads, key = { "t:${repo.id}:${it.root.target}:${it.id}" }) { t ->
                        val last = t.comments.last()
                        val (type, text) = CommentText.parse(last.body)
                        val replies = t.comments.size - 1
                        val repliesLabel = stringResource(R.string.replies_count, replies)
                        // الـ Issue عنوانه أولاً ما دام لا ردّ بعده؛ ومع ردود يُعرض آخرها
                        val headline = if (last === t.root) t.root.title?.takeIf { it.isNotBlank() } ?: text else text
                        ListItem(
                            overlineContent = {
                                // آخر ما كُتب في النقاش: من التطبيق بلون نوعه بلا @، وإلا من GitHub بشارته بـ @
                                val origin = sentIndex.of(last)
                                if (origin != null) CommentMeta(origin, commentStatus(origin, origin.id in sending, sendable), if (replies > 0) repliesLabel else null)
                                else RemoteMeta(last, type, if (replies > 0) repliesLabel else null)
                            },
                            headlineContent = { Text(headline, maxLines = 3, overflow = TextOverflow.Ellipsis) },
                            supportingContent = {
                                // ما بلا موضع في ملف (تعليق على الـ commit كله، أو في محادثة Pull Request بلا رابط سطر): يُذكر أصله ويُفتح على GitHub.
                                // النطاق يُبنى لما له موضع فقط: 0-0 ليس نطاقاً
                                val where = when {
                                    t.root.onFile -> joinParts(t.root.path, linesLabel(t.root.anchor.range), if (t.root.target == CommentTarget.ISSUE) remoteWhere(t.root) else null)
                                    t.root.target == CommentTarget.COMMIT -> stringResource(R.string.on_whole_commit, t.root.anchor.commit.take(7))
                                    else -> remoteWhere(t.root)
                                }
                                Text(where, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            modifier = Modifier.clickable { vm.openThread(repo.id, t) },
                        )
                    }
                }
            }
        }
    }
}
