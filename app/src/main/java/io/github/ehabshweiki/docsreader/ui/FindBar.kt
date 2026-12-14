package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.SearchOptions

/**
 * شريط البحث داخل الملف المفتوح: الحقل، وعدد التطابقات والحالي منها، والسابق والتالي والإغلاق، وخيارات البحث.
 * يأخذ قيماً ودوالّ ولا يعرف العارض ولا النظام (ADR-0007). لوحة المفاتيح: Enter التالي، Shift+Enter السابق،
 * F3 وShift+F3 كذلك، Escape يغلق، Alt+R وAlt+W وAlt+C للخيارات.
 *
 * @param index الحالي من 0، أو -1 إن لم يوجد تطابق
 * @param error سبب رفض التعبير النمطي، أو null
 */
@Composable
internal fun FindBar(
    query: String,
    onQuery: (String) -> Unit,
    count: Int,
    index: Int,
    error: String?,
    options: SearchOptions,
    onOptions: (SearchOptions) -> Unit,
    onStep: (Int) -> Unit,
    onClose: () -> Unit,
    focusOnOpen: Boolean,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (focusOnOpen) focus.requestFocus() }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.find_in_file)) },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    suffix = {
                        if (query.isNotBlank() && error == null) {
                            Text(
                                if (count == 0) stringResource(R.string.find_none) else stringResource(R.string.find_count, index + 1, count),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (count == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    isError = error != null,
                    supportingText = error?.let { { Text(stringResource(R.string.search_regex_error, it), maxLines = 2) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onStep(1) }),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focus)
                        .onPreviewKeyEvent { e ->
                            val toggled = searchOptionKey(e, options)
                            if (toggled != null) { onOptions(toggled); true }
                            else if (e.type != KeyEventType.KeyDown) false
                            else when (e.key) {
                                Key.Enter, Key.NumPadEnter, Key.F3 -> { onStep(if (e.isShiftPressed) -1 else 1); true }
                                Key.Escape -> { onClose(); true }
                                else -> false
                            }
                        },
                )
                IconButton(onClick = { onStep(-1) }, enabled = count > 0) { Icon(Icons.Filled.KeyboardArrowUp, stringResource(R.string.find_prev)) }
                IconButton(onClick = { onStep(1) }, enabled = count > 0) { Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.find_next)) }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.find_close)) }
            }
            SearchOptionChips(options, onOptions, Modifier.padding(horizontal = 12.dp))
            HorizontalDivider()
        }
    }
}
