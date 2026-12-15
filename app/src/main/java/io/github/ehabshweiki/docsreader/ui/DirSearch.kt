@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.SearchOptions

/** ما يُبحث عنه: أسماء الملفات والمجلدات، أو النص داخل الملفات. */
internal enum class SearchMode { NAMES, TEXT }

/**
 * خيارات البحث في النص: تعبير نمطي، كلمة كاملة، حالة الأحرف. أزرار تُفعَّل وتُطفأ، ولها على لوحة المفاتيح
 * Alt+R وAlt+W وAlt+C ([searchOptionKey]). تُستعمل في البحث في الملفات وفي البحث داخل الملف.
 */
@Composable
internal fun SearchOptionChips(options: SearchOptions, onOptions: (SearchOptions) -> Unit, modifier: Modifier = Modifier) {
    val items = listOf(
        Triple(".*", R.string.search_opt_regex, R.string.search_opt_regex_long) to options.regex,
        Triple("W", R.string.search_opt_word, R.string.search_opt_word_long) to options.wholeWord,
        Triple("Aa", R.string.search_opt_case, R.string.search_opt_case_long) to options.matchCase,
    )
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { i, (t, on) ->
            val (symbol, label, long) = t
            val description = stringResource(long)
            FilterChip(
                selected = on,
                onClick = {
                    onOptions(
                        when (i) {
                            0 -> options.copy(regex = !on)
                            1 -> options.copy(wholeWord = !on)
                            else -> options.copy(matchCase = !on)
                        },
                    )
                },
                label = {
                    Text(symbol, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Ltr))
                    Text(stringResource(label), modifier = Modifier.padding(start = 6.dp), maxLines = 1)
                },
                modifier = Modifier.semantics { contentDescription = description },
            )
        }
    }
}

/** اختصار لوحة المفاتيح لخيار بحث (Alt+R وAlt+W وAlt+C)، أو null إن لم يكن الحدث منها. */
internal fun searchOptionKey(e: KeyEvent, options: SearchOptions): SearchOptions? {
    if (e.type != KeyEventType.KeyDown || !e.isAltPressed) return null
    return when (e.key) {
        Key.R -> options.copy(regex = !options.regex)
        Key.W -> options.copy(wholeWord = !options.wholeWord)
        Key.C -> options.copy(matchCase = !options.matchCase)
        else -> null
    }
}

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
    options: SearchOptions,
    onOptions: (SearchOptions) -> Unit,
    loading: Boolean,
    filterOn: Boolean,
    hint: String?,
    notes: List<String>,
    empty: String?,
    onOpenFirst: () -> Unit,
    state: LazyListState = rememberLazyListState(),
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
                    val toggled = if (mode == SearchMode.TEXT) searchOptionKey(e, options) else null
                    if (toggled != null) { onOptions(toggled); true }
                    else if (e.type != KeyEventType.KeyDown) false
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
        if (mode == SearchMode.TEXT) SearchOptionChips(options, onOptions, Modifier.padding(horizontal = 12.dp, vertical = 2.dp))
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
                LazyColumn(state = state, contentPadding = PaddingValues(bottom = 48.dp), content = list)
            }
        }
    }
}
