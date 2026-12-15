package io.github.ehabshweiki.docsreader

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.ehabshweiki.docsreader.core.AppState
import io.github.ehabshweiki.docsreader.core.Comment
import io.github.ehabshweiki.docsreader.core.CommentFetcher
import io.github.ehabshweiki.docsreader.core.CommentLines
import io.github.ehabshweiki.docsreader.core.CommentMark
import io.github.ehabshweiki.docsreader.core.CommentPlacement
import io.github.ehabshweiki.docsreader.core.CommentSender
import io.github.ehabshweiki.docsreader.core.CommentTarget
import io.github.ehabshweiki.docsreader.core.CompareSide
import io.github.ehabshweiki.docsreader.core.FileCompare
import io.github.ehabshweiki.docsreader.core.FileHistory
import io.github.ehabshweiki.docsreader.core.SendFailure
import io.github.ehabshweiki.docsreader.core.Sent
import io.github.ehabshweiki.docsreader.core.LineRange
import io.github.ehabshweiki.docsreader.core.GitCredentials
import io.github.ehabshweiki.docsreader.core.GitErrorKind
import io.github.ehabshweiki.docsreader.core.DevicePoll
import io.github.ehabshweiki.docsreader.core.GitHubApi
import io.github.ehabshweiki.docsreader.core.GitHubAuth
import io.github.ehabshweiki.docsreader.core.GitHubEndpoints
import io.github.ehabshweiki.docsreader.core.GitHubErrorKind
import io.github.ehabshweiki.docsreader.core.GitHubException
import io.github.ehabshweiki.docsreader.core.GitRepo
import io.github.ehabshweiki.docsreader.core.GitHubItem
import io.github.ehabshweiki.docsreader.core.GitHubLinks
import io.github.ehabshweiki.docsreader.core.ItemEntry
import io.github.ehabshweiki.docsreader.core.withGit
import io.github.ehabshweiki.docsreader.core.LocalFiles
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.PathType
import io.github.ehabshweiki.docsreader.core.Reachable
import io.github.ehabshweiki.docsreader.core.Part
import io.github.ehabshweiki.docsreader.core.Note
import io.github.ehabshweiki.docsreader.core.NotePlace
import io.github.ehabshweiki.docsreader.core.NotePlacement
import io.github.ehabshweiki.docsreader.core.RemoteComment
import io.github.ehabshweiki.docsreader.core.RemoteIdentity
import io.github.ehabshweiki.docsreader.core.RepoFolders
import io.github.ehabshweiki.docsreader.core.RemoteMark
import io.github.ehabshweiki.docsreader.core.RemotePlacement
import io.github.ehabshweiki.docsreader.core.RemoteThread
import io.github.ehabshweiki.docsreader.core.RepoEntry
import io.github.ehabshweiki.docsreader.core.RepoSort
import io.github.ehabshweiki.docsreader.core.RepoSorting
import io.github.ehabshweiki.docsreader.core.ReviewRead
import io.github.ehabshweiki.docsreader.core.Tab
import io.github.ehabshweiki.docsreader.core.TableWidths
import io.github.ehabshweiki.docsreader.core.TextDirection
import io.github.ehabshweiki.docsreader.core.TokenSet
import io.github.ehabshweiki.docsreader.core.ViewSettings
import io.github.ehabshweiki.docsreader.core.Workspace
import io.github.ehabshweiki.docsreader.core.gitErrorKind
import io.github.ehabshweiki.docsreader.core.normalizeRepoUrl
import io.github.ehabshweiki.docsreader.background.UpdateNotifications
import io.github.ehabshweiki.docsreader.background.UpdateSchedule
import io.github.ehabshweiki.docsreader.data.Progress
import io.github.ehabshweiki.docsreader.data.ProgressReporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class OpKind { CLONE, FETCH }

/**
 * نتيجة آخر قراءة لتعليقات GitHub: الـ Pull Request المفتوح للفرع (null إن لم يكن له) وعدد تعليقات المراجعة،
 * وعدد تعليقات الـ commits (null إن فشلت قراءتها).
 */
data class ReadSummary(
    val branch: String,
    val pull: Int?,
    val reviewComments: Int,
    val commitComments: Int?,
    val at: Long,
    /** تعليقات المحادثة العامة للـ Pull Request؛ null إن تعذّرت قراءتها. */
    val conversation: Int? = null,
    /** الـ Issues المربوطة بسطر؛ null إن تعذّرت قراءتها (مثلاً الـ Issues مطفأة في المستودع). */
    val issues: Int? = null,
)

data class Operation(val kind: OpKind, val progress: Progress = Progress(), val reporter: ProgressReporter? = null)

sealed interface SignInState {
    data object Idle : SignInState
    data object Checking : SignInState

    /** ينتظر أن يكتب المستخدم [userCode] في الصفحة [uri] على GitHub. */
    data class Device(val userCode: String, val uri: String) : SignInState
    data class Failed(val text: String) : SignInState
}

/** مستودعات حساب GitHub كما تُعرض في شاشة الإضافة. */
sealed interface AccountRepos {
    /** لم تُقرأ بعد، أو لا دخول. */
    data object None : AccountRepos
    data object Loading : AccountRepos
    data class Loaded(val reachable: Reachable) : AccountRepos
    data class Failed(val text: String) : AccountRepos
}

/** قائمة رابط ضُغط عليه مطوّلاً في العارض: موضع في المستودع ([location])، أو عنوان خارجي ([url]). */
data class LinkMenu(val tabId: String, val location: Location? = null, val url: String? = null)

/** قائمة Issues أو Pull Requests كما قُرئت: عناصرها، وآخر صفحة قُرئت، وهل بعدها صفحة. */
data class ItemsView(
    val items: List<GitHubItem> = emptyList(),
    val page: Int = 0,
    val more: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
)

/** Issue أو Pull Request كما قُرئ مع محادثته، ووقت قراءته (يتغيّر فيُعاد عرضه). */
data class ItemView(
    val item: GitHubItem? = null,
    val entries: List<ItemEntry> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val readAt: Long = 0,
)

