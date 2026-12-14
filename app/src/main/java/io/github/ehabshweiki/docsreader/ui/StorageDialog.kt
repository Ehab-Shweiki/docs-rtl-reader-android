package io.github.ehabshweiki.docsreader.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.DiskUsage
import io.github.ehabshweiki.docsreader.core.RepoEntry
import io.github.ehabshweiki.docsreader.core.RepoStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * أين يُحفظ المستودع على الجهاز: مساره (يُحدَّد ويُنسخ)، وحجمه وعدد ملفاته، ونوع النسخة، وأنه في
 * التخزين الخاص بالتطبيق؛ والملفات المحلية التي أُضيفت باليد ([localDir]) إن وُجدت. الأحجام تُحسب في الخلفية.
 */
@Composable
fun StorageDialog(repo: RepoEntry, dir: File, localDir: File, onCopy: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val path = dir.absolutePath
    val usage by produceState<DiskUsage?>(null, path) {
        value = withContext(Dispatchers.IO) { RepoStorage.measure(dir) }
    }
    val local by produceState<DiskUsage?>(null, localDir.absolutePath) {
        value = withContext(Dispatchers.IO) { RepoStorage.measure(localDir) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.storage_location)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(repo.name, style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SelectionContainer(Modifier.weight(1f)) {
                        Text(
                            path,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    IconButton(onClick = { onCopy(path) }) { Icon(Icons.Outlined.ContentCopy, stringResource(R.string.copy_path)) }
                }
                Text(
                    usage?.let {
                        joinParts(
                            stringResource(R.string.storage_size, Formatter.formatShortFileSize(context, it.bytes)),
                            stringResource(R.string.storage_files, it.files),
                        )
                    } ?: stringResource(R.string.storage_measuring),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(stringResource(if (repo.shallow) R.string.storage_bare_shallow else R.string.storage_bare), style = MaterialTheme.typography.bodySmall)
                local?.takeIf { it.files > 0 }?.let { l ->
                    Text(stringResource(R.string.storage_local_title), style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SelectionContainer(Modifier.weight(1f)) {
                            Text(
                                localDir.absolutePath,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        IconButton(onClick = { onCopy(localDir.absolutePath) }) { Icon(Icons.Outlined.ContentCopy, stringResource(R.string.copy_path)) }
                    }
                    Text(
                        joinParts(
                            stringResource(R.string.storage_size, Formatter.formatShortFileSize(context, l.bytes)),
                            stringResource(R.string.storage_files, l.files),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(stringResource(R.string.storage_local_note), style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    stringResource(R.string.storage_private),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onCopy(path) }) { Text(stringResource(R.string.copy_path)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}
