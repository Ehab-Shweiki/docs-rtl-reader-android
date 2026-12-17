package io.github.ehabshweiki.repolens.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.ehabshweiki.repolens.core.ChangeKind
import io.github.ehabshweiki.repolens.core.CommitInfo
import io.github.ehabshweiki.repolens.core.FileChange
import io.github.ehabshweiki.repolens.core.FileCompare
import io.github.ehabshweiki.repolens.core.FileFilters
import io.github.ehabshweiki.repolens.core.FileTree
import io.github.ehabshweiki.repolens.core.Location
import io.github.ehabshweiki.repolens.core.RepoEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * السجلّ والـ commits في الشريط الجانبي لسطح المكتب (P5.7)، كما في شاشتي السجلّ والتغييرات في أندرويد:
 * - [log]: commits المستودع أو مجلد منه، الأحدث أولاً، بأعداد السطور لكلٍّ وتراكمياً حتى المرجع، وبأرقامها.
 * - [changes]: الملفات التي تغيّرت بين نسختين (commit وأبوه، أو أي اثنين)، قائمةً أو شجرةً أو شجرة الـ commit
 *   كاملة بعلامات ما تغيّر، بالتصفية نفسها وبمجاميعها.
 */
class DesktopCommits(private val model: DesktopModel) {

    /** لما يبدأ من قائمة نقر أيمن (لا مجال لها): خيط الواجهة؛ تبدّله الاختبارات. */
    internal var scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** يفتح سجلّ المجلد [path] من قائمة لا تملك مجالاً. */
    fun openLogLater(path: String) {
        scope.launch { openLog(path) }
    }

    /** سجلّ معروض: [path] فارغ للمستودع كله، وإلا المجلد. [numbers] رقم كل commit على الفرع (فارغ في استنساخ سطحي). */
    data class LogView(
        val repoId: String,
        val path: String,
        val commits: List<CommitInfo>,
        val shallow: Boolean,
        val numbers: Map<String, Int>,
    ) {
        val title: String get() = if (path.isEmpty()) tr("سجلّ المستودع", "Repository history") else tr("سجلّ المجلد: ${path.substringAfterLast('/')}", "Folder history: ${path.substringAfterLast('/')}")
    }

    var log by mutableStateOf<LogView?>(null)
        private set

    /** معرّف المرجع للأعداد التراكمية؛ null الأحدث. */
    var reference by mutableStateOf<String?>(null)
        private set

    /** الـ commit الأول في «مقارنة مع commit آخر»، ينتظر نقرة على الآخر؛ null دون اختيار. */
    var pick by mutableStateOf<CommitInfo?>(null)
        private set

    /** ملفات تغيّرت بين [from] (null: لا أصل، أول commit) و[to]. [between] عدد الـ commits بينهما دونهما. */
    data class ChangesView(
        val repoId: String,
        val from: String?,
        val to: String,
        val title: String,
        val files: List<FileChange>,
        val between: Int?,
        /** جاءت من السجلّ: زرّ الرجوع يعود إليه لا إلى الملفات. */
        val fromLog: Boolean,
    ) {
        val range: String get() = from?.let { it.take(7) + " → " + to.take(7) } ?: to.take(7)
    }

    var changes by mutableStateOf<ChangesView?>(null)
        private set

    /** تُعرض شجرة الـ commit كاملة بعلامات ما تغيّر، بدل الملفات المتغيرة وحدها. */
    var whole by mutableStateOf(false)
        private set

    fun showWhole(on: Boolean) {
        whole = on
    }

    /** شجرة الـ commit كاملة ([whole])، تُقرأ مرة لكل نسخة. */
    var allFiles by mutableStateOf<Pair<String, FileTree>?>(null)
        private set

    // ───── السجلّ ─────

    /** يفتح سجلّ المستودع ([path] فارغ) أو مجلد منه في الشريط الجانبي، من رأس الفرع. */
    suspend fun openLog(path: String = "") {
        val entry = model.selected ?: return
        val view = withContext(Dispatchers.IO) { readLog(entry, path) } ?: return
        if (log?.repoId != view.repoId || log?.path != view.path) {
            reference = null
            pick = null
        }
        log = view
        model.github.pane = DesktopGitHub.Pane.LOG
    }

