package io.github.ehabshweiki.repolens.core

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.diff.DiffEntry
import org.eclipse.jgit.diff.DiffFormatter
import org.eclipse.jgit.diff.RawText
import org.eclipse.jgit.diff.RenameDetector
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.FileMode
import org.eclipse.jgit.lib.ObjectId
import org.eclipse.jgit.lib.ProgressMonitor
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.revwalk.RevCommit
import org.eclipse.jgit.revwalk.RevSort
import org.eclipse.jgit.revwalk.RevTree
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.storage.file.FileRepositoryBuilder
import org.eclipse.jgit.transport.RefSpec
import org.eclipse.jgit.treewalk.TreeWalk
import org.eclipse.jgit.treewalk.filter.AndTreeFilter
import org.eclipse.jgit.treewalk.filter.PathFilter
import org.eclipse.jgit.treewalk.filter.TreeFilter
import org.eclipse.jgit.util.io.DisabledOutputStream
import java.io.Closeable
import java.io.File

data class CommitInfo(
    val id: String,
    val shortMessage: String,
    val fullMessage: String,
    val authorName: String,
    val authorEmail: String,
    /** بالثواني منذ 1970 */
    val time: Long,
    val parents: List<String>,
) {
    val shortId: String get() = id.take(7)
}

/** commit من سجلّ ملف، مع مسار الملف في ذلك الـ commit (يختلف إن أُعيدت تسميته). */
data class FileCommit(val commit: CommitInfo, val path: String)

enum class EntryKind { FILE, DIR, SUBMODULE, SYMLINK }

data class TreeEntry(val name: String, val path: String, val kind: EntryKind)

enum class ChangeKind { ADDED, MODIFIED, DELETED, RENAMED, COPIED }

data class FileChange(
    val kind: ChangeKind,
    val oldPath: String?,
    val newPath: String?,
    /** السطور المضافة والمحذوفة؛ null لملف ثنائي أو حين لم تُطلب الأعداد. */
    val added: Int? = null,
    val removed: Int? = null,
) {
    /** المسار المعروض: الجديد إن وُجد، وإلا القديم (للملفات المحذوفة). */
    val path: String get() = newPath ?: oldPath!!
}

enum class PathType { FILE, DIR, NONE }

data class RefUpdate(val name: String, val oldId: String?, val newId: String?)

/**
 * مستودع محلي للقراءة فقط. يُحفظ «عارياً» (bare): لا نسخة عمل على القرص، وكل الملفات تُقرأ
 * من كائنات Git مباشرة، فيمكن عرض أي commit فوراً دون checkout، ولا تحدث تعارضات عند التحديث.
 */
class GitRepo private constructor(val dir: File, val repository: Repository) : Closeable {

    companion object {
        init {
            AndroidSafeSystemReader.install()
        }

        /**
         * أقصى ثوانٍ ينتظرها الاستنساخ أو التحديث بلا بيانات من الخادم، ثم يتوقف بخطأ (P5.10): لا يبقى معلّقاً عند
         * 100% لا يُلغى.
         */
        const val NETWORK_TIMEOUT_S = 90

        fun open(dir: File): GitRepo {
            val repo = FileRepositoryBuilder().setGitDir(dir).setMustExist(true).setBare().build()
            return GitRepo(dir, repo)
        }

        /**
         * استنساخ مستودع.
         * @param branch فرع محدد، أو null لكل الفروع مع فرع المستودع الافتراضي.
         * @param depth عدد الـ commits للاستنساخ السطحي، أو null للسجلّ كاملاً.
         */
        fun clone(
            url: String,
            dir: File,
            branch: String? = null,
            depth: Int? = null,
            credentials: GitCredentials? = null,
            monitor: ProgressMonitor? = null,
        ): GitRepo {
            val cmd = Git.cloneRepository()
                .setURI(url)
                .setDirectory(dir)
                .setBare(true)
                .setCloneAllBranches(branch == null)
            if (branch != null) {
                cmd.setBranch(branch).setBranchesToClone(listOf(Constants.R_HEADS + branch))
            }
            if (depth != null && depth > 0) cmd.setDepth(depth)
            // اتصال توقّف عن الإرسال ينتهي بخطأ بدل أن يعلّق بلا نهاية (P5.10)
            cmd.setTimeout(NETWORK_TIMEOUT_S)
            credentials?.let { cmd.setCredentialsProvider(it.provider()) }
            monitor?.let { cmd.setProgressMonitor(it) }
            try {
                cmd.call().close()
            } catch (e: Exception) {
                dir.deleteRecursively()
                throw e
            }
            val repo = open(dir)
            repo.configureForReadOnly()
            return repo
        }
    }