/** رسالة قصيرة أسفل الشاشة، مع إجراء اختياري. */
data class UiMessage(val text: String, val actionLabel: String? = null, val action: (() -> Unit)? = null)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val docs = app as DocsApp
    val repos get() = docs.repos

    // الحالة المشتركة في العملية (يكتب فيها التحديث في الخلفية أيضاً)
    private val _state = docs.state.also { it.update(::sanitize) }
    val state: StateFlow<AppState> = _state

    private val _operations = MutableStateFlow<Map<String, Operation>>(emptyMap())
    val operations: StateFlow<Map<String, Operation>> = _operations

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<UiMessage> = _messages

    /** روابط خارجية يفتحها النشاط في المتصفح. */
    private val _external = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val external: SharedFlow<String> = _external

    /**
     * ملف بدأ منه المستخدم مقارنة ملفين ([FileCompare])، ينتظر أن يختار الآخر من شجرة مستودعه: لمسة
     * ملف فيها تفتح المقارنة. لا يُحفظ، ويُلغى بالخروج من شجرة ذلك المستودع.
     */
    private val _comparePick = MutableStateFlow<CompareSide?>(null)
    val comparePick: StateFlow<CompareSide?> = _comparePick

    /** قائمة رابط ضُغط عليه مطوّلاً في العارض (بدل فتحه في تبويب جديد مباشرة). */
    private val _linkMenu = MutableStateFlow<LinkMenu?>(null)
    val linkMenu: StateFlow<LinkMenu?> = _linkMenu

    /** رابط مستودع وصل بالمشاركة، لتعبئة نافذة الإضافة. */
    val addRepoPrefill = MutableStateFlow<String?>(null)

    private val _signIn = MutableStateFlow<SignInState>(SignInState.Idle)
    val signIn: StateFlow<SignInState> = _signIn

    private val _accountRepos = MutableStateFlow<AccountRepos>(AccountRepos.None)
    val accountRepos: StateFlow<AccountRepos> = _accountRepos
    private var accountReposJob: Job? = null

    /** تعليقات المستخدم المحفوظة على الجهاز (comments.json)، الأقدم أولاً. */
    private val _comments = MutableStateFlow(docs.comments.load())
    val comments: StateFlow<List<Comment>> = _comments

    /** الملاحظات السريعة (notes.json): على الجهاز وحده، لا تُرسَل. */
    private val _notes = MutableStateFlow(docs.notes.load())
    val notes: StateFlow<List<Note>> = _notes

    /** تعليقات قُرئت من GitHub، لكل مستودع (remote-comments.json): تبقى للقراءة بلا اتصال. */
    private val _remote = MutableStateFlow(docs.remoteComments.load())
    val remoteComments: StateFlow<Map<String, List<RemoteComment>>> = _remote

    private val _readSummary = MutableStateFlow<Map<String, ReadSummary>>(emptyMap())
    /** ماذا قُرئ من GitHub في آخر قراءة لكل مستودع (لا يُحفظ). */
    val readSummary: StateFlow<Map<String, ReadSummary>> = _readSummary

    /** ما قُرئت تعليقاته من الـ commits في هذا التشغيل ("repoId sha"): يُقرأ كل منها مرة، ومن جديد بعد كل تحديث. */
    private val commitsRead: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** معرّفات التعليقات التي تُرسَل في هذه اللحظة. */
    private val _sending = MutableStateFlow<Set<String>>(emptySet())
    val sending: StateFlow<Set<String>> = _sending

    // إرسال واحد في كل مرة: الطابور يُقرأ من جديد بعد كل تعليق
    private val sendLock = Mutex()

    private val connectivity: ConnectivityManager? = app.getSystemService(ConnectivityManager::class.java)

    /** عند عودة الاتصال (وعند بدء التطبيق إن وُجد اتصال): يُرسَل ما ينتظر في الطابور. */
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (_comments.value.any { it.queued }) flushQueue()
        }
    }

    /** عناوين GitHub: الحقيقية دائماً في نسخة الإصدار. */
    val endpoints: GitHubEndpoints get() = docs.endpoints

    /** معرّف تطبيق GitHub لتسجيل الدخول، أو null إن لم يُهيَّأ هذا البناء له. */
    private val clientId: String? get() = docs.clientId

    val canSignInWithGitHub: Boolean get() = clientId != null

    // جلسة واحدة في العملية مع التحديث في الخلفية (DocsApp.session)
    private val session get() = docs.session

    private var deviceJob: Job? = null

    /** موضع التمرير لكل تبويب: يُحدَّث كثيراً، فيُحفظ خارج الحالة ويُدمج عند التنقل أو الحفظ. */
    private val scrolls = ConcurrentHashMap<String, Int>()

    init {
        // استنساخ لم يكتمل (أُغلق التطبيق أثناءه) لا يُستأنف: نحذفه ليُضاف من جديد
        val unfinished = _state.value.repos.filter { it.lastFetchedAt == null }
        if (unfinished.isNotEmpty()) _state.update { s -> s.copy(repos = s.repos - unfinished.toSet()) }
        repos.register(_state.value.repos)
        val startedAt = System.currentTimeMillis()
        viewModelScope.launch(Dispatchers.IO) { repos.removeOrphans(startedAt) }
        viewModelScope.launch(Dispatchers.IO) {
            // حساب في الحالة بلا رمز يُفتح (نسخة احتياطية على جهاز آخر، مفتاح مُسح): يُطلب الدخول من جديد
            if (_state.value.account != null && !session.signedIn()) {
                _state.update { it.copy(account = null) }
                message(str(R.string.sign_in_again), str(R.string.sign_in)) { navigate(Location.Settings) }
            }
        }
        @OptIn(FlowPreview::class)
        viewModelScope.launch(Dispatchers.IO) {
            _state.drop(1).debounce(400).collect { docs.store.save(withScrolls(it)) }
        }
        // التعليقات تُكتب فور تغيّرها وبالترتيب: نص كتبه المستخدم لا ينتظر
        viewModelScope.launch(Dispatchers.IO) {
            _comments.drop(1).collect { docs.comments.save(it) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            _remote.drop(1).collect { docs.remoteComments.save(it) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            _notes.drop(1).collect { docs.notes.save(it) }
        }
        // اختيار الملف الثاني للمقارنة يجري في شجرة مستودعه: الخروج منها إلى غيرها يلغيه
        viewModelScope.launch {
            _state.map { it.workspace.activeTab?.location }.distinctUntilChanged().collect { l ->
                val p = _comparePick.value ?: return@collect
                if (l !is Location.Dir || l.repoId != p.repoId) _comparePick.value = null
            }
        }
        runCatching { connectivity?.registerDefaultNetworkCallback(networkCallback) }
        // الجدولة تبقى بعد إعادة التشغيل، وتُصحَّح هنا إن اختلفت عن الإعداد (نسخة احتياطية مستعادة مثلاً)
        UpdateSchedule.apply(app, _state.value.settings.background)
    }

    override fun onCleared() {
        runCatching { connectivity?.unregisterNetworkCallback(networkCallback) }
    }

    private fun str(@StringRes id: Int, vararg args: Any): String = getApplication<Application>().getString(id, *args)

    /** رسالة قصيرة أسفل الشاشة من نص في الموارد (لما تفعله الشاشات بنفسها، كالتصدير). */
    fun say(@StringRes id: Int) = message(str(id))

    private fun message(text: String, actionLabel: String? = null, action: (() -> Unit)? = null) {
        _messages.tryEmit(UiMessage(text, actionLabel, action))
    }

    private fun sanitize(s: AppState): AppState {
        val ids = s.repos.map { it.id }.toSet()
        // تبويبات تشير إلى مستودع محذوف تعود إلى الصفحة الرئيسية
        val tabs = s.workspace.tabs.map { t ->
            if (t.entries.any { e ->
                    val l = e.location
                    (l.repoId != null && l.repoId !in ids) || (l is Location.Folder && s.folders.none { it.id == l.folderId })
                }
            ) Tab.new(t.id, Location.Home) else t
        }
        val ws = if (tabs.isEmpty()) Workspace().open(Tab.new(newId(), Location.Home)) else s.workspace.copy(tabs = tabs, active = s.workspace.active.coerceIn(0, tabs.lastIndex))
        return s.copy(workspace = ws)
    }

    private fun withScrolls(s: AppState): AppState {
        if (scrolls.isEmpty()) return s
        return s.copy(workspace = s.workspace.copy(tabs = s.workspace.tabs.map { t -> scrolls[t.id]?.let { t.withScroll(it) } ?: t }))
    }

    /** يدمج موضع التمرير المؤقت لتبويب في سجلّه قبل التنقل منه. */
    private fun flushScroll(tabId: String) {
        val y = scrolls.remove(tabId) ?: return
        _state.update { it.copy(workspace = it.workspace.update(tabId) { t -> t.withScroll(y) }) }
    }

    fun saveNow() {
        val s = withScrolls(_state.value)
        viewModelScope.launch(Dispatchers.IO) { docs.store.save(s) }
    }

    private fun newId() = UUID.randomUUID().toString().take(12)

    fun repoEntry(id: String?): RepoEntry? = _state.value.repo(id)

    // ───────── التبويبات والتنقل ─────────

    val activeTab: Tab? get() = _state.value.workspace.activeTab

    fun navigate(location: Location, newTab: Boolean = false, background: Boolean = false) {
        if (newTab) {
            val tab = Tab.new(newId(), location)
            _state.update { it.copy(workspace = it.workspace.open(tab, activate = !background)) }
            if (background) {
                message(str(R.string.opened_in_new_tab), str(R.string.open)) { selectTab(tab.id) }
            }
            return
        }
        val tab = activeTab ?: return navigate(location, newTab = true)
        flushScroll(tab.id)
        _state.update { it.copy(workspace = it.workspace.update(tab.id) { t -> t.push(location) }) }
        markOpened(location.repoId)
    }

    private var lastOpenedRepo: String? = null

    /**
     * يسجّل أن المستودع فُتح الآن، لترتيب «آخر فتح». الفتح المتتابع للمستودع نفسه لا يعيد الكتابة
     * (وإلا حُفظت الحالة عند كل تنقل داخله) إلا إن مضت خمس دقائق على آخر تسجيل.
     */
    private fun markOpened(repoId: String?) {
        if (repoId == null) return
        // ما جاء في الخلفية صار مرئياً: الفحص التالي يبدأ من آخره، والإشعار لا يذكره
        if (_state.value.repo(repoId)?.lastUpdate?.unseen == true) {
            updateRepo(repoId) { it.copy(lastUpdate = it.lastUpdate?.copy(unseen = false)) }
            // الإشعار يزول حين لا يبقى فيه مستودع لم يُرَ
            if (_state.value.repos.none { it.lastUpdate?.unseen == true }) UpdateNotifications.cancel(getApplication())
        }
        val now = System.currentTimeMillis()
        val last = _state.value.repo(repoId)?.lastOpenedAt
        if (repoId == lastOpenedRepo && last != null && now - last < OPENED_REFRESH_MS) return
        lastOpenedRepo = repoId
        updateRepo(repoId) { it.copy(lastOpenedAt = now) }
    }

    /** يستبدل الموضع الحالي (لتغيير خيار عرض دون إضافة خطوة في السجلّ). */
    fun replace(location: Location) {
        val tab = activeTab ?: return
        _state.update { it.copy(workspace = it.workspace.update(tab.id) { t -> t.replace(location) }) }
    }

    fun back(): Boolean {
        val tab = activeTab ?: return false
        if (!tab.canGoBack) return false
        flushScroll(tab.id)
        _state.update { it.copy(workspace = it.workspace.update(tab.id) { t -> t.back() }) }
        markOpened(activeTab?.location?.repoId)
        return true
    }

    fun forward() {
        val tab = activeTab ?: return
        flushScroll(tab.id)
        _state.update { it.copy(workspace = it.workspace.update(tab.id) { t -> t.forward() }) }
        markOpened(activeTab?.location?.repoId)
    }

    fun selectTab(id: String) {
        activeTab?.let { flushScroll(it.id) }
        _state.update { it.copy(workspace = it.workspace.select(id)) }
        markOpened(activeTab?.location?.repoId)
    }

    fun newTab(location: Location = Location.Home) = navigate(location, newTab = true)

    fun closeTab(id: String) {
        scrolls.remove(id)
        _state.update {
            var ws = it.workspace.close(id)
            if (ws.tabs.isEmpty()) ws = ws.open(Tab.new(newId(), Location.Home))
            it.copy(workspace = ws)
        }
    }

    fun setScroll(tabId: String, y: Int) {
        scrolls[tabId] = y
    }

    // ───────── الروابط من العارض ─────────

    /**
     * يفتح هدف رابط ضغطه المستخدم في العارض: ملف أو مجلد في المستودع، أو رابط خارجي. الضغط المطوّل
     * ([longPress]) يعرض قائمته ([linkMenu]) بدل فتحه.
     */
    fun openLink(tabId: String, target: JSONObject, longPress: Boolean) {
        when (target.optString("kind")) {
            "external" -> {
                val url = target.getString("url")
                // Issue أو Pull Request في المستودع نفسه: صفحته في التطبيق
                val item = itemLink(tabId, url)
                when {
                    longPress -> _linkMenu.value = LinkMenu(tabId, location = item, url = url)
                    item != null -> if (_state.value.workspace.activeTab?.id == tabId) navigate(item)
                    else -> _external.tryEmit(url)
                }
            }
            "repo" -> viewModelScope.launch {
                val tab = _state.value.workspace.tabs.firstOrNull { it.id == tabId } ?: return@launch
                val current = tab.location
                val repoId = current.repoId ?: return@launch
                val entry = repoEntry(repoId) ?: return@launch
                val currentRev = when (current) {
                    is Location.File -> current.rev
                    // مقارنة جهتها الجديدة ملف محلي: روابطه تُقرأ من رأس الفرع كما في الملف المحلي نفسه
                    is Location.Diff -> current.rev?.takeIf { it != LocalFiles.REV }
                    is Location.Dir -> current.rev
                    else -> null
                }
                val path = target.getString("path")
                val ref = target.optString("ref").takeIf { it.isNotEmpty() }
                val target2 = withContext(Dispatchers.IO) {
                    val repo = repos.get(repoId) ?: return@withContext null
                    // رابط github.com/.../blob/<ref>/...: نستخدم ذلك المرجع إن وُجد محلياً
                    val rev = when {
                        ref == null -> currentRev
                        ref == entry.branch -> null
                        repo.resolveCommit(ref) != null -> ref
                        else -> currentRev
                    }
                    val anchor = target.optString("anchor").takeIf { it.isNotEmpty() }
                    val line = target.optInt("line", -1).takeIf { it > 0 }
                    val lineEnd = target.optInt("lineEnd", -1).takeIf { it > 0 }
                    when (repo.pathType(rev ?: entry.branch, path)) {
                        PathType.DIR -> Location.Dir(repoId, path, rev)
                        PathType.FILE -> Location.File(repoId, path, rev, anchor = anchor, line = line, lineEnd = lineEnd)
                        // ليس في git: ملف محلي أُضيف باليد، على رأس الفرع وحده (لا نسخة قديمة له)
                        PathType.NONE -> repos.local(repoId)?.takeIf { rev == null }?.let { local ->
                            when {
                                local.isFile(path) -> Location.File(repoId, path, anchor = anchor, line = line, lineEnd = lineEnd, local = true)
                                local.isDir(path) -> Location.Dir(repoId, path)
                                else -> null
                            }
                        }
                    }
                }
                if (target2 == null) {
                    message(str(R.string.link_not_found, path))
                    return@launch
                }
                if (longPress) _linkMenu.value = LinkMenu(tabId, location = target2)
                else if (_state.value.workspace.activeTab?.id == tabId) navigate(target2)
            }
        }
    }

    fun closeLinkMenu() {
        _linkMenu.value = null
    }

    // ───────── الـ Issues والـ Pull Requests ─────────

    private val _itemLists = MutableStateFlow<Map<Location.Issues, ItemsView>>(emptyMap())
    val itemLists: StateFlow<Map<Location.Issues, ItemsView>> = _itemLists

    private val _items = MutableStateFlow<Map<String, ItemView>>(emptyMap())
    val items: StateFlow<Map<String, ItemView>> = _items

    fun itemKey(repoId: String, number: Int) = "$repoId#$number"

    /** المستودع على GitHub (أو على الخادم الوهمي في نسخة الاختبار): له Issues وPull Requests. */
    fun onGitHub(entry: RepoEntry): Boolean = entry.remote != null && GitCredentials.forUrl(entry.url, "-", endpoints) != null

    /** أساس صفحات GitHub في المتصفح. */
    val gitHubWeb: String get() = endpoints.loginBase

    /** يطلب من GitHub بحساب المستخدم إن دخل، وإلا بلا رمز (المستودعات العامة، بحدّ أدنى من الطلبات). */
    private fun <T> withGitHubOrPublic(block: (GitHubApi) -> T): Result<T> =
        withGitHub(block) ?: runCatching { block(GitHubApi("", endpoints)) }

    private fun itemsError(e: Throwable?): String {
        val g = e as? GitHubException
        val signedIn = _state.value.account != null
        return when {
            g == null -> str(R.string.error_generic, e?.message ?: e?.javaClass?.simpleName.orEmpty())
            g.status == 410 -> str(R.string.gh_issues_disabled)
            g.kind == GitHubErrorKind.NETWORK -> str(R.string.error_network)
            g.kind == GitHubErrorKind.RATE_LIMITED -> str(if (signedIn) R.string.error_rate_limited else R.string.gh_limited_sign_in)
            g.kind == GitHubErrorKind.NOT_FOUND || g.kind == GitHubErrorKind.FORBIDDEN || g.kind == GitHubErrorKind.UNAUTHORIZED ->
                str(if (signedIn) R.string.gh_no_access else R.string.gh_sign_in_to_read)
            else -> str(R.string.error_generic, g.message.orEmpty())
        }
    }

    /** يقرأ أول صفحة من القائمة (أو التالية بـ [more]). ما قُرئ يبقى حتى يُطلب من جديد ([force]). */
    fun loadItems(loc: Location.Issues, more: Boolean = false, force: Boolean = false) {
        val entry = repoEntry(loc.repoId) ?: return
        val remote = entry.remote ?: return
        val now = _itemLists.value[loc]
        if (now?.loading == true) return
        if (!more && !force && now != null && now.error == null) return
        val page = if (more) (now?.page ?: 0) + 1 else 1
        _itemLists.update { it + (loc to (if (more) now ?: ItemsView() else ItemsView()).copy(loading = true, error = null)) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { withGitHubOrPublic { it.items(remote, loc.pulls, loc.closed, loc.query, page) } }
            _itemLists.update { all ->
                val before = if (more) all[loc] ?: ItemsView() else ItemsView()
                all + (loc to result.fold(
                    { p -> ItemsView((before.items + p.items).distinctBy { it.number }, page, p.more) },
                    { e -> before.copy(loading = false, error = itemsError(e)) },
                ))
            }
        }
    }

    /** يقرأ Issue أو Pull Request ومحادثته. */
    fun loadItem(repoId: String, number: Int, force: Boolean = false) {
        val entry = repoEntry(repoId) ?: return
        val remote = entry.remote ?: return
        val key = itemKey(repoId, number)
        val now = _items.value[key]
        if (now?.loading == true) return
        if (!force && now?.item != null && now.error == null) return
        _items.update { it + (key to (now ?: ItemView()).copy(loading = true, error = null)) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                withGitHubOrPublic { api -> api.item(remote, number).let { item -> item to api.conversation(remote, item) } }
            }
            _items.update { all ->
                val before = all[key] ?: ItemView()
                all + (key to result.fold(
                    { (item, entries) -> ItemView(item, entries, readAt = System.currentTimeMillis()) },
                    { e -> before.copy(loading = false, error = itemsError(e)) },
                ))
            }
        }
    }

    /** يكتب تعليقاً في محادثة Issue أو Pull Request بحساب المستخدم، ثم يقرؤها من جديد. [done] بالنجاح أو الفشل. */
    fun replyToItem(repoId: String, number: Int, body: String, done: (Boolean) -> Unit) {
        val entry = repoEntry(repoId) ?: return
        val remote = entry.remote ?: return
        if (_state.value.account == null) {
            message(str(R.string.gh_sign_in_to_reply), str(R.string.sign_in)) { navigate(Location.Settings) }
            done(false)
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { withGitHub { it.createIssueComment(remote, number, body.trim()) } }
            when {
                result == null -> done(false)
                result.isSuccess -> {
                    done(true)
                    message(str(R.string.gh_reply_sent))
                    loadItem(repoId, number, force = true)
                }
                else -> {
                    done(false)
                    message(itemsError(result.exceptionOrNull()))
                }
            }
        }
    }

    /**
     * ملفات Pull Request مقارنةً في التطبيق: يجلب فرعه (`refs/pull/<n>/head`، ولو من مستودع آخر) ثم يفتح
     * الملفات المتغيرة بين نقطة تفرّعه وآخر commit فيه، كما يعرضها GitHub.
     */
    fun openPullFiles(repoId: String, item: GitHubItem) {
        val entry = repoEntry(repoId) ?: return
        if (_operations.value.containsKey(repoId)) return
        val reporter = ProgressReporter { p -> updateOp(repoId) { it.copy(progress = p) } }
        _operations.update { it + (repoId to Operation(OpKind.FETCH, reporter = reporter)) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val repo = repos.get(repoId) ?: error("repository not found")
                    repos.exclusive(repoId) {
                        withGit(entry.url) { repo.fetchPull(item.number, listOfNotNull(item.baseSha, item.base), it) }
                    }
                }
            }
            _operations.update { it - repoId }
            result.onSuccess { range ->
                if (range == null) message(str(R.string.gh_pull_not_found, item.number))
                else navigate(Location.Changes(repoId, range.first.name, range.second.name, "#${item.number} ${item.title}"))
            }.onFailure { e -> if (!reporter.cancelled) reportGitFailure(e, entry.url) }
        }
    }

    /** رابط إلى Issue أو Pull Request في المستودع المعروض نفسه: يُفتح في التطبيق. */
    private fun itemLink(tabId: String, url: String): Location.Issue? {
        val tab = _state.value.workspace.tabs.firstOrNull { it.id == tabId } ?: return null
        val entry = tab.location.repoId?.let(::repoEntry) ?: return null
        if (!onGitHub(entry)) return null
        val number = GitHubLinks.item(url, entry.remote) ?: return null
        return Location.Issue(entry.id, number)
    }

    // ───────── مقارنة ملفين ─────────

    /**
     * يبدأ مقارنة [side] بملف آخر يختاره المستخدم من شجرة المستودع. من ملف مفتوح ([browse]) تُفتح
     * أولاً شجرة مجلده بنسخته؛ ومن الشجرة يبقى حيث هو.
     */
    fun startComparePick(side: CompareSide, browse: Boolean = false) {
        if (browse) navigate(Location.Dir(side.repoId, side.path.substringBeforeLast('/', ""), side.rev))
        _comparePick.value = side
    }

    fun cancelComparePick() {
        _comparePick.value = null
    }

    /** يكمل المقارنة التي بدأت بـ [startComparePick] بالملف [other]: الملف الأول جهتها الجديدة، و[other] أصلها. */
    fun finishComparePick(other: CompareSide, newTab: Boolean = false) {
        val first = _comparePick.value ?: return
        val entry = repoEntry(first.repoId) ?: return
        val d = FileCompare.diff(first, other, entry.branch)
        if (d == null) {
            message(str(R.string.compare_same_file))
            return
        }
        _comparePick.value = null
        navigate(d, newTab = newTab, background = newTab)
    }

    /** يفتح مقارنة [main] بـ [other] مباشرة (من قائمة رابط في العارض). */
    fun compareFiles(main: CompareSide, other: CompareSide) {
        val entry = repoEntry(main.repoId) ?: return
        FileCompare.diff(main, other, entry.branch)?.let { navigate(it) } ?: message(str(R.string.compare_same_file))
    }

    /** يبدّل جهتي مقارنة ملفين في موضعها (لا خطوة جديدة في السجلّ). */
    fun swapCompare(d: Location.Diff) {
        val entry = repoEntry(d.repoId) ?: return
        FileCompare.swap(d, entry.branch)?.let(::replace)
    }

    fun brokenAnchor(anchor: String) = message(str(R.string.anchor_not_found, anchor))

    // ───────── المستودعات ─────────

    fun addRepo(rawUrl: String, branch: String?, shallow: Boolean) {
        val url = normalizeRepoUrl(rawUrl)
        if (_state.value.repos.any { normalizeRepoUrl(it.url).equals(url, ignoreCase = true) }) {
            message(str(R.string.repo_exists))
            return
        }
        val id = newId()
        val remote = RemoteIdentity.parse(url)
        // فُتحت الإضافة من داخل مجلد: يُضاف المستودع إليه
        val into = activeTab?.takeIf { it.location == Location.AddRepo && it.canGoBack }
            ?.let { t -> t.entries[t.index - 1].location as? Location.Folder }?.folderId
            ?.takeIf { f -> _state.value.folders.any { it.id == f } }
        val entry = RepoEntry(
            id = id,
            name = remote?.name ?: url.substringAfterLast('/').removeSuffix(".git"),
            url = url,
            branch = branch?.takeIf { it.isNotBlank() }?.trim().orEmpty(),
            dirName = id,
            shallow = shallow,
            addedAt = System.currentTimeMillis(),
            remote = remote,
            folder = into,
        )
        _state.update { it.copy(repos = it.repos + entry) }
        repos.register(_state.value.repos)
        val reporter = ProgressReporter { p -> updateOp(id) { it.copy(progress = p) } }
        _operations.update { it + (id to Operation(OpKind.CLONE, reporter = reporter)) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val repo = withGit(url) { repos.clone(entry, entry.branch.ifEmpty { null }, reporter, it) }
                    repo.defaultBranch() ?: repo.branches().firstOrNull().orEmpty()
                }
            }
            _operations.update { it - id }
            result.onSuccess { def ->
                updateRepo(id) { it.copy(branch = it.branch.ifEmpty { def }, lastFetchedAt = System.currentTimeMillis()) }
                readComments(id)
                val tab = activeTab
                // من القائمة التي أُضيف إليها (الرئيسية أو مجلده) يُفتح المستودع الجديد
                if (tab?.location == Location.Home || (into != null && tab?.location == Location.Folder(into))) navigate(Location.Dir(id))
            }.onFailure { e ->
                _state.update { s -> s.copy(repos = s.repos.filterNot { it.id == id }) }
                repos.register(_state.value.repos)
                if (!reporter.cancelled) reportGitFailure(e, url) else message(str(R.string.cancelled))
            }
        }
    }

    /** يترك شاشة الإضافة: إلى ما قبلها، أو إلى قائمة المستودعات إن فُتحت في تبويب وحدها. */
    fun leaveAddRepo() {
        if (!back()) replace(Location.Home)
    }

    /**
     * يقرأ من GitHub المستودعات التي يصل إليها الدخول. تبقى القائمة المقروءة إلى أن يُطلب تحديثها
     * ([force]) أو يتغيّر الحساب.
     */
    fun loadAccountRepos(force: Boolean = false) {
        val account = _state.value.account ?: return
        val now = _accountRepos.value
        if (now == AccountRepos.Loading || (!force && now is AccountRepos.Loaded)) return
        _accountRepos.value = AccountRepos.Loading
        accountReposJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { withGitHub { it.reachable(account.viaApp) } }
            // null: الدخول انتهى أثناء الطلب، وقيل ذلك في رسالته
            val failure = result?.exceptionOrNull() as? Exception
            _accountRepos.value = when {
                result == null -> AccountRepos.None
                failure == null -> AccountRepos.Loaded(result.getOrThrow())
                (failure as? GitHubException)?.kind == GitHubErrorKind.UNAUTHORIZED -> {
                    signedOutByGitHub()
                    AccountRepos.None
                }
                (failure as? GitHubException)?.kind == GitHubErrorKind.NETWORK -> AccountRepos.Failed(str(R.string.error_network))
                (failure as? GitHubException)?.kind == GitHubErrorKind.RATE_LIMITED -> AccountRepos.Failed(str(R.string.error_rate_limited))
                else -> AccountRepos.Failed(str(R.string.account_repos_failed, failure.message ?: failure.javaClass.simpleName))
            }
        }
    }

    /** صفحة GitHub التي يختار فيها المستخدم المستودعات التي يراها التطبيق. */
    val chooseReposUrl: String
        get() = DebugHooks.appSlug(getApplication())?.let { "${endpoints.loginBase}/apps/$it/installations/new" }
            ?: "${endpoints.loginBase}/settings/installations"

    fun cancelOperation(id: String) {
        _operations.value[id]?.reporter?.cancelled = true
    }

    private fun updateOp(id: String, f: (Operation) -> Operation) {
        _operations.update { ops -> ops[id]?.let { ops + (id to f(it)) } ?: ops }
    }

    private fun updateRepo(id: String, f: (RepoEntry) -> RepoEntry) {
        _state.update { s -> s.copy(repos = s.repos.map { if (it.id == id) f(it) else it }) }
    }

    fun fetch(id: String, quiet: Boolean = false) {
        val entry = repoEntry(id) ?: return
        if (_operations.value.containsKey(id)) return
        val reporter = ProgressReporter { p -> updateOp(id) { it.copy(progress = p) } }
        _operations.update { it + (id to Operation(OpKind.FETCH, reporter = reporter)) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val repo = repos.get(id) ?: error("repository not found")
                    // لا يجلب التحديث في الخلفية في المستودع نفسه في الأثناء
                    repos.exclusive(id) {
                        val updates = withGit(entry.url) { repo.fetch(credentials = it, monitor = reporter) }
                        // ما جاء في الخلفية ولم يُرَ يُضَمّ إلى هذا التحديث، ويراه المستخدم الآن في الرسالة
                        repo.updateRecord(updates, entry.branch, repoEntry(id)?.lastUpdate, System.currentTimeMillis(), unseen = false)
                    }
                }
            }
            _operations.update { it - id }
            result.onSuccess { record ->
                updateRepo(id) { it.copy(lastFetchedAt = System.currentTimeMillis(), lastUpdate = record ?: it.lastUpdate) }
                // التحديث يجلب أيضاً ما كُتب على GitHub من تعليقات
                readComments(id)
                if (record == null) {
                    if (!quiet) message("${entry.name}: ${str(R.string.up_to_date)}")
                } else {
                    message(str(R.string.updated_files, entry.name, record.changedFiles), str(R.string.view_changes)) {
                        navigate(Location.Changes(id, record.fromRev, record.toRev, entry.name))
                    }
                }
            }.onFailure { e -> if (!reporter.cancelled) reportGitFailure(e, entry.url) }
        }
    }

    fun fetchAll() = _state.value.repos.forEach { fetch(it.id, quiet = true) }

    // ───────── مجلدات المستودعات ─────────

    /** ينشئ مجلداً (أو يجد الموجود بالاسم نفسه)، وينقل إليه [moveRepo] إن أُعطي. يعيد معرّفه، أو null لاسم فارغ. */
    fun createFolder(name: String, moveRepo: String? = null): String? {
        val newId = newId()
        val now = System.currentTimeMillis()
        var folder: String? = null
        _state.update { s ->
            val (created, id) = RepoFolders.create(s, newId, name, now)
            folder = id
            if (moveRepo != null && id != null) RepoFolders.move(created, moveRepo, id) else created
        }
        return folder
    }

    fun renameFolder(id: String, name: String) = _state.update { RepoFolders.rename(it, id, name) }

    /** يزيل المجلد وحده: مستودعاته تعود إلى المستوى الأعلى. والتبويب المفتوح عليه يعود خطوة. */
    fun deleteFolder(id: String) {
        _state.update { RepoFolders.delete(it, id) }
        if (activeTab?.location == Location.Folder(id) && !back()) replace(Location.Home)
    }

    fun moveRepo(repoId: String, folderId: String?) = _state.update { RepoFolders.move(it, repoId, folderId) }

    fun fetchFolder(folderId: String) = _state.value.repos.filter { it.folder == folderId }.forEach { fetch(it.id, quiet = true) }

    fun deleteRepo(id: String) {
        val entry = repoEntry(id) ?: return
        _state.update { s ->
            val ws = s.workspace.tabs.filter { t -> t.entries.any { it.location.repoId == id } }
                .fold(s.workspace) { w, t -> w.close(t.id) }
            s.copy(
                repos = s.repos.filterNot { it.id == id },
                workspace = if (ws.tabs.isEmpty()) ws.open(Tab.new(newId(), Location.Home)) else ws,
                readMarks = s.readMarks.filterKeys { !it.startsWith("$id\u0000") },
                directions = s.directions.filterKeys { !it.startsWith("$id\u0000") },
                tableWidths = s.tableWidths.filterKeys { !it.startsWith("$id\u0000") },
            )
        }
        _comments.update { list -> list.filterNot { it.repoId == id } }
        _notes.update { list -> list.filterNot { it.repoId == id } }
        _remote.update { it - id }
        viewModelScope.launch(Dispatchers.IO) {
            repos.delete(entry)
            repos.register(_state.value.repos)
        }
    }

    fun switchBranch(id: String, branch: String) {
        updateRepo(id) { it.copy(branch = branch, lastUpdate = null) }
        // تعليقات المراجعة تخص الـ Pull Request الخاص بالفرع السابق
        _remote.update { all -> all[id]?.let { list -> all + (id to list.filter { it.target != CommentTarget.REVIEW }) } ?: all }
        readComments(id)
    }

    /** يشرح فشل استنساخ أو تحديث بما يستطيع المستخدم فعله: الاتصال، أو تسجيل الدخول، أو صلاحيات الرمز. */
    private suspend fun reportGitFailure(e: Throwable, url: String) {
        val kind = gitErrorKind(e)
        val onGitHub = GitCredentials.forUrl(url, "-", endpoints) != null
        val openAccount: () -> Unit = { navigate(Location.Settings) }
        when {
            kind == GitErrorKind.NETWORK -> message(str(R.string.error_network))
            kind == GitErrorKind.OTHER -> message(str(R.string.error_generic, e.message ?: e.javaClass.simpleName))
            !onGitHub -> message(str(if (kind == GitErrorKind.AUTH) R.string.error_auth_other_host else R.string.error_not_found))
            _state.value.account == null -> message(str(R.string.error_sign_in_needed), str(R.string.sign_in), openAccount)
            // GitHub يجيب «غير موجود» أو «غير مصرّح» للحالتين: نسأله هل الرمز نفسه ما زال مقبولاً
            tokenRejected() -> signedOutByGitHub()
            // دخول تطبيق GitHub يصل إلى ما اختاره المستخدم فقط: يُدلّ على صفحة الاختيار
            _state.value.account?.viaApp == true -> message(str(R.string.error_not_chosen), str(R.string.choose_repos)) { openUrl(chooseReposUrl) }
            else -> message(str(R.string.error_no_access), str(R.string.github_account), openAccount)
        }
    }

    // ───────── حساب GitHub ─────────

    /** رمز الحساب الآن. قد يتصل بـ GitHub ليجدّده: يُستدعى خارج الخيط الرئيسي. */
    private fun token(): String? {
        val token = session.token()
        // رمز التجديد رُفض: الحساب خرج دون طلب المستخدم
        if (token == null && session.lapsed) signedOutByGitHub()
        return token
    }

    /** GitHub لم يعد يقبل الدخول (رمز ملصوق انتهى أو أُلغي، أو إذن سُحب): يخرج الحساب ويُقال مرة واحدة. */
    private fun signedOutByGitHub() {
        if (_state.value.account == null) return
        val lapsed = session.lapsed
        signOut()
        message(str(if (lapsed) R.string.sign_in_lapsed else R.string.token_rejected), str(R.string.sign_in)) { navigate(Location.Settings) }
    }

    /**
     * ينفّذ طلباً إلى GitHub برمز الحساب. رمز رُفض قبل موعده يُجدَّد ويُعاد الطلب مرة واحدة.
     * null إن لم يكن دخول. يُستدعى خارج الخيط الرئيسي.
     */
    private fun <T> withGitHub(block: (GitHubApi) -> T): Result<T>? {
        val token = token() ?: return null
        val first = runCatching { block(GitHubApi(token, endpoints)) }
        if ((first.exceptionOrNull() as? GitHubException)?.kind != GitHubErrorKind.UNAUTHORIZED) return first
        val fresh = session.renewAfterRejection(token) ?: return first
        return runCatching { block(GitHubApi(fresh, endpoints)) }
    }

    /**
     * ينفّذ استنساخاً أو تحديثاً ببيانات الدخول لعنوان المستودع: للمستودعات على GitHub فقط، وعبر https.
     * رمز رُفض قبل موعده يُجدَّد وتُعاد العملية مرة واحدة. يُستدعى خارج الخيط الرئيسي.
     */
    private fun <T> withGit(url: String, block: (GitCredentials?) -> T): T = session.withGit(url, endpoints, token(), block)

    private suspend fun tokenRejected(): Boolean = withContext(Dispatchers.IO) {
        val result = withGitHub { it.user() } ?: return@withContext true
        (result.exceptionOrNull() as? GitHubException)?.kind == GitHubErrorKind.UNAUTHORIZED
    }

    /** يتحقق من رمز وصول شخصي عند GitHub، ثم يحفظه مشفَّراً ويسجّل الحساب. */
    fun signIn(rawToken: String) {
        val token = rawToken.trim()
        if (token.isEmpty() || _signIn.value != SignInState.Idle && _signIn.value !is SignInState.Failed) return
        _signIn.value = SignInState.Checking
        viewModelScope.launch { finishSignIn(TokenSet(token), viaApp = false) }
    }

    /**
     * تسجيل الدخول بتطبيق GitHub: يُطلب رمز قصير يكتبه المستخدم على GitHub في متصفحه، ثم يُسأل GitHub
     * إلى أن يأذن. التطبيق لا يرى كلمة المرور، ولا سرّ فيه (docs/adr/0006-github-app-sign-in.md).
     */
    fun signInWithGitHub() {
        val id = clientId ?: return
        if (_signIn.value != SignInState.Idle && _signIn.value !is SignInState.Failed) return
        _signIn.value = SignInState.Checking
        deviceJob = viewModelScope.launch {
            val auth = GitHubAuth(id, endpoints)
            val code = withContext(Dispatchers.IO) { runCatching { auth.start() } }.getOrElse { e ->
                _signIn.value = SignInState.Failed(signInError(e))
                return@launch
            }
            _signIn.value = SignInState.Device(code.userCode, code.verificationUri)
            var interval = code.interval
            while (true) {
                delay(interval * 1000L)
                if (System.currentTimeMillis() >= code.expiresAt) {
                    _signIn.value = SignInState.Failed(str(R.string.device_expired))
                    return@launch
                }
                val poll = withContext(Dispatchers.IO) { runCatching { auth.poll(code) } }.getOrElse { e ->
                    // انقطاع عابر والمستخدم في المتصفح: يُعاد السؤال إلى أن تنتهي مهلة الرمز
                    if ((e as? GitHubException)?.kind == GitHubErrorKind.NETWORK) return@getOrElse DevicePoll.Pending
                    _signIn.value = SignInState.Failed(signInError(e))
                    return@launch
                }
                when (poll) {
                    DevicePoll.Pending -> Unit
                    is DevicePoll.SlowDown -> interval = poll.interval
                    DevicePoll.Denied -> {
                        _signIn.value = SignInState.Failed(str(R.string.device_denied))
                        return@launch
                    }
                    DevicePoll.Expired -> {
                        _signIn.value = SignInState.Failed(str(R.string.device_expired))
                        return@launch
                    }
                    is DevicePoll.Granted -> {
                        _signIn.value = SignInState.Checking
                        finishSignIn(poll.tokens, viaApp = true)
                        return@launch
                    }
                }
            }
        }
    }

    /** يترك طلب الدخول الجاري: الرمز المعروض يبطل وحده بعد مهلته. */
    fun cancelSignIn() {
        deviceJob?.cancel()
        deviceJob = null
        if (_signIn.value is SignInState.Device || _signIn.value == SignInState.Checking) _signIn.value = SignInState.Idle
    }

    private suspend fun finishSignIn(tokens: TokenSet, viaApp: Boolean) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val account = GitHubApi(tokens.access, endpoints).user()
                session.set(tokens)
                // رمز التطبيق يتجدد وحده: موعد انتهائه (8 ساعات) لا يهم المستخدم
                if (viaApp) account.copy(viaApp = true, tokenExpiresAt = null) else account
            }
        }
        result.onSuccess { account ->
            _state.update { it.copy(account = account) }
            _signIn.value = SignInState.Idle
            _accountRepos.value = AccountRepos.None
            message(str(R.string.signed_in_as, account.login))
            // بعد الدخول يُسأل المستخدم عن المستودع: شاشة الإضافة تعرض مستودعات حسابه
            if (activeTab?.location != Location.AddRepo) navigate(Location.AddRepo)
            // ما طُلب إرساله قبل الدخول (أو قبل انتهاء الرمز السابق) يُرسَل الآن
            flushQueue()
            _state.value.repos.forEach { readComments(it.id) }
        }.onFailure { e -> _signIn.value = SignInState.Failed(signInError(e, pasted = !viaApp)) }
    }

    private fun signInError(e: Throwable, pasted: Boolean = false): String = when ((e as? GitHubException)?.kind) {
        GitHubErrorKind.UNAUTHORIZED -> str(if (pasted) R.string.token_not_accepted else R.string.token_rejected)
        GitHubErrorKind.NETWORK -> str(R.string.error_network)
        GitHubErrorKind.RATE_LIMITED -> str(R.string.error_rate_limited)
        // التطبيق المسجَّل على GitHub غير مهيأ: لا يصلحه المستخدم، فيُدلّ على الطريق الآخر
        GitHubErrorKind.FORBIDDEN -> if (pasted) str(R.string.error_generic, e.message.orEmpty()) else str(R.string.sign_in_not_set_up, e.message.orEmpty().substringBefore(':'))
        else -> str(R.string.error_generic, e.message ?: e.javaClass.simpleName)
    }

    fun clearSignInError() {
        if (_signIn.value is SignInState.Failed) _signIn.value = SignInState.Idle
    }

    /** يحذف الرمز من الجهاز. المستودعات المستنسخة تبقى للقراءة، وتحديث الخاص منها يطلب الدخول. */
    fun signOut() {
        _state.update { it.copy(account = null) }
        accountReposJob?.cancel()
        _accountRepos.value = AccountRepos.None
        viewModelScope.launch(Dispatchers.IO) { session.clear() }
    }

    fun openUrl(url: String) {
        _external.tryEmit(url)
    }

    // ───────── التعليقات ─────────

    fun newCommentId(): String = newId()

    /** يحفظ تعليقاً جديداً، أو يستبدل تعليقاً بالمعرّف نفسه بعد تعديله. */
    fun saveComment(comment: Comment) {
        val isNew = _comments.value.none { it.id == comment.id }
        _comments.update { list -> if (isNew) list + comment else list.map { if (it.id == comment.id) comment else it } }
        val text = str(if (isNew) R.string.comment_saved else R.string.comment_updated)
        if (canSend(comment.repoId) && !comment.queued) message(text, str(R.string.send)) { sendComments(listOf(comment.id)) } else message(text)
    }

    /**
     * يضيف عنصراً إلى تعليق محفوظ. الرسالة تعرض «تراجع» تعيد التعليق كما كان، ما دام لم يُعدَّل بعدها:
     * عنصر أُضيف بلمسة خطأ لا يحتاج فتح التعليق وإزالته.
     */
    fun addElement(id: String, part: Part) {
        val before = _comments.value.firstOrNull { it.id == id } ?: return
        val after = before.copy(more = before.more + part, updatedAt = System.currentTimeMillis())
        _comments.update { list -> list.map { if (it.id == id) after else it } }
        message(str(R.string.comment_element_added), str(R.string.undo)) {
            _comments.update { list -> list.map { if (it.id == id && it == after) before else it } }
        }
    }

    /** يحذف التعليق من الجهاز. ما أُرسل منه يبقى على GitHub. */
    fun deleteComment(id: String) {
        val index = _comments.value.indexOfFirst { it.id == id }
        if (index < 0) return
        val removed = _comments.value[index]
        _comments.update { list -> list.filterNot { it.id == id } }
        message(str(if (removed.isSent) R.string.comment_removed_sent else R.string.comment_deleted), str(R.string.undo)) {
            _comments.update { list -> if (list.any { it.id == id }) list else list.toMutableList().apply { add(index.coerceAtMost(size), removed) } }
        }
    }

    // ───────── الملاحظات السريعة ─────────

    /** يحفظ ملاحظة جديدة، أو يستبدل ملاحظة بالمعرّف نفسه بعد تعديلها. */
    fun saveNote(note: Note) {
        val isNew = _notes.value.none { it.id == note.id }
        _notes.update { list -> if (isNew) list + note else list.map { if (it.id == note.id) note else it } }
        message(str(if (isNew) R.string.note_saved else R.string.note_updated))
    }

    fun deleteNote(id: String) {
        val index = _notes.value.indexOfFirst { it.id == id }
        if (index < 0) return
        val removed = _notes.value[index]
        _notes.update { list -> list.filterNot { it.id == id } }
        message(str(R.string.note_deleted), str(R.string.undo)) {
            _notes.update { list -> if (list.any { it.id == id }) list else list.toMutableList().apply { add(index.coerceAtMost(size), removed) } }
        }
    }

    /** أين صارت ملاحظات ملف في نسخة [commit] منه: سطورها، أو ما حلّ محلها ليبحث العارض فيه. */
    suspend fun placeNotes(repoId: String, path: String, commit: String, notes: List<Note>): List<NotePlace> {
        if (notes.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            val git = repos.get(repoId) ?: return@withContext notes.map { NotePlace(it, null, it.more.map { null }) }
            NotePlacement.place(notes, commit) { c -> git.readFile(c, path)?.toString(Charsets.UTF_8) }
        }
    }

    // ───────── إرسال التعليقات إلى GitHub ─────────

    /** الإرسال لمستودعات GitHub وحدها (وللخادم الوهمي في نسخة debug). */
    fun canSend(repoId: String): Boolean {
        val entry = repoEntry(repoId) ?: return false
        return entry.remote != null && GitCredentials.forUrl(entry.url, "-", endpoints) != null
    }

    private fun updateComment(id: String, f: (Comment) -> Comment) {
        _comments.update { list -> list.map { if (it.id == id) f(it) else it } }
    }

    /**
     * يضع التعليقات في طابور الإرسال ويبدأ به. [asIssue] يرسلها Issue مهما كان موضعها،
     * و null يُبقي لكل تعليق ما اختير له من قبل (لزر «إرسال الكل»).
     * ما لا يُرسَل الآن لانقطاع الاتصال يبقى في الطابور ويخرج عند عودته.
     */
    fun sendComments(ids: List<String>, asIssue: Boolean? = false) {
        if (_state.value.account == null) {
            message(str(R.string.send_sign_in), str(R.string.sign_in)) { navigate(Location.Settings) }
            return
        }
        val wanted = ids.toSet()
        _comments.update { list ->
            list.map { if (it.id in wanted && !it.isSent && canSend(it.repoId)) it.copy(queued = true, asIssue = asIssue ?: it.asIssue, failure = null) else it }
        }
        flushQueue()
    }

    private fun flushQueue() {
        viewModelScope.launch {
            if (!sendLock.tryLock()) return@launch
            try {
                sendQueued()
            } finally {
                sendLock.unlock()
            }
        }
    }

    private suspend fun sendQueued() {
        val tried = HashSet<String>()
        var sentCount = 0
        var lastSent: Sent? = null
        var refused = 0
        var stopped: GitHubErrorKind? = null
        /** عدد ما أُرسل مراجعةً واحدة، ورقم الـ Pull Request. */
        var grouped = 0
        var groupedPull: Int? = null
        /** ما رُفضت مجموعته: يُرسل كل واحد وحده، ولا تُجرَّب له مجموعة أخرى. */
        val noGroup = HashSet<String>()

        /** رفض أو عطل: المؤقت يوقف الطابور وتبقى تعليقاته فيه، وغيره يُسجَّل سبباً تحت كل تعليق. */
        fun failed(error: Throwable?, ids: List<String>) {
            val github = error as? GitHubException
            when (github?.kind) {
                GitHubErrorKind.NETWORK, GitHubErrorKind.RATE_LIMITED, GitHubErrorKind.SERVER, GitHubErrorKind.UNAUTHORIZED -> stopped = github.kind
                else -> {
                    refused += ids.size
                    val failure = SendFailure(
                        github?.kind ?: GitHubErrorKind.INVALID,
                        error?.message ?: error?.javaClass?.simpleName.orEmpty(),
                        github?.status,
                        github?.requiredPermission,
                    )
                    ids.forEach { id -> updateComment(id) { it.copy(queued = false, failure = failure) } }
                }
            }
        }

        while (stopped == null) {
            val next = _comments.value.firstOrNull { it.queued && !it.isSent && it.id !in tried } ?: break
            tried += next.id
            val remote = repoEntry(next.repoId)?.takeIf { canSend(it.id) }?.remote
            if (remote == null) {
                updateComment(next.id) { it.copy(queued = false) }
                continue
            }
            // تعليقات مراجعة على الفرع نفسه والـ commit نفسه: تخرج مراجعةً واحدة، لا إشعاراً لكل تعليق
            val group = if (next.branch == null || next.replyTo != null || next.asIssue || next.id in noGroup) emptyList() else listOf(next) + _comments.value.filter {
                it.queued && !it.isSent && it.id !in tried && it.id !in noGroup && it.repoId == next.repoId && it.branch == next.branch &&
                    it.commit == next.commit && it.replyTo == null && !it.asIssue
            }
            if (group.size >= 2) {
                group.forEach { tried += it.id }
                val ids = group.map { it.id }
                _sending.update { it + ids }
                val result = withContext(Dispatchers.IO) { withGitHub { CommentSender(it, remote).sendReviewGroup(group) } }
                _sending.update { it - ids.toSet() }
                if (result == null) break
                val sentMap = result.getOrNull()
                if (sentMap != null) {
                    group.forEach { c -> updateComment(c.id) { it.copy(sent = sentMap[c.id], queued = false, failure = null) } }
                    sentCount += group.size
                    grouped += group.size
                    lastSent = sentMap.values.last()
                    groupedPull = lastSent.number
                    continue
                }
                if (result.isFailure) {
                    failed(result.exceptionOrNull(), ids)
                    continue
                }
                // لا تصلح مجموعةً (لا Pull Request مفتوح، أو سطر خارج ما غُيّر): يُرسل كل تعليق وحده فيأخذ شكله
                noGroup += ids
                ids.drop(1).forEach { tried -= it }
            }
            // بلا رمز (خرج المستخدم): يبقى الطابور كما هو إلى الدخول التالي
            _sending.update { it + next.id }
            val result = withContext(Dispatchers.IO) { withGitHub { CommentSender(it, remote).send(next) } }
            _sending.update { it - next.id }
            if (result == null) break
            val sent = result.getOrNull()
            if (sent != null) {
                updateComment(next.id) { it.copy(sent = sent, queued = false, failure = null) }
                sentCount++
                lastSent = sent
                continue
            }
            failed(result.exceptionOrNull(), listOf(next.id))
        }

        val waiting = _comments.value.count { it.queued && !it.isSent }
        val showAll: () -> Unit = { if (activeTab?.location != Location.Comments) navigate(Location.Comments) }
        val one = lastSent
        when {
            sentCount == 1 && one != null -> message(str(R.string.comments_sent_one, sentLabel(one)), str(R.string.open)) { openUrl(one.url) }
            grouped > 1 && grouped == sentCount -> message(str(R.string.comments_sent_review, grouped, groupedPull ?: 0), str(R.string.show), showAll)
            sentCount > 1 -> message(str(R.string.comments_sent_many, sentCount), str(R.string.show), showAll)
        }
        if (refused > 0) message(str(R.string.comments_refused, refused), str(R.string.show), showAll)
        when (stopped) {
            GitHubErrorKind.NETWORK -> message(str(R.string.comments_wait_network, waiting), str(R.string.show), showAll)
            GitHubErrorKind.RATE_LIMITED, GitHubErrorKind.SERVER -> message(str(R.string.comments_wait_github, waiting), str(R.string.show), showAll)
            GitHubErrorKind.UNAUTHORIZED -> signedOutByGitHub()
            else -> Unit
        }
    }

    // ───────── التعليقات الموجودة على GitHub ─────────

    private fun replaceRemote(repoId: String, drop: (RemoteComment) -> Boolean, add: List<RemoteComment>) {
        _remote.update { all -> all + (repoId to (all[repoId].orEmpty().filterNot(drop) + add)) }
    }

    /**
     * يقرأ من GitHub تعليقات المراجعة على الـ Pull Request المفتوح لفرع المستودع ومحادثته العامة، وتعليقات الـ commits،
     * والـ Issues التي ربطت سطراً في ملف. يُستدعى بعد كل تحديث للمستودع وبعد تسجيل الدخول.
     */
    private fun readComments(repoId: String) {
        val entry = repoEntry(repoId) ?: return
        val remote = entry.remote?.takeIf { canSend(repoId) } ?: return
        val login = _state.value.account?.login ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                withGitHub { api ->
                    val fetcher = CommentFetcher(api, remote)
                    // الـ commits والـ Issues لا يُسقطان قراءة المراجعة: كل منهما قد يُرفض وحده (Issues مطفأة، صلاحية ناقصة)
                    Read(fetcher.readReview(entry.branch), runCatching { fetcher.commits() }, runCatching { fetcher.issues() })
                }
            } ?: return@launch
            result.onSuccess { (review, commits, issues) ->
                // بُدّل الفرع أثناء القراءة: ما وصل يخص الفرع السابق
                if (repoEntry(repoId)?.branch != entry.branch) return@onSuccess
                val known = _remote.value[repoId].orEmpty().map { it.target to it.id }.toSet()
                replaceRemote(repoId, { it.target == CommentTarget.REVIEW }, review.comments)
                // محادثة الـ Pull Request: تُستبدل إن قُرئت (ولو فارغة، فلا يبقى ما حُذف)، وإلا يبقى المحفوظ
                review.conversation?.let { list -> replaceRemote(repoId, { c -> c.target == CommentTarget.ISSUE && c.issue == null }, list) }
                commits.onSuccess { list ->
                    commitsRead.removeAll { it.startsWith("$repoId ") }
                    list.forEach { commitsRead.add("$repoId ${it.anchor.commit}") }
                    replaceRemote(repoId, { it.target == CommentTarget.COMMIT }, list)
                }
                issues.onSuccess { list -> replaceRemote(repoId, { c -> c.target == CommentTarget.ISSUE && c.issue != null }, list) }
                val commitList = commits.getOrNull()
                val issueList = issues.getOrNull()
                _readSummary.update {
                    it + (
                        repoId to ReadSummary(
                            entry.branch, review.pull, review.comments.size, commitList?.size, System.currentTimeMillis(),
                            conversation = review.conversation?.size, issues = issueList?.count { c -> c.replyTo == null },
                        )
                        )
                }
                val all = review.comments + review.conversation.orEmpty() + commitList.orEmpty() + issueList.orEmpty()
                val fresh = all.count { (it.target to it.id) !in known && it.author != login }
                if (fresh > 0) {
                    message(str(R.string.comments_new_on_github, entry.name, fresh), str(R.string.show)) {
                        if (activeTab?.location != Location.Comments) navigate(Location.Comments)
                    }
                }
                commits.exceptionOrNull()?.let { reportCommentsReadFailure(it) }
                issues.exceptionOrNull()?.let { reportCommentsReadFailure(it) }
            }.onFailure { reportCommentsReadFailure(it) }
        }
    }

    /** ما قرأته جولة واحدة من GitHub. */
    private data class Read(val review: ReviewRead, val commits: Result<List<RemoteComment>>, val issues: Result<List<RemoteComment>>)

    private fun reportCommentsReadFailure(e: Throwable) {
        val github = e as? GitHubException
        when {
            github?.kind == GitHubErrorKind.UNAUTHORIZED -> signedOutByGitHub()
            // صلاحية ناقصة: يُقال مرة مع التحديث. انقطاع الاتصال لا يُذكر: المحفوظ يبقى معروضاً
            github?.kind == GitHubErrorKind.FORBIDDEN && github.requiredPermission != null ->
                message(str(R.string.comments_read_permission, github.requiredPermission.orEmpty()), str(R.string.github_account)) { navigate(Location.Settings) }
        }
    }

    /** تعليقات commit معروض. بصمت: القراءة بلا اتصال لا تُقاطَع برسائل. */
    fun readCommitComments(repoId: String, sha: String) {
        val entry = repoEntry(repoId) ?: return
        val remote = entry.remote?.takeIf { canSend(repoId) } ?: return
        if (_state.value.account == null) return
        val key = "$repoId $sha"
        if (!commitsRead.add(key)) return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                withGitHub { CommentFetcher(it, remote).commit(sha) }
            }
            val list = result?.getOrNull()
            if (list == null) commitsRead.remove(key)
            else replaceRemote(repoId, { it.target == CommentTarget.COMMIT && it.anchor.commit == sha }, list)
        }
    }

    /** أين تُرسم نقاشات GitHub لملف على النسخة المعروضة منه. */
    suspend fun placeRemote(repoId: String, path: String, commit: String): List<RemoteMark> {
        val threads = RemoteThread.of(_remote.value[repoId].orEmpty().filter { it.path == path })
        if (threads.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            val git = repos.get(repoId) ?: return@withContext emptyList()
            RemotePlacement.place(threads, commit) { c -> git.readFile(c, path)?.toString(Charsets.UTF_8) }
        }
    }

    /** يفتح الملف عند سطور نقاش: على الفرع الحالي إن بقيت كما هي، وإلا على نسخته، وإلا على GitHub. */
    fun openThread(repoId: String, thread: RemoteThread) {
        val entry = repoEntry(repoId) ?: return
        val root = thread.root
        // تعليق على الـ commit كله أو في محادثة Pull Request بلا رابط سطر: لا ملف يُفتح، فيُفتح على GitHub
        if (!root.onFile) return openUrl(root.url)
        viewModelScope.launch {
            val target = withContext(Dispatchers.IO) {
                val git = repos.get(entry.id) ?: return@withContext null
                val read = { c: String -> git.readFile(c, root.path)?.toString(Charsets.UTF_8) }
                val tip = runCatching { git.resolveCommit(entry.branch)?.name }.getOrNull()
                val onBranch = tip?.let { RemotePlacement.place(listOf(thread), it, read).firstOrNull()?.range }
                if (onBranch != null) return@withContext Location.File(entry.id, root.path, null, line = onBranch.line, lineEnd = onBranch.lineEnd)
                root.anchors.firstOrNull { a -> runCatching { read(a.commit) }.getOrNull() != null }
                    ?.let { Location.File(entry.id, root.path, it.commit, line = it.line, lineEnd = it.lineEnd) }
            }
            if (target != null) navigate(target) else openUrl(root.url)
        }
    }

    /** «تعليق مراجعة على Pull Request #7» وما شابه. */
    fun sentLabel(sent: Sent): String = when (sent.target) {
        CommentTarget.REVIEW -> str(R.string.comment_sent_review, sent.number ?: 0)
        CommentTarget.COMMIT -> str(R.string.comment_sent_commit)
        CommentTarget.ISSUE -> str(R.string.comment_sent_issue, sent.number ?: 0)
    }

    /** أين تُرسم تعليقات (كلها على الملف نفسه) على النسخة المعروضة منه؛ ما تغيّرت سطوره لا يعود هنا. */
    suspend fun placeComments(repoId: String, path: String, commit: String, comments: List<Comment>): List<CommentMark> {
        if (comments.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            val git = repos.get(repoId) ?: return@withContext emptyList()
            CommentPlacement.place(comments, commit) { c -> git.readFile(c, path)?.toString(Charsets.UTF_8) }
        }
    }

    /**
     * السطور التي اختارها المستخدم في العارض كما ستُحفظ: بلا أسطر فارغة في طرفيها، مع نصها.
     * null إن لم يكن فيها نص.
     */
    suspend fun quoteLines(repoId: String, path: String, commit: String, range: LineRange): Pair<LineRange, String>? =
        withContext(Dispatchers.IO) {
            val text = runCatching { repos.get(repoId)?.readFile(commit, path)?.toString(Charsets.UTF_8) }.getOrNull()
                ?: return@withContext null
            val trimmed = CommentLines.trim(text, range) ?: return@withContext null
            CommentLines.source(text, trimmed)?.let { trimmed to it }
        }

    /** يفتح الملف عند سطور تعليق: على الفرع الحالي إن بقيت السطور كما هي، وإلا على النسخة التي كُتب عليها. */
    fun openComment(comment: Comment) {
        val entry = repoEntry(comment.repoId) ?: return
        viewModelScope.launch {
            val onBranch = withContext(Dispatchers.IO) {
                val git = repos.get(entry.id) ?: return@withContext null
                val tip = runCatching { git.resolveCommit(entry.branch)?.name }.getOrNull() ?: return@withContext null
                CommentPlacement.place(listOf(comment), tip) { c -> git.readFile(c, comment.path)?.toString(Charsets.UTF_8) }.firstOrNull()?.range
            }
            navigate(
                if (onBranch != null) Location.File(entry.id, comment.path, null, line = onBranch.line, lineEnd = onBranch.lineEnd)
                else Location.File(entry.id, comment.path, comment.commit, line = comment.line, lineEnd = comment.lineEnd),
            )
        }
    }

    // ───────── القراءة والإعدادات ─────────

    fun markRead(repoId: String, path: String, commit: String, blob: String) {
        _state.update { FileHistory.markRead(it, repoId, path, commit, blob, System.currentTimeMillis()) }
    }

    fun setDirection(repoId: String, path: String, dir: TextDirection) {
        val key = AppState.fileKey(repoId, path)
        _state.update {
            it.copy(directions = if (dir == it.settings.defaultDirection) it.directions - key else it.directions + (key to dir))
        }
    }

    fun updateSettings(f: (ViewSettings) -> ViewSettings) {
        val before = _state.value.settings.background
        _state.update { it.copy(settings = f(it.settings)) }
        val after = _state.value.settings.background
        if (after != before) UpdateSchedule.apply(getApplication(), after)
    }

    /** من الإشعار: تغييرات مستودع واحد، أو الصفحة الرئيسية إن كانت لأكثر من مستودع. */
    fun openFromNotification(repoId: String?) {
        val entry = repoEntry(repoId)
        val record = entry?.lastUpdate
        val target = if (entry != null && record != null) Location.Changes(entry.id, record.fromRev, record.toRev, entry.name) else Location.Home
        val at = activeTab?.location
        if (at != target) navigate(target, newTab = at != Location.Home && target != Location.Home)
    }

    /** يحفظ عروض أعمدة جدول غيّرها المستخدم في الملف المعروض في التبويب. */
    fun setTableWidths(tabId: String, path: String, key: String, widths: List<Float?>) {
        _state.update { s ->
            val repoId = s.workspace.tabs.firstOrNull { it.id == tabId }?.location?.repoId ?: return@update s
            if (path.isEmpty()) return@update s
            TableWidths.set(s, repoId, path, key, widths, System.currentTimeMillis())
        }
    }

    /**
     * ينسخ نصاً (مساراً) إلى الحافظة. أندرويد 13 فما فوق يعرض تأكيده بنفسه، وما قبله لا يعرض شيئاً فتُظهر الرسالة ما نُسخ.
     */
    fun copyToClipboard(text: String) {
        val cm = getApplication<Application>().getSystemService(ClipboardManager::class.java) ?: return
        cm.setPrimaryClip(ClipData.newPlainText("path", text))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) message(str(R.string.path_copied_value, text))
    }

    /** اختيار ترتيب المستودعات: اختيار الترتيب القائم يعكس اتجاهه، واختيار غيره يبدأ باتجاهه الطبيعي. */
    fun chooseRepoSort(sort: RepoSort) = updateSettings {
        if (it.repoSort == sort) it.copy(repoSortAscending = !it.repoSortAscending)
        else it.copy(repoSort = sort, repoSortAscending = RepoSorting.defaultAscending(sort))
    }

    /** للعارض: المستودع المفتوح بالمعرّف (يُستدعى من خيط الشبكة في WebView). */
    fun repoForViewer(id: String): GitRepo? = repos.get(id)

    // ───────── الملفات المحلية (خارج git) ─────────

    /** يزيد كلما أُضيف ملف محلي أو حُذف، فتعيد الشاشات قراءة ما تعرضه. */
    private val _localChanges = MutableStateFlow(0)
    val localChanges: StateFlow<Int> = _localChanges

    /**
     * ما يطلبه العارض لملف محلي (`~local`): الملف المحلي، وإلا الملف نفسه في git على رأس الفرع، فيرى
     * المستند المحلي صور المستودع وملفاته. يُستدعى خارج الخيط الرئيسي.
     */
    fun readLocal(repoId: String, path: String): ByteArray? {
        repos.local(repoId)?.read(path)?.let { return it }
        val entry = repoEntry(repoId) ?: return null
        return runCatching { repos.get(repoId)?.readFile(entry.branch, path) }.getOrNull()
    }

    /**
     * ينسخ ملفات اختارها المستخدم من جهازه إلى [dir] في المستودع، خارج git. اسم يأخذه ملف محلي أو
     * مجلد أو ملف في git يُعطى رقماً، فلا يُكتب فوق شيء ولا يُخفى ملف من git.
     */
    fun addLocalFiles(repoId: String, dir: String, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val entry = repoEntry(repoId) ?: return
        val files = repos.local(repoId) ?: return
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch {
            val (added, failed) = withContext(Dispatchers.IO) {
                val git = repos.get(repoId)
                val taken = { p: String ->
                    files.isFile(p) || files.isDir(p) ||
                        (git != null && runCatching { git.pathType(entry.branch, p) != PathType.NONE }.getOrDefault(false))
                }
                val added = ArrayList<String>()
                val failed = ArrayList<String>()
                for (uri in uris) {
                    val raw = displayName(uri) ?: uri.lastPathSegment.orEmpty()
                    val name = LocalFiles.cleanName(raw)
                    if (name == null) {
                        failed += raw
                        continue
                    }
                    val path = LocalFiles.freePath(dir, name, taken)
                    val ok = runCatching {
                        resolver.openInputStream(uri)?.use { files.add(path, it) } ?: error("no stream")
                    }.isSuccess
                    if (ok) added += path else failed += name
                }
                added to failed
            }
            _localChanges.update { it + 1 }
            when {
                failed.isNotEmpty() -> message(str(R.string.local_add_failed, failed.joinToString("، ")))
                added.size == 1 -> navigate(Location.File(repoId, added.single(), local = true))
                else -> message(str(R.string.local_added, added.size))
            }
        }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        getApplication<Application>().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    /** يحذف ملفاً محلياً من الجهاز؛ والتبويب المفتوح عليه يعود خطوة. */
    fun deleteLocalFile(repoId: String, path: String) {
        val files = repos.local(repoId) ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { files.delete(path) }
            _localChanges.update { it + 1 }
            if (!ok) return@launch
            message(str(R.string.local_deleted, path.substringAfterLast('/')))
            val at = activeTab?.location
            if (at is Location.File && at.local && at.repoId == repoId && at.path == path && !back()) replace(Location.Dir(repoId))
        }
    }

    private companion object {
        const val MAX_COMMITS_READ = 20
        const val OPENED_REFRESH_MS = 5 * 60_000L
    }
}
