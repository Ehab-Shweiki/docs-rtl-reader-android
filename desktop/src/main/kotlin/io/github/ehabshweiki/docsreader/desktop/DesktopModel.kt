package io.github.ehabshweiki.docsreader.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.ehabshweiki.docsreader.core.AppState
import io.github.ehabshweiki.docsreader.core.EntryKind
import io.github.ehabshweiki.docsreader.core.GitRepo
import io.github.ehabshweiki.docsreader.core.RemoteIdentity
import io.github.ehabshweiki.docsreader.core.RepoEntry
import io.github.ehabshweiki.docsreader.core.RepoStorage
import io.github.ehabshweiki.docsreader.core.StateStore
import io.github.ehabshweiki.docsreader.core.TreeEntry
import io.github.ehabshweiki.docsreader.core.normalizeRepoUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.eclipse.jgit.lib.ProgressMonitor
import java.awt.Desktop
import java.io.File
import java.net.URI
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.swing.SwingUtilities

/** الملف المعروض في العارض، ومكانه فيه. */
data class Opened(val path: String, val anchor: String? = null, val line: Int? = null)

/**
 * حالة نافذة سطح المكتب فوق core: المستودعات من ملف الحالة نفسه الذي يكتبه أندرويد ([StateStore]) ونسخها
 * تحت `repos/` ([RepoStorage])، والمجلد المفتوح، والملف المعروض. هيكل أول (P5.1): الشاشات المشتركة مع
 * أندرويد تأتي في P5.2.
 */
class DesktopModel(val base: File) : ChromiumViewer.Host {
    private val store = StateStore(File(base, "state.json"))
    var state by mutableStateOf(store.load())
        private set
    private val opened = ConcurrentHashMap<String, GitRepo>()

    var selectedId by mutableStateOf(state.repos.firstOrNull()?.id)
        private set
    var dir by mutableStateOf("")
        private set
    var entries by mutableStateOf<List<TreeEntry>>(emptyList())
        private set
    var file by mutableStateOf<Opened?>(null)
        private set
    /** وصف عملية جارية (استنساخ)؛ null إن لم توجد. */
    var progress by mutableStateOf<String?>(null)
        private set
    var message by mutableStateOf<String?>(null)

    val selected: RepoEntry? get() = state.repo(selectedId)

    init {
        selectedId?.let { select(it) }
    }

    private fun update(f: (AppState) -> AppState) {
        state = f(state)
        store.save(state)
    }

    override fun repoForId(id: String): GitRepo? {
        opened[id]?.let { return it }
        val entry = state.repo(id) ?: return null
        val dir = RepoStorage.gitDir(base, entry)
        if (!File(dir, "HEAD").exists()) return null
        return runCatching { GitRepo.open(dir) }.getOrNull()?.also { opened[id] = it }
    }