    /** يقرأ السجلّ من git: commits المستودع، أو ما مسّ المجلد [path]. */
    fun readLog(entry: RepoEntry, path: String): LogView? {
        val git = model.repoForId(entry.id) ?: return null
        val commits = runCatching {
            if (path.isEmpty()) git.log(entry.branch, LOG_LIMIT) else git.fileHistory(entry.branch, path, LOG_LIMIT).map { it.commit }
        }.getOrDefault(emptyList())
        val shallow = git.isShallow
        // في استنساخ سطحي يبدأ العدّ من حدّه فيكون الرقم مضلِّلاً، فلا يُعرض
        val numbers = if (shallow) emptyMap() else runCatching { git.commitNumbers(entry.branch) }.getOrDefault(emptyMap())
        return LogView(entry.id, path, commits, shallow, numbers)
    }

    /** موضع المرجع في السجلّ: ما اختير، وإلا الأحدث (0). */
    fun referenceIndex(): Int = log?.commits?.indexOfFirst { it.id == reference }?.takeIf { it >= 0 } ?: 0

    /** يجعل [c] مرجع الأعداد التراكمية؛ الأحدث يعيده إلى الأصل. */
    fun useReference(c: CommitInfo?) {
        reference = c?.takeIf { it.id != log?.commits?.firstOrNull()?.id }?.id
    }

    fun startPick(c: CommitInfo) {
        pick = c
    }

    fun cancelPick() {
        pick = null
    }

    /**
     * نقرة على commit في السجلّ: في أثناء الاختيار، كل ما تغيّر بين الاثنين (الأقدم أصل)؛ وإلا ما غيّره هذا
     * الـ commit مقارنةً بأبيه الأول.
     */
    suspend fun tap(c: CommitInfo) {
        val first = pick
        if (first != null) {
            pick = null
            if (first.id == c.id) return
            val list = log?.commits.orEmpty()
            val (older, newer) = if (list.indexOfFirst { it.id == first.id } > list.indexOfFirst { it.id == c.id }) first to c else c to first
            openChanges(older.id, newer.id, tr("مقارنة commitين", "Compare commits"), fromLog = true)
            return
        }
        openChanges(c.parents.firstOrNull(), c.id, c.shortMessage, fromLog = true)
    }

    /** أعداد سطور هذا الـ commit وحده (في المجلد إن كان سجلّ مجلد). */
    fun ownCounts(c: CommitInfo): Pair<Int, Int>? {
        val view = log ?: return null
        return runCatching { model.repoForId(view.repoId)?.commitLineCounts(c, view.path.ifEmpty { null }) }.getOrNull()
    }

    /** الأعداد التراكمية بين هذا الـ commit والمرجع، الأقدم أصل. null للمرجع نفسه. */
    fun cumulativeCounts(index: Int): Pair<Int, Int>? {
        val view = log ?: return null
        val ref = referenceIndex()
        if (index == ref) return null
        val c = view.commits.getOrNull(index) ?: return null
        val r = view.commits.getOrNull(ref) ?: return null
        val (older, newer) = if (index > ref) c to r else r to c
        return runCatching { model.repoForId(view.repoId)?.lineCountsBetween(older.id, newer.id, view.path.ifEmpty { null }) }.getOrNull()
    }

    /** يعود من الملفات المتغيرة إلى السجلّ إن جاءت منه، وإلا إلى الملفات. */
    fun back() {
        model.github.pane = if (changes?.fromLog == true && log != null) DesktopGitHub.Pane.LOG else DesktopGitHub.Pane.FILES
    }

    // ───── الملفات المتغيرة ─────

    /** يفتح الملفات التي تغيّرت بين [from] و[to] في الشريط الجانبي. */
    suspend fun openChanges(from: String?, to: String, title: String, fromLog: Boolean = false) {
        val entry = model.selected ?: return
        val view = withContext(Dispatchers.IO) { readChanges(entry, from, to, title, fromLog) } ?: return
        changes = view
        whole = false
        model.github.pane = DesktopGitHub.Pane.COMMIT
    }

