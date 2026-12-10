@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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

/** ما يُبحث عنه: أسماء الملفات والمجلدات، أو النص داخل الملفات. */
internal enum class SearchMode { NAMES, TEXT }

/**
 * لوحة البحث داخل المسار المفتوح: حقل واختيار الوضع ونتائج. تأخذ قيماً ودوالّ ولا تقرأ شيئاً من النظام
 * (ADR-0007)، فتصلح لشاشة سطح المكتب كما هي. الصفوف يرسمها من يستدعيها في [list].
 * Enter يفتح أول نتيجة، وEscape يغلق البحث (لوحة مفاتيح الجهاز أو سطح المكتب)، ومفتاح «بحث» في لوحة اللمس كـ Enter.
 *
 * @param hint يُعرض بدل النتائج إن لم يُبحث بعد (نص قصير أو فارغ)
 * @param notes أسطر فوق النتائج: العدد، وما اقتُصر عليه، وما لم يُبحث فيه
 * @param empty يُعرض بدل القائمة إن لم توجد نتيجة
 */
@Composable
internal fun DirSearchPane(
    scope: String,
    query: String,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    mode: SearchMode,
    onMode: (SearchMode) -> Unit,
    loading: Boolean,
    filterOn: Boolean,
    hint: String?,
    notes: List<String>,
    empty: String?,
    onOpenFirst: () -> Unit,
    list: LazyListScope.() -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            label = { Text(stringResource(if (mode == SearchMode.NAMES) R.string.search_names else R.string.search_text)) },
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
        val modes = listOf(SearchMode.NAMES to R.string.search_mode_names, SearchMode.TEXT to R.string.search_mode_text)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            modes.forEachIndexed { i, (m, label) ->
                SegmentedButton(
                    selected = mode == m,
                    onClick = { onMode(m) },
                    shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                ) { Text(stringResource(label), maxLines = 1) }
            }
        }
        // النطاق: المسار المفتوح. الجملة في نص ومسارُه في نص آخر بالاتجاه من اليسار، فلا يختل ترتيب حروفه في جملة عربية
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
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
            hint != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
                Text(hint, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
            empty != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
                Text(empty, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
            else -> {
                notes.forEachIndexed { i, note ->
                    Text(
                        note,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (i == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                }
                LazyColumn(contentPadding = PaddingValues(bottom = 48.dp), content = list)
            }
        }
    }
}