    /** يمنع الصيانة التلقائية (GC) لأنها تستدعي واجهات Java غير موجودة في أندرويد. */
    private fun configureForReadOnly() {
        val cfg = repository.config
        cfg.setInt("gc", null, "auto", 0)
        cfg.setInt("gc", null, "autoPackLimit", 0)
        cfg.setBoolean("core", null, "logAllRefUpdates", false)
        cfg.save()
    }

    /** رابط origin في إعدادات النسخة: بعد أن تغيّر اسم المستودع على موقعه (P4.47)، فلا يُجلب من الاسم القديم. */
    fun setOriginUrl(url: String) {
        val config = repository.config
        if (config.getString("remote", "origin", "url") == url) return
        config.setString("remote", "origin", "url", url)
        config.save()
    }

    /**
     * يجلب آخر التغييرات ويحدّث الفروع المحلية لتطابق البعيدة تماماً (للقراءة فقط، فلا تعارضات).
     * يعيد الفروع التي تغيّرت.
     */
    fun fetch(credentials: GitCredentials? = null, monitor: ProgressMonitor? = null): List<RefUpdate> {
        val before = branchHeads()
        Git.wrap(repository).use { git ->
            val cmd = git.fetch()
                .setRemote("origin")
                .setRemoveDeletedRefs(true)
                .setRefSpecs(fetchSpecs())
                .setTimeout(NETWORK_TIMEOUT_S)
            credentials?.let { cmd.setCredentialsProvider(it.provider()) }
            monitor?.let { cmd.setProgressMonitor(it) }
            cmd.call()
        }
        val after = branchHeads()
        return (before.keys + after.keys).mapNotNull { name ->
            val o = before[name]
            val n = after[name]
            if (o == n) null else RefUpdate(name, o, n)
        }.sortedBy { it.name }
    }

    /**
     * ما يقارَن في Pull Request: يجلب فرعه كما ينشره GitHub لكل Pull Request (`refs/pull/<n>/head`، ولو كان
     * من مستودع آخر)، ويعيد أصل المقارنة (نقطة التفرّع من [base]، كما يحسبها GitHub) وآخر commit فيه.
     * @param base فرع الهدف أو آخر commit فيه؛ إن لم يُعرف محلياً كان الأصل الفرعَ الافتراضي.
     * @return null إن لم يوجد المرجع على الخادم.
     */
    fun fetchPull(number: Int, base: List<String>, credentials: GitCredentials? = null): Pair<ObjectId, ObjectId>? {
        val ref = "refs/pull/$number/head"
        Git.wrap(repository).use { git ->
            val cmd = git.fetch().setRemote("origin").setRefSpecs(RefSpec("+$ref:$ref")).setTimeout(NETWORK_TIMEOUT_S)
            credentials?.let { cmd.setCredentialsProvider(it.provider()) }
            cmd.call()
        }
        val head = repository.exactRef(ref)?.objectId ?: return null
        val target = base.firstNotNullOfOrNull { resolveCommit(it) } ?: defaultBranch()?.let { resolveCommit(it) } ?: return null
        return (mergeBase(target, head) ?: target) to head
    }

