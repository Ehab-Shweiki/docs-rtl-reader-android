package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ehabshweiki.docsreader.R

/**
 * لوحة البحث بالاسم داخل المسار المفتوح: حقل ونتائج. تأخذ قيماً ودوالّ ولا تقرأ شيئاً من النظام
 * ([ADR-0007](docs/adr/0007-windows-desktop-is-a-target.md))، فتصلح لشاشة سطح المكتب كما هي.
 * Enter يفتح أول نتيجة، وEscape يغلق البحث (لوحة مفاتيح الجهاز أو سطح المكتب)، ومفتاح «بحث» في لوحة اللمس كـ Enter.
 */
@Composable
internal fun DirSearchPane(
    scope: String,
    query: String,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    loading: Boolean,
    result: SearchResult?,
    filterOn: Boolean,
    onOpenFirst: () -> Unit,
    row: @Composable (DirRow) -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            label = { Text(stringResource(R.string.search_names)) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (query.isEmpty()) IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.close_search)) }
                else IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Close, stringResource(R.string.clear_text)) }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onOpenFirst() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .focusRequester(focus)
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) false
                    else when (e.key) {
                        Key.Enter, Key.NumPadEnter -> { onOpenFirst(); true }
                        Key.Escape -> { onClose(); true }
                        else -> false
                    }
                },
        )
        // النطاق: المسار المفتوح. الجملة في نص ومسارُه في نص آخر بالاتجاه من اليسار، فلا يختل ترتيب حروفه في جملة عربية
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.search_in), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                scope,
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (filterOn) {
            Text(
                stringResource(R.string.search_filter_on),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
        when {
            query.isBlank() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
                Text(stringResource(R.string.search_hint), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
            result == null -> Unit
            result.total == 0 -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
                Text(stringResource(R.string.search_none), style = MaterialTheme.typography.bodyMedium)
            }
            else -> {
                Text(
                    if (result.total > result.rows.size) stringResource(R.string.search_count_limited, result.rows.size, result.total)
                    else stringResource(R.string.search_count, result.total),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                LazyColumn(contentPadding = PaddingValues(bottom = 48.dp)) {
                    items(result.rows, key = { (if (it.ghost) "g:" else "") + it.path }) { row(it) }
                }
            }
        }
    }
}
