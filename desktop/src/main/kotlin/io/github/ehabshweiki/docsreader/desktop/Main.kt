package io.github.ehabshweiki.docsreader.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.NewReleases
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.ehabshweiki.docsreader.core.EntryKind
import io.github.ehabshweiki.docsreader.core.CommentMarks
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.SentIndex
import io.github.ehabshweiki.docsreader.core.NoteSelection
import io.github.ehabshweiki.docsreader.core.ThemeMode
import io.github.ehabshweiki.docsreader.core.UpdateRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.system.exitProcess

const val APP_TITLE = "قارئ التوثيق RTL"

/** خاصية Compose التي تختار أين تُرسم القوائم والنوافذ المنبثقة. */
const val LAYERS_PROPERTY = "compose.layers.type"

/**
 * القوائم والنوافذ المنبثقة (الإعدادات، والتصدير، وقائمة الملاحظات) نوافذ مستقلة فوق العارض: في ويندوز
 * يُرسم Chromium في نافذة أصلية تغطي ما يُرسم على لوحة Compose نفسها. قيمة مَن يشغّل التطبيق (-D) تبقى.
 */
fun popupsAboveTheBrowser() {
    if (System.getProperty(LAYERS_PROPERTY).isNullOrBlank()) System.setProperty(LAYERS_PROPERTY, "WINDOW")
}