    /** أقرب commit مشترك بين [a] و[b]، أو null إن لم يُعرف (سجلّ سطحي مثلاً). */
    fun mergeBase(a: ObjectId, b: ObjectId): ObjectId? = RevWalk(repository).use { rw ->
        runCatching {
            rw.revFilter = org.eclipse.jgit.revwalk.filter.RevFilter.MERGE_BASE
            rw.markStart(rw.parseCommit(a))
            rw.markStart(rw.parseCommit(b))
            rw.next()?.copy()
        }.getOrNull()
    }

    private fun fetchSpecs(): List<RefSpec> {
        val configured = repository.config.getStringList("remote", "origin", "fetch")
        val specs = configured.map { RefSpec(it) }.filter { it.destination?.startsWith(Constants.R_HEADS) == true }
        return specs.ifEmpty { listOf(RefSpec("+refs/heads/*:refs/heads/*")) }
    }

    private fun branchHeads(): Map<String, String> =
        repository.refDatabase.getRefsByPrefix(Constants.R_HEADS).associate {
            it.name.removePrefix(Constants.R_HEADS) to it.objectId.name
        }

    /** الفرع الافتراضي (الذي يشير إليه HEAD). */
    fun defaultBranch(): String? = repository.exactRef(Constants.HEAD)?.target?.name?.removePrefix(Constants.R_HEADS)
        ?: branches().firstOrNull()

    fun branches(): List<String> = branchHeads().keys.sorted()

    fun tags(): List<String> = repository.refDatabase.getRefsByPrefix(Constants.R_TAGS).map { it.name.removePrefix(Constants.R_TAGS) }.sorted()

    val isShallow: Boolean get() = File(dir, "shallow").exists()

    /** يحوّل اسم فرع أو وسم أو SHA (كامل أو مختصر) إلى commit، أو null. */
    fun resolveCommit(rev: String): ObjectId? = try {
        repository.resolve("$rev^{commit}")
    } catch (_: Exception) {
        null
    }

    fun commit(rev: String): CommitInfo? {
        val id = resolveCommit(rev) ?: return null
        RevWalk(repository).use { rw -> return rw.parseCommit(id).toInfo() }
    }

    private fun tree(rw: RevWalk, rev: String): RevTree? {
        val id = resolveCommit(rev) ?: return null
        return rw.parseCommit(id).tree
    }

    fun pathType(rev: String, path: String): PathType {
        if (path.isEmpty()) return if (resolveCommit(rev) != null) PathType.DIR else PathType.NONE
        RevWalk(repository).use { rw ->
            val tree = tree(rw, rev) ?: return PathType.NONE
            TreeWalk.forPath(repository, path, tree)?.use { tw ->
                return if (tw.getFileMode(0) == FileMode.TREE) PathType.DIR else PathType.FILE
            }
        }
        return PathType.NONE
    }

    /** محتوى مجلد: المجلدات أولاً ثم الملفات، كلٌّ بالترتيب الأبجدي. */
    fun listDir(rev: String, path: String): List<TreeEntry>? {
        RevWalk(repository).use { rw ->
            val tree = tree(rw, rev) ?: return null
            val tw = TreeWalk(repository)
            tw.use {
                if (path.isEmpty()) {
                    tw.addTree(tree)
                } else {
                    val sub = TreeWalk.forPath(repository, path, tree) ?: return null
                    sub.use {
                        if (sub.getFileMode(0) != FileMode.TREE) return null
                        tw.addTree(sub.getObjectId(0))
                    }
                }
                tw.isRecursive = false
                val out = ArrayList<TreeEntry>()
                val prefix = if (path.isEmpty()) "" else "$path/"
                while (tw.next()) {
                    val mode = tw.getFileMode(0)
                    val kind = when {
                        mode == FileMode.TREE -> EntryKind.DIR
                        mode == FileMode.GITLINK -> EntryKind.SUBMODULE
                        mode == FileMode.SYMLINK -> EntryKind.SYMLINK
                        else -> EntryKind.FILE
                    }
                    out += TreeEntry(tw.nameString, prefix + tw.nameString, kind)
                }
                return out.sortedWith(compareBy<TreeEntry>({ it.kind != EntryKind.DIR }, { it.name.lowercase() }))
            }
        }
    }