    fun readChanges(entry: RepoEntry, from: String?, to: String, title: String, fromLog: Boolean): ChangesView? {
        val git = model.repoForId(entry.id) ?: return null
        val files = runCatching { git.changedFiles(from, to, withStats = true) }.getOrElse {
            model.message = tr("تعذّرت قراءة التغييرات: ${it.message}", "Couldn't read the changes: ${it.message}")
            return null
        }
        val between = from?.let { runCatching { git.commitsBetween(it, to) }.getOrNull() }
        return ChangesView(entry.id, from, to, title, files, between, fromLog)
    }

    /** الملفات المعروضة بالتصفية المختارة في الإعدادات (كأندرويد). */
    fun shown(): List<FileChange> {
        val s = model.state.settings
        return changes?.files.orEmpty().filter { FileFilters.matches(s.fileFilter, s.customFilter, it.path) }
    }

    /** مجموع السطور المضافة والمحذوفة للملفات المعروضة؛ null إن لم تُعدّ. */
    fun totals(files: List<FileChange>): Pair<Int, Int>? {
        if (files.none { it.added != null }) return null
        return files.sumOf { it.added ?: 0 } to files.sumOf { it.removed ?: 0 }
    }

    /** ملف من الملفات المتغيرة مقارنةً بالأصل. */
    fun openChange(change: FileChange, newTab: Boolean = false) {
        val v = changes ?: return
        val label = v.from?.take(7) ?: tr("الجذر (أول commit)", "Root (first commit)")
        val diff = FileCompare.ofChange(v.repoId, change, v.from, v.to, label)
        if (newTab) model.openInNewTab(diff) else model.navigate(diff)
    }

    /** شجرة كل ملفات النسخة [ChangesView.to]، لعرض الـ commit كاملاً بعلامات ما تغيّر فيه. */
    suspend fun loadAllFiles() {
        val v = changes ?: return
        if (allFiles?.first == v.to) return
        val tree = withContext(Dispatchers.IO) {
            runCatching { model.repoForId(v.repoId)?.allFiles(v.to) }.getOrNull()?.let { FileTree(it) }
        } ?: return
        allFiles = v.to to tree
    }

    /** علامة كل ملف تغيّر في المعروض، بمساره الجديد (والمحذوف بمساره القديم). */
    fun marks(): Map<String, ChangeKind> = changes?.files.orEmpty().associate { it.path to it.kind }

    /** ملف من شجرة الـ commit كاملة: ما تغيّر يُفتح مقارنةً، وما لم يتغيّر بنسخته. */
    fun openTreeFile(path: String, newTab: Boolean = false) {
        val v = changes ?: return
        val change = v.files.firstOrNull { it.path == path }
        if (change != null) return openChange(change, newTab)
        val file = Location.File(v.repoId, path, v.to)
        if (newTab) model.openInNewTab(file) else model.navigate(file)
    }

    /** وصف المقارنة بين طرفي الملفات المتغيرة، كما في رأس شاشة التغييرات في أندرويد (P4.38). */
    suspend fun describe() {
        val v = changes ?: return
        val entry = model.state.repo(v.repoId) ?: return
        val rest = if (v.from == null) listOf(tr("المقارنة مع", "Compared with") to tr("الجذر (أول commit)", "Root (first commit)")) else emptyList()
        val rows = withContext(Dispatchers.IO) { model.detailRows(entry, v.to, rest, v.from) }
        model.showDetails(Details(v.title, "", rows))
    }

    /** وصف commit من السجلّ مقارنةً بأبيه. */
    suspend fun describe(c: CommitInfo) {
        val entry = model.selected ?: return
        val parent = c.parents.firstOrNull()
        val rest = listOfNotNull(
            log?.path?.takeIf { it.isNotEmpty() }?.let { tr("المسار", "Path") to it },
            if (parent == null) tr("المقارنة مع", "Compared with") to tr("الجذر (أول commit)", "Root (first commit)") else null,
        )
        val rows = withContext(Dispatchers.IO) { model.detailRows(entry, c.id, rest, parent) }
        model.showDetails(Details(c.shortMessage, "", rows))
    }

    /** يُنسى ما للمستودع [id] (عند حذفه). */
    fun forget(id: String) {
        if (log?.repoId == id) log = null
        if (changes?.repoId == id) changes = null
        pick = null
        reference = null
    }

    companion object {
        /** أقصى ما يُقرأ من السجلّ مرة واحدة، كما في أندرويد. */
        const val LOG_LIMIT = 1000
    }
}