fun main(args: Array<String>) {
    popupsAboveTheBrowser()
    val base = DesktopDirs.current()
    if (args.firstOrNull() == "--smoke") {
        exitProcess(Smoke.run(args.drop(1), base))
    }
    // Chromium قبل أول نافذة: في لينكس يبدأ قبل AWT، وفي أول تشغيل تُفكّ ملفاته
    val cef = Chromium.init(base) { state, percent -> println("Chromium: $state ${if (percent >= 0) "${percent.toInt()}%" else ""}") }
    application {
        val model = remember { DesktopModel(base) }
        val viewer = remember { ChromiumViewer(cef, model) }
        val scope = rememberCoroutineScope()
        val tray = rememberTrayState()
        val icon = rememberAppIcon()
        var visible by remember { mutableStateOf(true) }
        // أُخبر بالبقاء في منطقة الإشعارات مرة في كل تشغيل
        var toldTray by remember { mutableStateOf(false) }
        val background = model.state.settings.background
        // التحديث في الخلفية: إغلاق النافذة يُبقي التطبيق في منطقة الإشعارات ليفحص في موعده
        val inTray = background.enabled && isTraySupported
        val quit = {
            viewer.close()
            Chromium.dispose()
            exitApplication()
        }
        val show = {
            visible = true
            scope.launch { model.background.openNotice() }
        }
        if (inTray || !visible) {
            Tray(
                icon = icon,
                state = tray,
                tooltip = APP_TITLE,
                // نقرة مزدوجة على الأيقونة، أو نقرة على الإشعار: النافذة، وما تغيّر
                onAction = { show() },
                menu = {
                    Item("فتح النافذة", onClick = { visible = true })
                    Item("التحديث الآن", enabled = !model.background.checking, onClick = {
                        scope.launch { model.background.check(force = true)?.let { tray.sendNotification(Notification(DesktopBackground.title(it), DesktopBackground.text(it))) } }
                    })
                    Separator()
                    Item("خروج", onClick = quit)
                },
            )
        }
        // الفحص في موعده ما دام التطبيق يعمل؛ يبدأ من جديد إذا تغيّر الإعداد
        LaunchedEffect(background) {
            model.background.run(background) { notice ->
                if (inTray) tray.sendNotification(Notification(DesktopBackground.title(notice), DesktopBackground.text(notice)))
                model.say(DesktopBackground.title(notice), "عرض") { scope.launch { model.background.openNotice() } }
            }
        }
        Window(
            onCloseRequest = {
                if (inTray) {
                    visible = false
                    if (!toldTray) {
                        toldTray = true
                        tray.sendNotification(Notification(APP_TITLE, "باقٍ في منطقة الإشعارات ليفحص المستودعات في موعدها. «خروج» من قائمة أيقونته يغلقه."))
                    }
                } else {
                    quit()
                }
            },
            visible = visible,
            title = APP_TITLE,
            icon = icon,
            state = rememberWindowState(size = DpSize(1280.dp, 840.dp)),
        ) {
            // النافذة تعود من منطقة الإشعارات أمام غيرها
            LaunchedEffect(visible) {
                if (visible) {
                    window.toFront()
                    window.requestFocus()
                }
            }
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
    // الموضع المعروض (ملف أو مقارنة) يُبنى طلبه خارج خيط الواجهة (قراءة من git) ثم يُعرض
    var settingsOpen by remember { mutableStateOf(false) }
    var exportOpen by remember { mutableStateOf(false) }
    var accountOpen by remember { mutableStateOf(false) }
    // صفحة Issue أو Pull Request: تُقرأ من GitHub عند فتحها، وتُرسم من جديد كلما قُرئت
    val issue = model.location as? Location.Issue
    val issueView = issue?.let { model.github.view(it) }
    var replying by remember(issue) { mutableStateOf(false) }
    LaunchedEffect(issue) { issue?.let { model.github.loadItem(it.repoId, it.number) } }
    LaunchedEffect(model.location, model.revision, model.state.settings, dark, issueView?.readAt, issueView?.error) {
        val loc = model.location ?: return@LaunchedEffect
        // المستودع مستودع الموضع المعروض: قد يكون تبويباً لمستودع غير المختار في القائمة
        val entry = model.state.repo(loc.repoId) ?: return@LaunchedEffect
        val repo = model.repoForId(entry.id) ?: return@LaunchedEffect
        val scrollY = model.tab?.current?.scrollY ?: 0
        val spec = withContext(Dispatchers.IO) {
            if (loc is Location.Issue) {
                val view = model.github.view(loc)
                val text = view?.let { DesktopGitHub.page(it, entry) } ?: DesktopGitHub.waiting(loc, view?.error)
                DesktopRequests.document(model.state, entry, repo, "#${loc.number}", text, (view?.readAt ?: 0).toString(), scrollY, dark)
            } else {
                DesktopRequests.build(model.state, entry, repo, loc, scrollY, dark, model.localFiles(entry.id))
            }
        }
        if (spec == null) {
            viewer.ui.error = "الملف غير موجود في هذه النسخة."
            return@LaunchedEffect
        }
        viewer.show(spec.key, spec.json)
        model.shown(spec)
    }
    // سطر من البحث في النص يُفتح والبحث فيه جارٍ: شريط البحث يظهر بالاستعلام نفسه
    LaunchedEffect(model.location) {
        (model.location as? Location.File)?.find?.takeIf { it.isNotBlank() }?.let {
            viewer.ui.findQuery = it
            viewer.ui.findOpen = true
        }
    }
    LaunchedEffect(viewer.ui.findOpen) { if (!viewer.ui.findOpen) viewer.findClear() }
    // ───── الملاحظات السريعة: تُرسم على عباراتها بعد كل رسم، وكلما تغيّرت أو تغيّر ما يُرسم منها ─────
    val fileNotes = model.fileNotes
    val noteFilter = model.state.settings.noteFilter
    // «ملاحظات هذا الملف»: كلها في اللوحة، لا ملاحظات ما نُقر فقط
    var allNotesOpen by remember(model.location) { mutableStateOf(false) }
    LaunchedEffect(viewer.ui.renderCount, fileNotes, noteFilter, model.notable) {
        if (viewer.ui.loading || !model.notable) return@LaunchedEffect
        val list = withContext(Dispatchers.IO) { model.placeNotes(fileNotes) } ?: return@LaunchedEffect
        viewer.setNotes(list, noteFilter.name.lowercase())
    }
    fun closeNotes() {
        viewer.ui.tappedNotes = emptyList()
        allNotesOpen = false
        viewer.focusNotes(emptyList())
    }
    // ───── التعليقات: علاماتها على المعروض بعد كل رسم، ولوحتها بجانب العارض ─────
    val cu = remember(model.location) { CommentUi() }
    val cm = model.comments
    val commentRepo = model.location?.repoId
    val commentPath = model.shownPath
    val fileRemote = cm.remote[commentRepo].orEmpty().filter { it.path == commentPath }
    val fileComments = if (commentRepo == null || commentPath == null) emptyList() else CommentMarks.own(cm.all, fileRemote, commentRepo, commentPath)
    // ما انتظر الإرسال من تشغيل سابق يُرسل
    LaunchedEffect(Unit) { cm.resume() }
    // الخروج من وضع التعليق بأي طريق ينهي إضافة العنصر
    LaunchedEffect(viewer.ui.commentMode) { if (!viewer.ui.commentMode) cu.addingTo = null }
    // تعليقات الـ commit المعروض تُقرأ من GitHub مرة (بصمت إن لم يكن اتصال)
    LaunchedEffect(model.shownCommit, model.state.account?.login, model.notable) {
        val c = model.shownCommit ?: return@LaunchedEffect
        if (model.notable && commentRepo != null) cm.readCommit(commentRepo, c)
    }
    LaunchedEffect(viewer.ui.renderCount, fileComments, fileRemote, model.notable) {
        val repoId = commentRepo ?: return@LaunchedEffect
        val path = commentPath ?: return@LaunchedEffect
        val commit = model.shownCommit ?: return@LaunchedEffect
        if (viewer.ui.loading || !model.notable) return@LaunchedEffect
        val sentIndex = SentIndex(cm.all.filter { it.repoId == repoId })
        val (placedRemote, placed, placedParts) = withContext(Dispatchers.IO) {
            // كل عنصر إضافي علامة مستقلة تُتبَّع كما يُتبَّع التعليق، ونقرها يفتح التعليق نفسه
            val parts = CommentMarks.parts(fileComments)
            Triple(cm.placeRemote(repoId, path, commit), cm.place(repoId, path, commit, fileComments), cm.place(repoId, path, commit, parts))
        }
        cu.remoteMarks = placedRemote
        cu.marks = placed
        cu.outdated = (fileComments.size - placed.size) + (fileRemote.map { it.thread }.toSet().size - placedRemote.size)
        viewer.setComments(CommentMarks.viewerList(placedRemote, placed + placedParts, sentIndex))
    }
    val commentOpen = model.location != null && (viewer.ui.commentMode || cu.editing != null || cu.replying != null || viewer.ui.tappedComments.isNotEmpty())
    // ملاحظة جديدة على العبارة المحدَّدة: تبقى مظلَّلة في العارض حتى تُحفظ أو تُلغى
    fun startNote() {
        val sel = viewer.ui.noteSelection ?: return
        val key = model.startNote(sel) ?: return
        viewer.ui.tappedNotes = emptyList()
        allNotesOpen = false
        viewer.holdNoteSelection(key)
    }
    DesktopTheme(dark) {
        Column(Modifier.fillMaxSize().onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            // F5: تحديث المستودع المختار
            if (e.key == Key.F5) {
                scope.launch { model.update() }
                return@onPreviewKeyEvent true
            }
            // F7 وShift+F7: التغيير التالي والسابق في المقارنة (والعارض يفعل مثلها حين يكون التركيز فيه)
            if (e.key == Key.F7 && model.location is Location.Diff) {
                viewer.gotoChange(if (e.isShiftPressed) -1 else 1)
                return@onPreviewKeyEvent true
            }
            // Ctrl+F: البحث في الملف؛ Ctrl+T وCtrl+W: تبويب جديد وإغلاقه؛ Ctrl+Tab: التبويب التالي
            if (e.isCtrlPressed) {
                when (e.key) {
                    Key.F -> { if (model.location != null) viewer.ui.findOpen = true; return@onPreviewKeyEvent true }
                    Key.T -> { model.location?.let(model::openInNewTab); return@onPreviewKeyEvent true }
                    Key.W -> { model.tab?.let { model.closeTab(it.id) }; return@onPreviewKeyEvent true }
                    Key.Tab -> { model.stepTab(if (e.isShiftPressed) -1 else 1); return@onPreviewKeyEvent true }
                    else -> {}
                }
            }
            // Alt+← وAlt+→: الرجوع والتقدّم، كالمتصفح (حين لا يكون التركيز في العارض)
            if (!e.isAltPressed) return@onPreviewKeyEvent false
            when (e.key) {
                Key.DirectionLeft -> { model.back(); true }
                Key.DirectionRight -> { model.forward(); true }
                else -> false
            }
        }) {
            TopBar(onAdd = { url -> scope.launch { model.add(url) } }, busy = model.progress != null, onSettings = { settingsOpen = true }) {
                AccountButton(model) { accountOpen = true }
            }
            if (settingsOpen) SettingsDialog(model.state.settings, model::updateSettings) { settingsOpen = false }
            if (accountOpen) AccountDialog(model) { accountOpen = false }
            if (exportOpen) ExportDialog(model, viewer) { exportOpen = false }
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
                    // زر الرسالة: «تراجع» بعد حذف، و«إرسال» بعد حفظ تعليق، وما شابه
                    model.messageAction?.let { a ->
                        TextButton(onClick = {
                            model.message = null
                            a.run()
                        }) { Text(a.label) }
                    }
                    IconButton(onClick = { model.message = null }) { Icon(Icons.Filled.Close, "إغلاق") }
                }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxSize()) {
                Sidebar(model, onOpenAccount = { accountOpen = true }, Modifier.width(320.dp).fillMaxHeight())
                VerticalDivider()
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    TabStrip(model)
                    if (issue != null) IssueBar(model, issue, replying) { replying = true }
                    else ViewerBar(
                        model,
                        viewer.ui.stats,
                        change = viewer.ui.changeIndex to viewer.ui.changeTotal,
                        onChange = viewer::gotoChange,
                        onExport = { exportOpen = true },
                        selection = viewer.ui.noteSelection,
                        onNote = ::startNote,
                        onAllNotes = {
                            viewer.ui.tappedNotes = emptyList()
                            viewer.ui.tappedComments = emptyList()
                            allNotesOpen = true
                        },
                        commentMode = viewer.ui.commentMode,
                        onComment = {
                            val on = !viewer.ui.commentMode
                            if (on) {
                                // لوحة واحدة بجانب العارض: الكتابة تغلق ما نُقر من ملاحظات وتعليقات
                                closeNotes()
                                viewer.ui.tappedComments = emptyList()
                                cu.editing = null
                                cu.replying = null
                            }
                            viewer.setCommentMode(on)
                        },
                    )
                    Banners(model)
                    if (viewer.ui.findOpen && model.location != null) {
                        FindBar(viewer, model.state.settings.searchOptions) { o -> model.updateSettings { it.copy(searchOptions = o) } }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        // العارض مكوّن AWT من Chromium، يُضمَّن كما هو
                        SwingPanel(factory = { viewer.component }, modifier = Modifier.fillMaxSize())
                        if (model.location == null) {
                            Text(
                                if (model.state.repos.isEmpty()) "أضف مستودعاً برابطه في الأعلى، ثم اختر ملفاً." else "اختر ملفاً من القائمة.",
                                Modifier.align(Alignment.Center),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        viewer.ui.error?.let { Text(it, Modifier.align(Alignment.TopCenter).padding(16.dp), color = MaterialTheme.colorScheme.error) }
                    }
                }
                if (issue != null && replying) {
                    VerticalDivider()
                    ReplyPane(model, issue, onOpenAccount = { accountOpen = true }, onClose = { replying = false }, Modifier.width(380.dp).fillMaxHeight())
                }
                if (model.showHistory && model.location != null && issue == null) {
                    VerticalDivider()
                    HistoryPane(model, Modifier.width(340.dp).fillMaxHeight())
                }
                // لوحة التعليق: كتابة تعليق أو ردّ، أو ما على كتلة نُقرت شارتها
                if (commentOpen) {
                    VerticalDivider()
                    CommentPane(model, viewer, cu, onOpenAccount = { accountOpen = true }, Modifier.width(380.dp).fillMaxHeight())
                }
                // لوحة الملاحظات: تُكتب فيها ملاحظة، أو تُعرض ملاحظات ما نُقر في العارض أو الملف كله
                else if (model.location != null && (model.noteDraft != null || allNotesOpen || viewer.ui.tappedNotes.isNotEmpty())) {
                    VerticalDivider()
                    NotesPane(model, viewer, allNotesOpen, onClose = ::closeNotes, Modifier.width(360.dp).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun TopBar(onAdd: (String) -> Unit, busy: Boolean, onSettings: () -> Unit, account: @Composable () -> Unit) {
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
        account()
        IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "الإعدادات") }
    }
}

@Composable
private fun Sidebar(model: DesktopModel, onOpenAccount: () -> Unit, modifier: Modifier) {
    val scope = rememberCoroutineScope()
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
                        .clickable {
                            model.select(r.id)
                            model.markSeen(r.id)
                        }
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
                        // جاءه في الخلفية جديد لم يُفتح بعد
                        r.lastUpdate?.takeIf { it.unseen && it.changedFiles > 0 }?.let { u ->
                            Text(
                                "جديد: تغيّر " + fileCount(u.changedFiles),
                                maxLines = 1,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    if (selected) {
                        IconButton(onClick = { scope.launch { model.update() } }, enabled = model.progress == null) { Icon(Icons.Filled.Refresh, "تحديث (F5)") }
                        IconButton(onClick = { model.remove(r.id) }) { Icon(Icons.Filled.Delete, "حذف المستودع") }
                    }
                }
            }
        }
        HorizontalDivider()
        val entry = model.selected
        if (entry != null) {
            // مستودع على GitHub: ملفاته، أو الـ Issues، أو الـ Pull Requests، أو ملفات Pull Request مفتوح
            PaneChips(model)
            when (model.github.paneFor(entry)) {
                DesktopGitHub.Pane.ISSUES, DesktopGitHub.Pane.PULLS -> {
                    ItemsPane(model, Modifier.fillMaxWidth().weight(0.65f))
                    return@Column
                }
                DesktopGitHub.Pane.CHANGES -> {
                    PullFilesPane(model, Modifier.fillMaxWidth().weight(0.65f))
                    return@Column
                }
                DesktopGitHub.Pane.COMMENTS -> {
                    CommentsPane(model, onOpenAccount, Modifier.fillMaxWidth().weight(0.65f))
                    return@Column
                }
                DesktopGitHub.Pane.UPDATE -> {
                    UpdateFilesPane(model, Modifier.fillMaxWidth().weight(0.65f))
                    return@Column
                }
                DesktopGitHub.Pane.FILES -> {}
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = model::up, enabled = model.dir.isNotEmpty() && !model.treeMode) { Icon(Icons.Filled.ArrowUpward, "المجلد الأعلى (Alt+↑)") }
                val crumbs = listOf(entry.name).plus(model.dir.split('/').filter { it.isNotEmpty() }).joinToString(" / ")
                Text(
                    crumbs,
                    Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge.copy(textDirection = directionOf(crumbs)),
                )
                IconButton(onClick = { model.setTreeMode(!model.treeMode) }) {
                    Icon(if (model.treeMode) Icons.AutoMirrored.Filled.List else Icons.Filled.AccountTree, if (model.treeMode) "قائمة المجلد" else "شجرة الملفات")
                }
                IconButton(onClick = { chooseLocalFiles().takeIf { it.isNotEmpty() }?.let { scope.launch { model.addLocal(it) } } }) {
                    Icon(Icons.AutoMirrored.Filled.NoteAdd, "إضافة ملفات محلية… (خارج git، إلى المجلد المفتوح)")
                }
            }
            SearchBox(model)
            // ما تغيّر في آخر تحديث، كزرّه أعلى جذر المستودع في أندرويد
            model.lastUpdateOf(entry)?.takeIf { model.query.isBlank() && (model.dir.isEmpty() || model.treeMode) }?.let { u ->
                UpdateRow(u) { scope.launch { model.openUpdate(entry.id) } }
            }
            if (model.query.isNotBlank()) {
                SearchResults(model, Modifier.fillMaxWidth().weight(0.65f))
                return@Column
            }
            if (model.treeMode) {
                FileTreePane(model, Modifier.fillMaxWidth().weight(0.65f))
                return@Column
            }
            val ctrl = ctrlPressed()
            LazyColumn(Modifier.fillMaxWidth().weight(0.65f)) {
                items(model.localEntries.filter { it.isDir }, key = { "ld:" + it.path }) { e -> LocalEntryRow(model, e) }
                items(model.entries, key = { it.path }) { e ->
                    val shown = model.shownPath == e.path && (model.location as? Location.File)?.local != true
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (shown) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background)
                            .clickable { if (e.kind == EntryKind.FILE && ctrl() && model.comparing == null) model.openFileInNewTab(e.path) else model.enter(e) }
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
                items(model.localEntries.filter { !it.isDir }, key = { "lf:" + it.path }) { e -> LocalEntryRow(model, e) }
            }
        }
    }
}