    /** معرّف كائن الملف (يتغير إذا تغيّر محتواه). */
    fun blobId(rev: String, path: String): String? {
        RevWalk(repository).use { rw ->
            val tree = tree(rw, rev) ?: return null
            TreeWalk.forPath(repository, path, tree)?.use { tw ->
                if (tw.getFileMode(0) == FileMode.TREE) return null
                return tw.getObjectId(0).name
            }
        }
        return null
    }

    /** محتوى ملف في نسخة معيّنة، أو null إن لم يوجد. */
    fun readFile(rev: String, path: String, maxBytes: Int = 50 * 1024 * 1024): ByteArray? {
        val id = blobId(rev, path) ?: return null
        return repository.open(ObjectId.fromString(id), Constants.OBJ_BLOB).getCachedBytes(maxBytes)
    }

    /** يقرأ أول جزء من الملف ليقرر إن كان ثنائياً. */
    fun isBinary(rev: String, path: String): Boolean {
        val id = blobId(rev, path) ?: return false
        val loader = repository.open(ObjectId.fromString(id), Constants.OBJ_BLOB)
        loader.openStream().use { s ->
            val buf = ByteArray(8000)
            // حلقة يدوية: InputStream.readNBytes غير متاحة قبل Android 13
            var n = 0
            while (n < buf.size) {
                val r = s.read(buf, n, buf.size - n)
                if (r < 0) break
                n += r
            }
            return RawText.isBinary(buf, n, n < buf.size)
        }
    }

    /** سجلّ المستودع (أو فرع) من الأحدث إلى الأقدم. */
    fun log(rev: String, limit: Int = 200, skip: Int = 0): List<CommitInfo> {
        val start = resolveCommit(rev) ?: return emptyList()
        RevWalk(repository).use { rw ->
            rw.markStart(rw.parseCommit(start))
            return rw.asSequence().drop(skip).take(limit).map { it.toInfo() }.toList()
        }
    }

    /**
     * سجلّ ملف مع تتبّع إعادة التسمية: عندما يظهر الملف لأول مرة في commit، يُبحث عن مصدره
     * بكشف إعادة التسمية، ويُكمل السجلّ بالمسار القديم.
     */
    fun fileHistory(rev: String, path: String, limit: Int = 300): List<FileCommit> {
        val result = ArrayList<FileCommit>()
        var start: ObjectId? = resolveCommit(rev)
        var current = path
        val seen = HashSet<ObjectId>()
        while (start != null && result.size < limit) {
            val from = start
            start = null
            RevWalk(repository).use { rw ->
                rw.setRewriteParents(false)
                rw.treeFilter = AndTreeFilter.create(PathFilter.create(current), TreeFilter.ANY_DIFF)
                rw.markStart(rw.parseCommit(from))
                for (c in rw) {
                    if (!seen.add(c.copy())) continue
                    result += FileCommit(c.toInfo(), current)
                    if (result.size >= limit) break
                    if (c.parentCount == 0) break
                    val existsInParent = c.parents.any { p ->
                        rw.parseHeaders(p)
                        TreeWalk.forPath(repository, current, p.tree)?.close()?.let { true } ?: false
                    }
                    if (!existsInParent) {
                        val parent = c.getParent(0)
                        val old = renameSource(parent, c, current)
                        if (old != null) {
                            current = old
                            start = parent.copy()
                        }
                        break
                    }
                }
            }
        }
        return result
    }