    /** يستنسخ مستودعاً من رابطه ويفتحه. يُستدعى من خيط الواجهة. */
    suspend fun add(raw: String) {
        val url = normalizeRepoUrl(raw)
        if (raw.isBlank()) return
        if (state.repos.any { normalizeRepoUrl(it.url).equals(url, ignoreCase = true) }) {
            message = "المستودع مضاف من قبل."
            return
        }
        val id = UUID.randomUUID().toString().take(12)
        val remote = RemoteIdentity.parse(url)
        val entry = RepoEntry(
            id = id,
            name = remote?.name ?: url.substringAfterLast('/').removeSuffix(".git"),
            url = url,
            branch = "",
            dirName = id,
            addedAt = System.currentTimeMillis(),
            remote = remote,
        )
        progress = "يُستنسخ ${entry.name}…"
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val repo = GitRepo.clone(url, RepoStorage.gitDir(base, entry), monitor = Progress { p -> SwingUtilities.invokeLater { progress = "يُستنسخ ${entry.name}: $p" } })
                repo to (repo.defaultBranch() ?: repo.branches().firstOrNull().orEmpty())
            }
        }
        progress = null
        result.onSuccess { (repo, branch) ->
            opened[id] = repo
            update { it.copy(repos = it.repos + entry.copy(branch = branch, lastFetchedAt = System.currentTimeMillis())) }
            select(id)
        }.onFailure { message = "تعذّر الاستنساخ: ${it.message ?: it.javaClass.simpleName}" }
    }

    /** يحذف المستودع من القائمة ومن القرص. */
    fun remove(id: String) {
        val entry = state.repo(id) ?: return
        opened.remove(id)?.close()
        update { it.copy(repos = it.repos.filterNot { r -> r.id == id }) }
        RepoStorage.gitDir(base, entry).deleteRecursively()
        if (selectedId == id) {
            selectedId = null
            entries = emptyList()
            file = null
            state.repos.firstOrNull()?.let { select(it.id) }
        }
    }

    fun select(id: String) {
        selectedId = id
        dir = ""
        file = null
        load()
        // كما في أندرويد: صفحة المستودع الأولى ملف README إن وُجد
        entries.firstOrNull { it.kind == EntryKind.FILE && it.name.equals("README.md", ignoreCase = true) }?.let { open(it.path) }
    }

    private fun load() {
        val entry = selected ?: return
        val repo = repoForId(entry.id)
        entries = repo?.listDir(entry.branch, dir).orEmpty()
            .sortedWith(compareBy<TreeEntry> { it.kind != EntryKind.DIR }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        if (repo == null) message = "نسخة المستودع غير موجودة على هذا الجهاز."
    }

    fun enter(e: TreeEntry) {
        when (e.kind) {
            EntryKind.DIR -> goTo(e.path)
            EntryKind.FILE, EntryKind.SYMLINK -> open(e.path)
            EntryKind.SUBMODULE -> message = "مستودع فرعي (submodule): لا يُعرض داخله."
        }
    }

    fun goTo(path: String) {
        dir = path
        load()
    }

    fun up() {
        if (dir.isEmpty()) return
        goTo(dir.substringBeforeLast('/', ""))
    }

    fun open(path: String, anchor: String? = null, line: Int? = null) {
        file = Opened(path, anchor, line)
    }

    /** رابط من العارض: ملف أو مجلد في المستودع، أو صفحة خارجية تُفتح في المتصفح. */
    override fun onLink(target: JsonObject) {
        fun str(k: String) = target[k]?.jsonPrimitive?.contentOrNull
        when (str("kind")) {
            "repo" -> {
                val path = str("path").orEmpty()
                val entry = selected ?: return
                val repo = repoForId(entry.id) ?: return
                if (path.isEmpty() || repo.listDir(entry.branch, path) != null) {
                    goTo(path)
                } else {
                    dir = path.substringBeforeLast('/', "")
                    load()
                    open(path, str("anchor"), target["line"]?.jsonPrimitive?.intOrNull)
                }
            }
            "external" -> str("url")?.let(::browse)
        }
    }

    private fun browse(url: String) {
        runCatching {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) Desktop.getDesktop().browse(URI(url))
            else message = url
        }.onFailure { message = url }
    }

    /** تقدّم JGit نصاً قصيراً: المرحلة ونسبتها. */
    private class Progress(private val report: (String) -> Unit) : ProgressMonitor {
        private var task = ""
        private var total = 0
        private var done = 0
        private var last = -1
        override fun start(totalTasks: Int) = Unit
        override fun beginTask(title: String?, totalWork: Int) {
            task = title.orEmpty()
            total = totalWork
            done = 0
            last = -1
            report(task)
        }
        override fun update(completed: Int) {
            done += completed
            if (total <= 0) return
            val p = (done * 100L / total).toInt()
            if (p != last) {
                last = p
                report("$task $p%")
            }
        }
        override fun endTask() = Unit
        override fun isCancelled() = false
        override fun showDuration(enabled: Boolean) = Unit
    }
}
