package io.github.ehabshweiki.docsreader.ui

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
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.Location

/**
 * كل تعليقات المستخدم، مجموعةً حسب المستودع: ما لم يُرسل أولاً ثم ما أُرسل، والأحدث أولاً.
 * من هنا تُرسَل إلى GitHub، ويظهر ما صار إليه كل تعليق وسبب رفضه إن رُفض.
 */
@Composable
fun CommentsScreen(env: ScreenEnv) {
    val vm = env.vm
    val all by vm.comments.collectAsStateWithLifecycle()
    val sending by vm.sending.collectAsStateWithLifecycle()
    // مستودعات بترتيبها في الصفحة الرئيسية؛ تعليقات مستودع محذوف تُحذف معه
    val groups = env.state.repos.mapNotNull { repo ->
        all.filter { it.repoId == repo.id }
            .sortedWith(compareBy<io.github.ehabshweiki.docsreader.core.Comment> { it.isSent }.thenByDescending { it.sent?.at ?: it.updatedAt })
            .takeIf { it.isNotEmpty() }?.let { repo to it }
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
        },
    ) {
        if (groups.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.comments_empty), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
            }
            return@ScreenScaffold
        }
        if (env.state.account == null && toSend.isNotEmpty()) {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.send_sign_in), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.navigate(Location.Settings) }) { Text(stringResource(R.string.sign_in)) }
                }
            }
        }
        LazyColumn {
            for ((repo, comments) in groups) {
                val sendable = vm.canSend(repo.id)
                item(key = "repo:${repo.id}") {
                    SectionHeader(repo.name)
                    if (!sendable) {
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
                                c.failure?.let { Text(failureText(it), color = MaterialTheme.colorScheme.error) }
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
                                        DropdownMenuItem(text = { Text(stringResource(R.string.send_as_issue)) }, onClick = { menuFor = null; vm.sendComments(listOf(c.id), asIssue = true) })
                                    }
                                    DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = { menuFor = null; vm.deleteComment(c.id) })
                                }
                            }
                        },
                        modifier = Modifier.clickable { vm.openComment(c) },
                    )
                }
            }
        }
    }
}