/** «تغيّر N في آخر تحديث» وتاريخه وأعداد سطوره؛ بخط عريض إن جاء في الخلفية ولم يُفتح بعد. */
@Composable
private fun UpdateRow(u: UpdateRecord, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.NewReleases, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(
            (if (u.unseen) "جديد: " else "") + "تغيّر ${fileCount(u.changedFiles)} في آخر تحديث · " + ltr(formatTime(u.at / 1000)),
            Modifier.weight(1f),
            maxLines = 2,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = if (u.unseen) FontWeight.Bold else FontWeight.Normal,
        )
        if (u.added != null && u.removed != null) {
            Text(ltr("+${u.added} −${u.removed}"), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal val DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())

/** تاريخ بثوانٍ منذ 1970 ([seconds]) أو بأجزاء الألف منها. */
fun formatTime(seconds: Long): String = DATE.format(Instant.ofEpochSecond(seconds))

/**
 * ما فوق العارض: الرجوع والتقدّم، وما يُعرض، وأعداد التغييرات، ثم أفعال الملف أو المقارنة. حين يضيق
 * العارض (لوحة السجلّ أو الملاحظات بجانبه، أو نافذة صغيرة) تنزل الأفعال إلى صف ثانٍ، فيبقى اسم الملف ظاهراً.
 */
@Composable
private fun ViewerBar(
    model: DesktopModel,
    stats: DiffStats?,
    change: Pair<Int, Int>,
    onChange: (Int) -> Unit,
    onExport: () -> Unit,
    selection: NoteSelection?,
    onNote: () -> Unit,
    onAllNotes: () -> Unit,
    commentMode: Boolean,
    onComment: () -> Unit,
) {
    val loc = model.location ?: return
    val title = when (loc) {
        is Location.File -> loc.path
        is Location.Diff -> loc.path
        else -> ""
    }
    val sub = when (loc) {
        is Location.File -> if (loc.local) DesktopModel.LOCAL_BADGE else loc.rev?.let { "نسخة ${it.take(7)}" }
        is Location.Diff -> "مقارنة مع: " + (loc.baseLabel ?: loc.baseRev?.take(7) ?: "لا أصل (ملف جديد)")
        else -> null
    }
    val nav: @Composable () -> Unit = {
        IconButton(onClick = model::back, enabled = model.tab?.canGoBack == true) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع (Alt+←)") }
        IconButton(onClick = model::forward, enabled = model.tab?.canGoForward == true) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "تقدّم (Alt+→)") }
    }
    val heading: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.padding(horizontal = 4.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall.copy(textDirection = directionOf(title)))
            sub?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    val actions: @Composable () -> Unit = {
        if (loc is Location.Diff) {
            stats?.let { Text("+${it.added}  ~${it.modified}  −${it.removed}", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false) }
            // التنقل بين التغييرات: إلى الكلمات التي تغيّرت نفسها، وترتيب الحالي منها
            IconButton(onClick = { onChange(-1) }) { Icon(Icons.Filled.KeyboardArrowUp, "التغيير السابق (Shift+F7)") }
            if (change.second > 0) Text(if (change.first >= 0) "${change.first + 1}/${change.second}" else "${change.second}", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            IconButton(onClick = { onChange(1) }) { Icon(Icons.Filled.KeyboardArrowDown, "التغيير التالي (F7)") }
            if (loc.files) TextButton(onClick = model::swap) { Text("تبديل الجهتين", maxLines = 1, softWrap = false) }
            TextButton(onClick = { model.navigate(Location.File(loc.repoId, loc.path, loc.rev)) }) { Text("عرض الملف", maxLines = 1, softWrap = false) }
        }
        if (loc is Location.File) TextButton(onClick = model::startCompare) { Text("مقارنة مع ملف آخر…", maxLines = 1, softWrap = false) }
        // الملف المحلي خارج git: لا سجلّ له
        if (!(loc is Location.File && loc.local)) {
            TextButton(onClick = model::toggleHistory) { Text(if (model.showHistory) "إخفاء السجلّ" else "السجلّ", maxLines = 1, softWrap = false) }
        }
        // ملاحظة سريعة على العبارة المظلَّلة في العارض، وقائمة ما يُرسم من الملاحظات
        if (model.notable) {
            // وضع التعليق: نقرة على فقرة أو سطر تختاره للتعليق (يُرسل إلى GitHub لمستودع عليه)
            if (commentMode) {
                Button(onClick = onComment) { Text("إنهاء التعليق", maxLines = 1, softWrap = false) }
            } else {
                TextButton(onClick = onComment) {
                    Icon(Icons.Outlined.AddComment, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("تعليق", maxLines = 1, softWrap = false)
                }
            }
            TextButton(onClick = onNote, enabled = selection != null && model.noteDraft == null) {
                Icon(Icons.AutoMirrored.Outlined.StickyNote2, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(noteButtonLabel(selection), maxLines = 1, softWrap = false)
            }
            NotesMenu(model, onAllNotes)
        }
        IconButton(onClick = onExport, enabled = model.canExport) { Icon(Icons.Filled.SaveAlt, "تصدير صفحة HTML…") }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= VIEWER_BAR_ONE_ROW) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                nav()
                heading(Modifier.weight(1f))
                actions()
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    nav()
                    heading(Modifier.weight(1f))
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) { actions() }
            }
        }
    }
    HorizontalDivider()
}

