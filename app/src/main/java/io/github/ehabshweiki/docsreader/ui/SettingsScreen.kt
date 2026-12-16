@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.ehabshweiki.docsreader.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.ehabshweiki.docsreader.BuildConfig
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.background.UpdateNotifications
import io.github.ehabshweiki.docsreader.core.BackgroundUpdates
import io.github.ehabshweiki.docsreader.core.DiffInline
import io.github.ehabshweiki.docsreader.core.DiffLayout
import io.github.ehabshweiki.docsreader.core.TableFit
import io.github.ehabshweiki.docsreader.core.TextDirection
import io.github.ehabshweiki.docsreader.core.ThemeMode
import java.util.Locale
import kotlin.math.roundToInt

/** أشكال المقارنة بأسمائها: في الإعدادات وفي قائمة ⋮ داخل المقارنة. */
internal val DIFF_LAYOUTS = listOf(
    DiffLayout.AUTO to R.string.diff_layout_auto,
    DiffLayout.INLINE to R.string.diff_layout_inline,
    DiffLayout.SIDE_BY_SIDE to R.string.diff_layout_split,
)

/** المقارنة الموحّدة: في السطر أو تحته (P4.29). */
internal val DIFF_INLINES = listOf(
    DiffInline.IN_LINE to R.string.diff_inline_line,
    DiffInline.UNDER to R.string.diff_inline_under,
)

