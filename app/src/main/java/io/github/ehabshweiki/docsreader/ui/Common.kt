@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.ehabshweiki.docsreader.ui

import android.text.format.DateUtils
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.EntryKind
import io.github.ehabshweiki.docsreader.core.FileKinds

/** عدد التبويبات في مربع، كما في المتصفحات. */
@Composable
fun TabsButton(count: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Box(
            Modifier
                .size(22.dp)
                .border(1.5.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(5.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (count > 99) ":D" else count.toString(), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** هيكل كل شاشة: شريط علوي فيه الرجوع وعدد التبويبات وأدوات الشاشة. */
@Composable
fun ScreenScaffold(
    title: String,
    subtitle: String? = null,
    canGoBack: Boolean,
    onBack: () -> Unit,
    tabCount: Int,
    onShowTabs: () -> Unit,
    busy: Boolean = false,
    progress: Float? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    /** المحتوى يتقلّص فوق لوحة المفاتيح (لشاشة فيها حقول كتابة أسفلها). */
    avoidKeyboard: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            if (!subtitle.isNullOrEmpty()) {
                                Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                    navigationIcon = {
                        if (canGoBack) {
                            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                        }
                    },
                    actions = {
                        actions()
                        TabsButton(tabCount, onShowTabs)
                    },
                )
                when {
                    progress != null -> LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    busy -> LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        },
        floatingActionButton = floatingActionButton,
    ) { padding ->
        // الحواف التي أخذها الهيكل تُحسب مستهلَكة، فلا يضيف imePadding ارتفاع شريط التنقل مرة ثانية
        Column(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize().then(if (avoidKeyboard) Modifier.imePadding() else Modifier), content = content)
    }
}

@Composable
fun relativeTime(millis: Long): String {
    val now = System.currentTimeMillis()
    if (now - millis in 0 until DateUtils.MINUTE_IN_MILLIS) return stringResource(R.string.just_now)
    return DateUtils.getRelativeTimeSpanString(millis, now, DateUtils.MINUTE_IN_MILLIS).toString()
}

/**
 * يجمع أجزاءً مختلطة الاتجاه (اسم، وقت عربي، معرّف commit) بفاصل «·». يحيط كل جزء بعلامة اتجاه
 * توافق أول حرف قوي فيه (LRM/RLM)، حتى لا تلتصق أرقام المعرّف بالنص العربي المجاور فتنقسم.
 * علامات العزل FSI/PDI أنسب نظرياً لكن محرك النصوص في Android 9 وما قبله لا يدعمها.
 * اتجاه السطر يتبع أول جزء فيه (لا علامة على مستوى السطر: Android 9 يقصّ أول حرف عند اختصار
 * سطر RTL أغلبه لاتيني).
 */
fun joinParts(vararg parts: String?): String =
    parts.filter { !it.isNullOrEmpty() }.joinToString(" · ") { p -> dirMark(p!!).let { it + p + it } }

private const val LRM = "\u200E"
private const val RLM = "\u200F"

private fun dirMark(text: String): String {
    for (ch in text) {
        when (Character.getDirectionality(ch)) {
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return LRM
            Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return RLM
        }
    }
    return LRM // أرقام ومعرّفات بلا حروف قوية تبقى من اليسار إلى اليمين
}

fun shortSha(sha: String?): String = sha?.take(7).orEmpty()

fun entryIcon(name: String, kind: EntryKind): ImageVector = when (kind) {
    EntryKind.DIR -> Icons.Filled.Folder
    EntryKind.SUBMODULE -> Icons.Outlined.Inventory2
    EntryKind.SYMLINK -> Icons.Outlined.Link
    EntryKind.FILE -> fileIcon(name)
}

fun fileIcon(name: String): ImageVector = when {
    FileKinds.isMarkdown(name) -> Icons.AutoMirrored.Outlined.Article
    FileKinds.mimeType(name).startsWith("image/") -> Icons.Outlined.Image
    FileKinds.extension(name) in setOf("txt", "") -> Icons.Outlined.Description
    else -> Icons.Outlined.Code
}

fun baseName(path: String): String = path.substringAfterLast('/')
