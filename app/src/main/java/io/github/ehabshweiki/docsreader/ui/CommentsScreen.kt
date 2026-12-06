package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ehabshweiki.docsreader.R

/** كل التعليقات المحفوظة على الجهاز، مجموعةً حسب المستودع، والأحدث أولاً. */
@Composable
fun CommentsScreen(env: ScreenEnv) {
    val vm = env.vm
    val all by vm.comments.collectAsStateWithLifecycle()
    // مستودعات بترتيبها في الصفحة الرئيسية؛ تعليقات مستودع محذوف تُحذف معه
    val groups = env.state.repos.mapNotNull { repo ->
        all.filter { it.repoId == repo.id }.sortedByDescending { it.updatedAt }.takeIf { it.isNotEmpty() }?.let { repo to it }
    }

    ScreenScaffold(
        title = stringResource(R.string.comments),
        subtitle = if (all.isEmpty()) null else stringResource(R.string.comments_unsent, all.size),
        canGoBack = env.tab.canGoBack,
        onBack = { vm.back() },
        tabCount = env.tabCount,
        onShowTabs = env.showTabs,
    ) {
        if (groups.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.comments_empty), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
            }
            return@ScreenScaffold
        }
        LazyColumn {
            item {
                Text(
                    stringResource(R.string.comment_saved_locally),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                )
            }
            for ((repo, comments) in groups) {
                item(key = "repo:${repo.id}") { SectionHeader(repo.name) }
                items(comments, key = { it.id }) { c ->
                    ListItem(
                        overlineContent = { CommentMeta(c) },
                        headlineContent = {
                            Text(c.body.ifEmpty { c.suggestion.orEmpty() }, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = {
                            Text(joinParts(c.path, linesLabel(c.range)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        trailingContent = {
                            IconButton(onClick = { vm.deleteComment(c.id) }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
                        },
                        modifier = Modifier.clickable { vm.openComment(c) },
                    )
                }
            }
        }
    }
}