    private fun renameSource(parent: RevCommit, child: RevCommit, newPath: String): String? {
        TreeWalk(repository).use { tw ->
            tw.addTree(parent.tree)
            tw.addTree(child.tree)
            tw.isRecursive = true
            val rd = RenameDetector(repository)
            rd.addAll(DiffEntry.scan(tw))
            return rd.compute().firstOrNull {
                it.newPath == newPath && (it.changeType == DiffEntry.ChangeType.RENAME || it.changeType == DiffEntry.ChangeType.COPY)
            }?.oldPath
        }
    }

    /**
     * سجلّ تحديث الفرع [branch] بعد جلب أعاد [updates]، أو null إن لم يتغيّر. يبدأ من حيث يبدأ التحديث
     * السابق إن لم يره المستخدم بعد ([updateStart])، ويَعُدّ الملفات والسطور على المدى كله.
     */
    fun updateRecord(updates: List<RefUpdate>, branch: String, previous: UpdateRecord?, now: Long, unseen: Boolean): UpdateRecord? {
        val u = updates.firstOrNull { it.name == branch } ?: return null
        val to = u.newId ?: return null
        val from = updateStart(previous, branch, u.oldId)
        if (from == to) return null
        val files = changedFiles(from, to, withStats = true)
        val counted = files.filter { it.added != null }
        return UpdateRecord(
            branch, from, to, now, files.size,
            added = counted.takeIf { it.isNotEmpty() }?.sumOf { it.added!! },
            removed = counted.takeIf { it.isNotEmpty() }?.sumOf { it.removed!! },
            unseen = unseen,
        )
    }

    /** الملفات التي تغيّرت بين نسختين، مع كشف إعادة التسمية. oldRev = null يعني مقارنة بلا أصل (commit جذري). */
    fun changedFiles(oldRev: String?, newRev: String, withStats: Boolean = false): List<FileChange> {
        RevWalk(repository).use { rw ->
            val newTree = tree(rw, newRev) ?: return emptyList()
            val oldTree = oldRev?.let { tree(rw, it) }
            DiffFormatter(DisabledOutputStream.INSTANCE).use { df ->
                df.setRepository(repository)
                df.isDetectRenames = true
                val entries = df.scan(oldTree, newTree)
                return entries.map { e ->
                    val change = when (e.changeType!!) {
                        DiffEntry.ChangeType.ADD -> FileChange(ChangeKind.ADDED, null, e.newPath)
                        DiffEntry.ChangeType.DELETE -> FileChange(ChangeKind.DELETED, e.oldPath, null)
                        DiffEntry.ChangeType.MODIFY -> FileChange(ChangeKind.MODIFIED, e.oldPath, e.newPath)
                        DiffEntry.ChangeType.RENAME -> FileChange(ChangeKind.RENAMED, e.oldPath, e.newPath)
                        DiffEntry.ChangeType.COPY -> FileChange(ChangeKind.COPIED, e.oldPath, e.newPath)
                    }
                    if (!withStats) change else lineCounts(df, e)?.let { (a, r) -> change.copy(added = a, removed = r) } ?: change
                }.sortedBy { it.path.lowercase() }
            }
        }
    }

    /**
     * السطور التي أضافها [commit] وحذفها، مقارنةً بأبيه الأول (أو بلا أصل للجذري).
     * [path] يحصرها في ملف (مساره في ذلك الـ commit) أو في مجلد؛ null لكل الملفات النصية.
     * null إن لم يكن في المحسوب ملف نصي (ثنائي، أو لم يمسّ commit الملف).
     */
    fun commitLineCounts(commit: CommitInfo, path: String? = null): Pair<Int, Int>? =
        lineCountsBetween(commit.parents.firstOrNull(), commit.id, path)

