package io.github.ehabshweiki.docsreader.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.ehabshweiki.docsreader.core.EntryKind
import io.github.ehabshweiki.docsreader.core.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.system.exitProcess

const val APP_TITLE = "قارئ التوثيق RTL"

fun main(args: Array<String>) {
    val base = DesktopDirs.current()
    if (args.firstOrNull() == "--smoke") {
        exitProcess(Smoke.run(args.drop(1), base))
    }
    // Chromium قبل أول نافذة: في لينكس يبدأ قبل AWT، وفي أول تشغيل تُفكّ ملفاته
    val cef = Chromium.init(base) { state, percent -> println("Chromium: $state ${if (percent >= 0) "${percent.toInt()}%" else ""}") }
    application {
        val model = remember { DesktopModel(base) }
        val viewer = remember { ChromiumViewer(cef, model) }
        Window(
            onCloseRequest = {
                viewer.close()
                Chromium.dispose()
                exitApplication()
            },
            title = APP_TITLE,
            state = rememberWindowState(size = DpSize(1280.dp, 840.dp)),
        ) {
            DesktopApp(model, viewer)
        }
    }
    exitProcess(0)
}

/** هل الواجهة داكنة: من الإعداد، أو من النظام إن تُرك له. */
@Composable
fun darkFor(theme: ThemeMode): Boolean {
    val system = isSystemInDarkTheme()
    return when (theme) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> system
    }
}

@Composable
fun DesktopTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        // الواجهة بالعربية: من اليمين إلى اليسار
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
        }
    }
}

@Composable
fun DesktopApp(model: DesktopModel, viewer: ChromiumViewer) {
    val scope = rememberCoroutineScope()
    val dark = darkFor(model.state.settings.theme)
    // الملف المختار يُبنى طلبه خارج خيط الواجهة (قراءة من git) ثم يُعرض
    LaunchedEffect(model.selectedId, model.file, model.state.settings, dark) {
        val entry = model.selected ?: return@LaunchedEffect
        val f = model.file ?: return@LaunchedEffect
        val repo = model.repoForId(entry.id) ?: return@LaunchedEffect
        val spec = withContext(Dispatchers.IO) {
            DesktopRequests.file(model.state, entry, repo, f.path, anchor = f.anchor, line = f.line, dark = dark)
        } ?: return@LaunchedEffect
        viewer.show(spec.key, spec.json)
    }
    DesktopTheme(dark) {
        Column(Modifier.fillMaxSize()) {
            TopBar(onAdd = { url -> scope.launch { model.add(url) } }, busy = model.progress != null)
            model.progress?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
            }
            model.message?.let { msg ->
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(msg, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSecondaryContainer)
                    IconButton(onClick = { model.message = null }) { Icon(Icons.Filled.Close, "إغلاق") }
                }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxSize()) {
                Sidebar(model, Modifier.width(320.dp).fillMaxHeight())
                VerticalDivider()
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    // العارض مكوّن AWT من Chromium، يُضمَّن كما هو
                    SwingPanel(factory = { viewer.component }, modifier = Modifier.fillMaxSize())
                    if (model.file == null) {
                        Text(
                            if (model.state.repos.isEmpty()) "أضف مستودعاً برابطه في الأعلى، ثم اختر ملفاً." else "اختر ملفاً من القائمة.",
                            Modifier.align(Alignment.Center),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    viewer.ui.error?.let { Text(it, Modifier.align(Alignment.TopCenter).padding(16.dp), color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

@Composable
private fun TopBar(onAdd: (String) -> Unit, busy: Boolean) {
    var url by remember { mutableStateOf("") }
    val submit = {
        if (url.isNotBlank() && !busy) {
            onAdd(url)
            url = ""
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(APP_TITLE, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            singleLine = true,
            placeholder = { Text("رابط مستودع git، مثل https://github.com/owner/repo") },
            modifier = Modifier.width(460.dp).onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                    submit()
                    true
                } else {
                    false
                }
            },
        )
        Button(onClick = submit, enabled = !busy && url.isNotBlank()) { Text("استنساخ") }
    }
}

@Composable
private fun Sidebar(model: DesktopModel, modifier: Modifier) {
    Column(modifier.onPreviewKeyEvent { e ->
        // Alt+↑: المجلد الأعلى، كزرّه
        if (e.type == KeyEventType.KeyDown && e.isAltPressed && e.key == Key.DirectionUp) {
            model.up()
            true
        } else {
            false
        }
    }) {
        Text("المستودعات", Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall)
        LazyColumn(Modifier.fillMaxWidth().weight(0.35f)) {
            items(model.state.repos, key = { it.id }) { r ->
                val selected = r.id == model.selectedId
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.background)
                        .clickable { model.select(r.id) }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Inventory2, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            r.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            style = LocalTextStyle.current.copy(textDirection = directionOf(r.name)),
                        )
                        Text(
                            r.branch,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = directionOf(r.branch)),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (selected) IconButton(onClick = { model.remove(r.id) }) { Icon(Icons.Filled.Delete, "حذف المستودع") }
                }
            }
        }
        HorizontalDivider()
        val entry = model.selected
        if (entry != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = model::up, enabled = model.dir.isNotEmpty()) { Icon(Icons.Filled.ArrowUpward, "المجلد الأعلى (Alt+↑)") }
                val crumbs = listOf(entry.name).plus(model.dir.split('/').filter { it.isNotEmpty() }).joinToString(" / ")
                Text(
                    crumbs,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge.copy(textDirection = directionOf(crumbs)),
                )
            }
            LazyColumn(Modifier.fillMaxWidth().weight(0.65f)) {
                items(model.entries, key = { it.path }) { e ->
                    val shown = model.file?.path == e.path
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (shown) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background)
                            .clickable { model.enter(e) }
                            .padding(horizontal = 16.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(if (e.kind == EntryKind.DIR) Icons.Filled.Folder else Icons.AutoMirrored.Filled.InsertDriveFile, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            e.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = LocalTextStyle.current.copy(textDirection = directionOf(e.name)),
                        )
                    }
                }
            }
        }
    }
}