/** أقل عرض للعارض تتّسع فيه أفعال شريطه في صف واحد مع اسم الملف. */
private val VIEWER_BAR_ONE_ROW = 900.dp

/** أشرطة فوق العارض: اختيار الملف الآخر لمقارنة ملفين، و«تغيّر منذ آخر قراءة». */
@Composable
private fun Banners(model: DesktopModel) {
    model.comparing?.let { side ->
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "اختر من القائمة الملف الذي تقارن به «${side.path.substringAfterLast('/')}»",
                Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            TextButton(onClick = model::cancelCompare) { Text("إلغاء") }
        }
    }
    model.sinceRead?.let { mark ->
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer).padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "تغيّر منذ آخر قراءة لك (${DATE.format(Instant.ofEpochMilli(mark.at))})",
                Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            TextButton(onClick = model::showSinceRead) { Text("عرض التغييرات") }
            IconButton(onClick = model::dismissSinceRead) { Icon(Icons.Filled.Close, "إغلاق") }
        }
    }
}

/** سجلّ الملف المعروض: لمسة على commit تعرض ما غيّره، ومعه عرض نسخته ومقارنتها بالحالية. */
@Composable
private fun HistoryPane(model: DesktopModel, modifier: Modifier) {
    Column(modifier) {
        Text("سجلّ الملف", Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall)
        if (model.history.isEmpty()) {
            Text("لا سجلّ لهذا الملف في هذه النسخة.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
        }
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(model.history, key = { _, fc -> fc.commit.id + fc.path }) { i, fc ->
                Column(Modifier.fillMaxWidth().clickable { model.historyChanges(fc) }.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Text(
                        fc.commit.shortMessage,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = directionOf(fc.commit.shortMessage)),
                    )
                    Text(
                        "${fc.commit.authorName} · ${formatTime(fc.commit.time)} · ${fc.commit.shortId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val older = model.history.getOrNull(i + 1)
                    if (older != null && older.path != fc.path) {
                        Text("كان اسمه ${older.path}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                    }
                    Row {
                        TextButton(onClick = { model.historyChanges(fc) }) { Text("مقارنة مع السابقة") }
                        TextButton(onClick = { model.historyVersion(fc) }) { Text("عرض") }
                        if (i > 0) TextButton(onClick = { model.historyWithCurrent(fc) }) { Text("مع الحالية") }
                    }
                }
                HorizontalDivider()
            }
        }
    }
}