    /**
     * السطور المضافة والمحذوفة بين نسختين اعتباطيتين (تراكمياً: سطر عُدّل مرتين يُعدّ مرة واحدة،
     * لا مجموع ما في كل commit بينهما). المعاني كما في [commitLineCounts].
     */
    fun lineCountsBetween(oldRev: String?, newRev: String, path: String? = null): Pair<Int, Int>? {
        val changes = changedFiles(oldRev, newRev, withStats = true)
            .filter { path == null || it.path == path || it.newPath == path || it.path.startsWith("$path/") }
        val counted = changes.filter { it.added != null }
        if (counted.isEmpty()) return null
        return counted.sumOf { it.added!! } to counted.sumOf { it.removed!! }
    }

    /** (المضاف، المحذوف) من السطور في ملف واحد؛ null للملف الثنائي. */
    private fun lineCounts(df: DiffFormatter, e: DiffEntry): Pair<Int, Int>? = try {
        val header = df.toFileHeader(e)
        if (header.patchType == org.eclipse.jgit.patch.FileHeader.PatchType.BINARY) null
        else header.toEditList().let { edits -> edits.sumOf { it.endB - it.beginB } to edits.sumOf { it.endA - it.beginA } }
    } catch (_: Exception) {
        null
    }

    /** كل مسارات الملفات في نسخة، بالتكرار في المجلدات (أسماء فقط، بلا قراءة محتوى). */
    fun allFiles(rev: String): List<String> {
        RevWalk(repository).use { rw ->
            val tree = tree(rw, rev) ?: return emptyList()
            TreeWalk(repository).use { tw ->
                tw.addTree(tree)
                tw.isRecursive = true
                val out = ArrayList<String>()
                while (tw.next()) if (tw.fileMode != FileMode.GITLINK) out += tw.pathString
                return out
            }
        }
    }

    /**
     * يبحث عن نص في الملفات النصية تحت [dir] عند [rev] ("" للجذر)، بمرور واحد على الشجرة.
     * يتجاهل الثنائي والروابط الرمزية، ويعدّ ما فوق [maxFileBytes] ولا يبحث فيه. [include] يقصر البحث على أنواع
     * (تصفية الملفات). يتوقف عند [maxHits] تطابقاً، وفي الملف الواحد عند [perFile]، ويُعلِم بذلك في `truncated`. [cancelled] يُسأل بين الملفات.
     */
    fun searchText(
        rev: String,
        dir: String,
        matcher: TextMatcher,
        include: (String) -> Boolean = { true },
        maxHits: Int = 300,
        perFile: Int = 20,
        maxFileBytes: Int = 1_000_000,
        cancelled: () -> Boolean = { false },
    ): TextFound {
        if (matcher.isEmpty) return TextFound(emptyList(), 0, false, 0)
        val hits = ArrayList<TextHit>()
        var files = 0
        var truncated = false
        var tooLarge = 0
        RevWalk(repository).use { rw ->
            val tree = tree(rw, rev) ?: return TextFound(emptyList(), 0, false, 0)
            TreeWalk(repository).use { tw ->
                tw.addTree(tree)
                tw.isRecursive = true
                if (dir.isNotEmpty()) tw.filter = PathFilter.create(dir)
                while (tw.next()) {
                    if (cancelled()) break
                    if (tw.fileMode == FileMode.GITLINK || tw.fileMode == FileMode.SYMLINK) continue
                    val path = tw.pathString
                    if (!include(path)) continue
                    val loader = repository.open(tw.getObjectId(0), Constants.OBJ_BLOB)
                    if (loader.size > maxFileBytes) {
                        // لا يُقرأ ما فوق الحد (وقد يكون صورة): يُعدّ ليُقال إنه لم يُفحص
                        tooLarge++
                        continue
                    }
                    val bytes = loader.getCachedBytes(maxFileBytes)
                    if (RawText.isBinary(bytes)) continue
                    val text = String(bytes, Charsets.UTF_8)
                    var inFile = 0
                    var number = 0
                    var from = 0
                    while (from <= text.length) {
                        val nl = text.indexOf('\n', from).let { if (it < 0) text.length else it }
                        number++
                        val line = text.substring(from, nl).removeSuffix("\r")
                        val m = try {
                            matcher.find(line, cancelled)
                        } catch (_: SearchCancelled) {
                            return TextFound(hits, files, true, tooLarge)
                        }
                        if (m != null) {
                            val (shown, at) = TextMatcher.snippet(line, m)
                            hits += TextHit(path, number, shown, at.start, at.end)
                            inFile++
                            // بلغ حدّاً: قد يكون وراءه المزيد
                            if (inFile >= perFile || hits.size >= maxHits) {
                                truncated = true
                                break
                            }
                        }
                        from = nl + 1
                    }
                    if (inFile > 0) files++
                    if (hits.size >= maxHits) break
                }
            }
        }
        return TextFound(hits, files, truncated, tooLarge)
    }