@Composable
fun SettingsScreen(env: ScreenEnv) {
    val vm = env.vm
    val s = env.state.settings
    ScreenScaffold(
        title = stringResource(R.string.settings),
        canGoBack = env.tab.canGoBack,
        onBack = { vm.back() },
        tabCount = env.tabCount,
        onShowTabs = env.showTabs,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccountSection(vm, env.state.account)
            HorizontalDivider()
            Text(stringResource(R.string.font_size, s.fontSize))
            Slider(
                value = s.fontSize.toFloat(),
                onValueChange = { v -> vm.updateSettings { it.copy(fontSize = v.roundToInt()) } },
                valueRange = 12f..26f,
                steps = 13,
            )
            Text(stringResource(R.string.line_height, String.format(Locale.ROOT, "%.1f", s.lineHeight)))
            Slider(
                value = s.lineHeight,
                onValueChange = { v -> vm.updateSettings { it.copy(lineHeight = (v * 10).roundToInt() / 10f) } },
                valueRange = 1.2f..2.4f,
                steps = 11,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.wrap_code), Modifier.weight(1f))
                Switch(checked = s.wrapCode, onCheckedChange = { c -> vm.updateSettings { it.copy(wrapCode = c) } })
            }
            TableSettings(s.tableFit, s.tableFactor) { fit, factor -> vm.updateSettings { it.copy(tableFit = fit, tableFactor = factor) } }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.show_line_counts), Modifier.weight(1f))
                Switch(checked = s.showLineCounts, onCheckedChange = { c -> vm.updateSettings { it.copy(showLineCounts = c) } })
            }
            HorizontalDivider()
            Text(stringResource(R.string.diff_detail), style = MaterialTheme.typography.titleSmall)
            val gran = listOf("word" to R.string.highlight_words, "block" to R.string.margin_bars_only)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                gran.forEachIndexed { i, (value, label) ->
                    SegmentedButton(
                        selected = s.granularity == value,
                        onClick = { vm.updateSettings { it.copy(granularity = value) } },
                        shape = SegmentedButtonDefaults.itemShape(i, gran.size),
                    ) { Text(stringResource(label)) }
                }
            }
            Text(stringResource(R.string.diff_layout), style = MaterialTheme.typography.titleSmall)
            val layouts = DIFF_LAYOUTS
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                layouts.forEachIndexed { i, (value, label) ->
                    SegmentedButton(
                        selected = s.diffLayout == value,
                        onClick = { vm.updateSettings { it.copy(diffLayout = value) } },
                        shape = SegmentedButtonDefaults.itemShape(i, layouts.size),
                    ) { Text(stringResource(label), maxLines = 1) }
                }
            }
            Text(stringResource(R.string.diff_layout_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.diff_inline), style = MaterialTheme.typography.titleSmall)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                DIFF_INLINES.forEachIndexed { i, (value, label) ->
                    SegmentedButton(
                        selected = s.diffInline == value,
                        onClick = { vm.updateSettings { it.copy(diffInline = value) } },
                        shape = SegmentedButtonDefaults.itemShape(i, DIFF_INLINES.size),
                    ) { Text(stringResource(label), maxLines = 1) }
                }
            }
            Text(stringResource(R.string.diff_inline_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.theme), style = MaterialTheme.typography.titleSmall)
            val themes = listOf(ThemeMode.SYSTEM to R.string.theme_system, ThemeMode.LIGHT to R.string.theme_light, ThemeMode.DARK to R.string.theme_dark)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                themes.forEachIndexed { i, (value, label) ->
                    SegmentedButton(
                        selected = s.theme == value,
                        onClick = { vm.updateSettings { it.copy(theme = value) } },
                        shape = SegmentedButtonDefaults.itemShape(i, themes.size),
                    ) { Text(stringResource(label), maxLines = 1) }
                }
            }
            Text(stringResource(R.string.default_direction), style = MaterialTheme.typography.titleSmall)
            val dirs = listOf(TextDirection.AUTO to R.string.dir_auto, TextDirection.RTL to R.string.dir_rtl, TextDirection.LTR to R.string.dir_ltr)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                dirs.forEachIndexed { i, (value, label) ->
                    SegmentedButton(
                        selected = s.defaultDirection == value,
                        onClick = { vm.updateSettings { it.copy(defaultDirection = value) } },
                        shape = SegmentedButtonDefaults.itemShape(i, dirs.size),
                    ) { Text(stringResource(label), maxLines = 1) }
                }
            }
            HorizontalDivider()
            BackgroundSettings(s.background) { b -> vm.updateSettings { it.copy(background = b) } }
            HorizontalDivider()
            Text(stringResource(R.string.about), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** ملاءمة الجداول العريضة: تمرير كما كانت، أو عرض الشاشة، أو مضاعف منه بمعامل يختاره المستخدم. */
@Composable
private fun TableSettings(fit: TableFit, factor: Float, onChange: (TableFit, Float) -> Unit) {
    Text(stringResource(R.string.tables), style = MaterialTheme.typography.titleSmall)
    val fits = listOf(TableFit.OFF to R.string.table_fit_off, TableFit.SCREEN to R.string.table_fit_screen, TableFit.FACTOR to R.string.table_fit_factor)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        fits.forEachIndexed { i, (value, label) ->
            SegmentedButton(
                selected = fit == value,
                onClick = { onChange(value, factor) },
                shape = SegmentedButtonDefaults.itemShape(i, fits.size),
            ) { Text(stringResource(label), maxLines = 1) }
        }
    }
    if (fit == TableFit.FACTOR) {
        Text(stringResource(R.string.table_factor, String.format(Locale.ROOT, "%.2f", factor).trimEnd('0').trimEnd('.')))
        Slider(
            value = factor,
            onValueChange = { v -> onChange(fit, (v * 4).roundToInt() / 4f) },
            valueRange = 1.25f..3f,
            steps = 6,
        )
    }
    Text(stringResource(R.string.tables_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * التحديث في الخلفية: تشغيله، وكل كم ساعة، وعلى Wi-Fi فقط. عند تشغيله في أندرويد 13 فأحدث يُطلب إذن
 * الإشعارات؛ وإن رُفض يبقى التحديث بلا إشعار، ويُقال ذلك تحت الخيارات.
 */
@Composable
private fun BackgroundSettings(b: BackgroundUpdates, onChange: (BackgroundUpdates) -> Unit) {
    val context = LocalContext.current
    var notificationsOn by remember { mutableStateOf(UpdateNotifications.enabled(context)) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsOn = UpdateNotifications.enabled(context)
    }
    Text(stringResource(R.string.bg_title), style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.bg_enable), Modifier.weight(1f))
        Switch(checked = b.enabled, onCheckedChange = { on ->
            onChange(b.copy(enabled = on))
            if (on && Build.VERSION.SDK_INT >= 33 && !notificationsOn) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        })
    }
    if (!b.enabled) return
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        BackgroundUpdates.HOURS.forEachIndexed { i, h ->
            SegmentedButton(
                selected = b.everyHours == h,
                onClick = { onChange(b.copy(everyHours = h)) },
                shape = SegmentedButtonDefaults.itemShape(i, BackgroundUpdates.HOURS.size),
            ) { Text(stringResource(R.string.bg_hours, h), maxLines = 1) }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.bg_unmetered), Modifier.weight(1f))
        Switch(checked = b.unmeteredOnly, onCheckedChange = { c -> onChange(b.copy(unmeteredOnly = c)) })
    }
    Text(stringResource(R.string.bg_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (!notificationsOn) {
        Text(stringResource(R.string.bg_notifications_off), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}