    /**
     * عدد الـ commits **بين** نسختين دون الطرفين، أيّهما الأقدم؛ 0 للمتجاورتين أو المتطابقتين.
     * null إن لم تكن إحداهما سلفاً للأخرى (فرعان متباعدان: لا «بين» لهما) أو لم تُوجد إحداهما.
     */
    fun commitsBetween(a: String, b: String): Int? {
        val ida = resolveCommit(a) ?: return null
        val idb = resolveCommit(b) ?: return null
        if (ida == idb) return 0
        val (older, newer) = RevWalk(repository).use { rw ->
            val ca = rw.parseCommit(ida)
            val cb = rw.parseCommit(idb)
            when {
                rw.isMergedInto(ca, cb) -> ida to idb
                rw.isMergedInto(cb, ca) -> idb to ida
                else -> return null
            }
        }
        RevWalk(repository).use { rw ->
            rw.markStart(rw.parseCommit(newer))
            rw.markUninteresting(rw.parseCommit(older))
            // الأحدث نفسه يُعدّ، ولا يُعدّ الأقدم (مستبعَد)
            return rw.count() - 1
        }
    }

    @Volatile
    private var numbers: Pair<ObjectId, Map<String, Int>>? = null

    /**
     * رقم كل commit تراكمياً على الفرع المعروض: الأقدم 1 والأحدث عدد كل الـ commits فيه، بترتيب git
     * الطوبولوجي. لتاريخ خطي هو عدد ما قبله وإياه. في استنساخ سطحي (isShallow) لا معنى له.
     */
    fun commitNumbers(rev: String): Map<String, Int> {
        val tip = resolveCommit(rev) ?: return emptyMap()
        numbers?.takeIf { it.first == tip }?.let { return it.second }
        val map = HashMap<String, Int>()
        RevWalk(repository).use { rw ->
            rw.sort(RevSort.TOPO)
            rw.sort(RevSort.REVERSE, true)
            rw.markStart(rw.parseCommit(tip))
            var n = 0
            for (c in rw) map[c.name] = ++n
        }
        numbers = tip to map
        return map
    }

    /** (رقم الـ commit، عدد كل الـ commits) على الفرع الذي رأسه [tip]؛ null إن لم يكن عليه. */
    fun commitNumber(tip: String, id: String): Pair<Int, Int>? {
        val all = commitNumbers(tip)
        val full = resolveCommit(id)?.name ?: return null
        return all[full]?.let { it to all.size }
    }

    /** الـ commit الأب الأول، أو null للـ commit الجذري. */
    fun parentOf(rev: String): String? = commit(rev)?.parents?.firstOrNull()

    override fun close() = repository.close()
}

internal fun RevCommit.toInfo(): CommitInfo {
    val author = authorIdent
    return CommitInfo(
        id = name,
        shortMessage = shortMessage,
        fullMessage = fullMessage,
        authorName = author?.name.orEmpty(),
        authorEmail = author?.emailAddress.orEmpty(),
        time = commitTime.toLong(),
        parents = parents.map { it.name },
    )
}
