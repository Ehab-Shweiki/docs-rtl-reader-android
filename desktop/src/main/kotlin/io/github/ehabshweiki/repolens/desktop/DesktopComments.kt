package io.github.ehabshweiki.repolens.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.ehabshweiki.repolens.core.Comment
import io.github.ehabshweiki.repolens.core.CommentFetcher
import io.github.ehabshweiki.repolens.core.CommentLines
import io.github.ehabshweiki.repolens.core.CommentMark
import io.github.ehabshweiki.repolens.core.CommentPlacement
import io.github.ehabshweiki.repolens.core.CommentQueue
import io.github.ehabshweiki.repolens.core.CommentRead
import io.github.ehabshweiki.repolens.core.CommentStore
import io.github.ehabshweiki.repolens.core.CommentTarget
import io.github.ehabshweiki.repolens.core.CommentType
import io.github.ehabshweiki.repolens.core.GitCredentials
import io.github.ehabshweiki.repolens.core.GitHubApi
import io.github.ehabshweiki.repolens.core.GitHubCalls
import io.github.ehabshweiki.repolens.core.GitHubErrorKind
import io.github.ehabshweiki.repolens.core.GitHubException
import io.github.ehabshweiki.repolens.core.LineRange
import io.github.ehabshweiki.repolens.core.Location
import io.github.ehabshweiki.repolens.core.Part
import io.github.ehabshweiki.repolens.core.QueueOutcome
import io.github.ehabshweiki.repolens.core.RemoteComment
import io.github.ehabshweiki.repolens.core.RemoteCommentStore
import io.github.ehabshweiki.repolens.core.RemoteMark
import io.github.ehabshweiki.repolens.core.RemotePlacement
import io.github.ehabshweiki.repolens.core.RemoteThread
import io.github.ehabshweiki.repolens.core.SendFailure
import io.github.ehabshweiki.repolens.core.Sent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** ما يُكتب في لوحة التعليق قبل الحفظ، كما في أندرويد. */
class CommentDraft(editing: Comment?) {
    var type by mutableStateOf(editing?.type ?: CommentType.NOTE)
    var body by mutableStateOf(editing?.body.orEmpty())
    /** null ما دام النص المقترح لم يُعدَّل: يبدأ من نص السطور نفسها. */
    var suggestion by mutableStateOf(editing?.suggestion)
    /** العناصر الأخرى المحفوظة مع التعليق (في التعديل فقط؛ في التعليق الجديد تأتي من العارض). */
    val more = mutableStateListOf<Part>().apply { addAll(editing?.more.orEmpty()) }
    /** الجملة التي يخصّها التعليق، أو null إن كان على العنصر كله. */
    var sentence by mutableStateOf(editing?.sentence)
}

/** ما تعرضه لوحة التعليقات للموضع المعروض؛ يُبنى من جديد لكل موضع. */
class CommentUi {
    /** تعليق محفوظ يُعدَّل. */
    var editing by mutableStateOf<Comment?>(null)
    /** نقاش من GitHub يُكتب ردّ عليه. */
    var replying by mutableStateOf<RemoteMark?>(null)
    /** تعليق محفوظ يُضاف إليه عنصر: العارض في وضع التعليق ينتظر النقر عليه. */
    var addingTo by mutableStateOf<Comment?>(null)
    /** مواضع تعليقات المستخدم ونقاشات GitHub في النسخة المعروضة. */
    var marks by mutableStateOf<List<CommentMark>>(emptyList())
    var remoteMarks by mutableStateOf<List<RemoteMark>>(emptyList())
    /** تعليقات ونقاشات على هذا الملف تغيّرت سطورها في النسخة المعروضة. */
    var outdated by mutableIntStateOf(0)

    /** سطور التعليق كما هي في النسخة المعروضة (قد تكون تحرّكت عمّا كُتب عليه). */
    fun shownRange(c: Comment): LineRange = marks.firstOrNull { it.comment.id == c.id }?.range ?: c.range
}

/** ما قُرئ من GitHub لمستودع في آخر جولة، يُذكر فوق قائمة تعليقاته. */
data class ReadSummary(
    val branch: String,
    val pull: Int?,
    val review: Int,
    val conversation: Int?,
    val commits: Int?,
    val issues: Int?,
    val at: Long,
)

/**
 * تعليقات المستخدم ونقاشات GitHub في سطح المكتب، بالملفات نفسها التي في أندرويد (comments.json
 * وremote-comments.json) وبالمنطق نفسه من النواة: الطابور ([CommentQueue]) والقراءة ([CommentRead])
 * والمواضع. ما لم يُرسل يبقى على الجهاز حتى يُرسل؛ وما لا يُرسل لانقطاع يُرسل في التحديث التالي.
 */
class DesktopComments(private val model: DesktopModel) {
    private val store = CommentStore(File(model.base, "comments.json"))
    private val remoteStore = RemoteCommentStore(File(model.base, "remote-comments.json"))
    private val lock = Any()

    /** تعليقات المستخدم كلها. */
    var all by mutableStateOf(store.load())
        private set
    /** ما قُرئ من GitHub، لكل مستودع. */
    var remote by mutableStateOf(remoteStore.load())
        private set
    /** ما يُرسل الآن. */
    var sending by mutableStateOf<Set<String>>(emptySet())
        private set
    var summaries by mutableStateOf<Map<String, ReadSummary>>(emptyMap())
        private set

    /** الإرسال يبقى حياً ولو أُغلقت اللوحة التي بدأته. */
    internal var scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val sendLock = Mutex()
    /** الـ commits التي قُرئت تعليقاتها في هذا التشغيل: «مستودع sha». */
    private val commitsRead: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun change(f: (List<Comment>) -> List<Comment>) = synchronized(lock) {
        val next = f(all)
        all = next
        store.save(next)
    }

    private fun changeRemote(repoId: String, f: (List<RemoteComment>) -> List<RemoteComment>) = synchronized(lock) {
        val next = remote + (repoId to f(remote[repoId].orEmpty()))
        remote = next
        remoteStore.save(next)
    }

    fun newId(): String = UUID.randomUUID().toString().take(12)

    /** تعليقات مستودع محذوف تُحذف معه، كما في أندرويد. */
    fun forget(repoId: String) {
        change { list -> list.filterNot { it.repoId == repoId } }
        synchronized(lock) {
            remote = remote - repoId
            remoteStore.save(remote)
        }
        summaries = summaries - repoId
    }

    // ───── الكتابة ─────

    /** يحفظ تعليقاً جديداً، أو يستبدل تعليقاً بالمعرّف نفسه بعد تعديله. */
    fun save(c: Comment) {
        val isNew = all.none { it.id == c.id }
        change { list -> if (isNew) list + c else list.map { if (it.id == c.id) c else it } }
        val text = if (isNew) tr("حُفظ التعليق على هذا الجهاز.", "Comment saved on this device.") else tr("عُدّل التعليق.", "Comment updated.")
        if (canSend(c.repoId) && !c.queued && !c.isSent) model.say(text, tr("إرسال", "Send")) { send(listOf(c.id)) } else model.message = text
    }

    /**
     * تعليق جديد على السطور المختارة من النسخة المعروضة، كما يحفظه زر «حفظ». على آخر نسخة من الفرع
     * يحمل اسم الفرع: قد يُرسَل تعليق مراجعة على الـ Pull Request الخاص به.
     */
    fun create(range: LineRange, quote: String, draft: CommentDraft, extras: List<Part>, now: Long = System.currentTimeMillis()): Comment? {
        val loc = model.location ?: return null
        val path = model.shownPath ?: return null
        val commit = model.shownCommit ?: return null
        val entry = model.state.repo(loc.repoId) ?: return null
        val rev = when (loc) {
            is Location.File -> loc.rev
            is Location.Diff -> loc.rev
            else -> null
        }
        val c = Comment(
            id = newId(), repoId = entry.id, path = path, commit = commit, line = range.line, lineEnd = range.lineEnd,
            type = draft.type, body = draft.body.trim(), quote = quote,
            suggestion = draft.suggestion?.takeIf { draft.type == CommentType.SUGGESTION && it != quote },
            more = extras, sentence = draft.sentence, createdAt = now,
            branch = if (rev == null) entry.branch else null,
        )
        save(c)
        return c
    }

    /** يحفظ ما عُدّل في تعليق محفوظ. */
    fun saveEdit(edited: Comment, draft: CommentDraft, now: Long = System.currentTimeMillis()): Comment {
        val c = edited.copy(
            type = draft.type,
            body = draft.body.trim(),
            more = draft.more.toList(),
            sentence = draft.sentence,
            suggestion = draft.suggestion?.takeIf { edited.replyTo == null && draft.type == CommentType.SUGGESTION && it != edited.quote },
            updatedAt = now,
        )
        save(c)
        return c
    }

    /** ردّ على نقاش من GitHub، مربوط بالموضع الذي عُثر على النقاش منه: به يُرسَل الردّ على تعليق commit. */
    fun reply(mark: RemoteMark, body: String, now: Long = System.currentTimeMillis()): Comment? {
        val loc = model.location ?: return null
        val path = model.shownPath ?: return null
        val repoId = loc.repoId ?: return null
        val c = Comment(
            id = newId(), repoId = repoId, path = path, commit = mark.anchor.commit,
            line = mark.anchor.line, lineEnd = mark.anchor.lineEnd, type = CommentType.NOTE,
            body = body.trim(), quote = "", createdAt = now, replyTo = mark.thread.replyTo(),
        )
        save(c)
        return c
    }

    /** يضيف عنصراً إلى تعليق محفوظ. الرسالة تعرض «تراجع» ما دام التعليق لم يُعدَّل بعدها. */
    fun addElement(id: String, part: Part) {
        val before = all.firstOrNull { it.id == id } ?: return
        val after = before.copy(more = before.more + part, updatedAt = System.currentTimeMillis())
        change { list -> list.map { if (it.id == id) after else it } }
        model.say(tr("أُضيف العنصر إلى التعليق.", "Element added to the comment."), tr("تراجع", "Undo")) {
            change { list -> list.map { if (it.id == id && it == after) before else it } }
        }
    }

    /** يحذف التعليق من الجهاز. ما أُرسل منه يبقى على GitHub. «تراجع» يعيده إلى مكانه. */
    fun delete(id: String) {
        val index = all.indexOfFirst { it.id == id }
        if (index < 0) return
        val removed = all[index]
        change { list -> list.filterNot { it.id == id } }
        model.say(if (removed.isSent) tr("أُزيل من هذا الجهاز، وهو باقٍ على GitHub.", "Removed from this device. It stays on GitHub.") else tr("حُذف التعليق.", "Comment deleted."), tr("تراجع", "Undo")) {
            change { list -> if (list.any { it.id == id }) list else list.toMutableList().apply { add(index.coerceAtMost(size), removed) } }
        }
    }

    // ───── الإرسال ─────

    /** الإرسال لمستودعات GitHub وحدها. */
    fun canSend(repoId: String): Boolean {
        val entry = model.state.repo(repoId) ?: return false
        return entry.remote != null && GitCredentials.forUrl(entry.url, "-", model.endpoints) != null
    }

    /** للمستودع [repoId] حساب على GitHub يُرسل به (P4.43). */
    fun hasAccount(repoId: String): Boolean = model.gitHubAccountOf(model.state.repo(repoId)) != null

    /**
     * يضع التعليقات في الطابور ويبدأ به. [asIssue] يرسلها Issue مهما كان موضعها، و null يُبقي لكل تعليق
     * ما اختير له من قبل (لـ «إرسال الكل»). كل تعليق يُرسل بحساب مستودعه على GitHub وحده؛ تعليقات مستودع بلا
     * حساب تبقى في الطابور حتى يُختار له. null إن لم يكن لأيٍّ منها حساب.
     */
    fun send(ids: Collection<String>, asIssue: Boolean? = false): Job? {
        val repos = all.filter { it.id in ids }.map { it.repoId }.distinct()
        val orphan = repos.firstOrNull { !hasAccount(it) }
        if (orphan != null) {
            val name = model.state.repo(orphan)?.name.orEmpty()
            model.say(tr("لا حساب GitHub لـ $name: يُختار له حساب لإرسال تعليقاته. التعليقات باقية على هذا الجهاز.", "$name has no GitHub account: choose one to send its comments. The comments stay on this device."), tr("الحساب…", "Account…")) { model.accountFor = orphan }
            if (repos.none(::hasAccount)) return null
        }
        change { CommentQueue.enqueue(it, ids, asIssue, ::canSend) }
        return flush()
    }

    /** يرسل ما في الطابور، إن لم يكن إرسال جارٍ. */
    fun flush(): Job = scope.launch {
        if (!sendLock.tryLock()) return@launch
        try {
            report(withContext(Dispatchers.IO) { queue().run() })
        } finally {
            sendLock.unlock()
        }
    }

    /** بعد إضافة حساب أو تحديث: ما بقي في الطابور ولمستودعه حساب يُرسل. */
    fun resume() {
        if (all.any { it.queued && !it.isSent && hasAccount(it.repoId) }) flush()
    }

    /** تغيّر حساب المستودع [repoId]: نقاشاته تُقرأ بحسابه الجديد، وما في طابوره يُرسل به. */
    fun accountChanged(repoId: String) {
        changeRemote(repoId) { emptyList() }
        commitsRead.removeIf { it.startsWith("$repoId ") }
        summaries = summaries - repoId
        resume()
        scope.launch { read(repoId) }
    }

    private fun queue() = CommentQueue(
        comments = { all },
        update = { id, f -> change { list -> list.map { if (it.id == id) f(it) else it } } },
        remoteOf = { id -> model.state.repo(id)?.takeIf { canSend(id) }?.remote },
        sending = { ids, on -> synchronized(lock) { sending = if (on) sending + ids else sending - ids.toSet() } },
        github = object : GitHubCalls {
            // كل مستودع بحسابه على GitHub وحده، لا بحساب مستودع آخر
            override fun <T> call(repoId: String, block: (GitHubApi) -> T): Result<T>? = model.withGitHub(model.state.repo(repoId), block)
        },
    )

    private fun report(out: QueueOutcome) {
        val parts = mutableListOf<String>()
        val one = out.last
        when {
            out.sent == 1 && one != null -> parts += tr("أُرسل: ${sentLabel(one)}.", "Sent: ${sentLabel(one)}.")
            out.grouped > 1 && out.grouped == out.sent -> parts += tr("أُرسلت التعليقات (${out.grouped}) مراجعةً واحدة على Pull Request رقم ${out.groupedPull ?: 0}.", "${out.grouped} comments sent as one review on pull request #${out.groupedPull ?: 0}.")
            out.sent > 1 -> parts += tr("تعليقات أُرسلت: ${out.sent}.", "Comments sent: ${out.sent}.")
        }
        if (out.refused > 0) parts += tr("رفض GitHub عدداً من التعليقات: ${out.refused}. السبب مكتوب تحت كل تعليق.", "GitHub refused some comments: ${out.refused}. The reason is shown under each comment.")
        when (out.stopped) {
            GitHubErrorKind.NETWORK -> parts += tr("لا اتصال. تعليقات تنتظر: ${out.waiting}، وتُرسل عند التحديث التالي.", "No connection. Comments waiting: ${out.waiting}. They are sent on the next update.")
            GitHubErrorKind.RATE_LIMITED, GitHubErrorKind.SERVER -> parts += tr("GitHub لا يقبل الطلبات الآن. تعليقات تنتظر: ${out.waiting}؛ الإرسال ممكن بعد دقائق.", "GitHub is not accepting requests right now. Comments waiting: ${out.waiting}. Try sending again in a few minutes.")
            // رمز مرفوض: withGitHub أخرج الحساب وقال ذلك
            else -> Unit
        }
        if (out.signedOut) parts += tr("تعليقات تنتظر حساب GitHub لمستودعها (النقر الأيمن على المستودع ← الحساب…).", "Some comments are waiting for a GitHub account for their repository (right-click the repository → Account…).")
        if (parts.isEmpty()) return
        val text = parts.joinToString(" ")
        if (out.sent == 1 && one != null) model.say(text, tr("فتح", "Open")) { model.browse(one.url) } else model.message = text
    }

    // ───── القراءة من GitHub ─────

    /**
     * يقرأ من GitHub تعليقات المراجعة على الـ Pull Request المفتوح لفرع المستودع ومحادثته العامة، وتعليقات
     * الـ commits، والـ Issues التي ربطت سطراً في ملف. بعد كل تحديث للمستودع وبعد الدخول.
     */
    suspend fun read(repoId: String) {
        val entry = model.state.repo(repoId) ?: return
        val where = entry.remote?.takeIf { canSend(repoId) } ?: return
        val login = model.gitHubAccountOf(entry)?.login ?: return
        val result = withContext(Dispatchers.IO) { model.withGitHub(entry) { api -> CommentRead.read(api, where, entry.branch) } } ?: return
        result.onSuccess { read ->
            // بُدّل الفرع أثناء القراءة: ما وصل يخص الفرع السابق
            if (model.state.repo(repoId)?.branch != entry.branch) return@onSuccess
            val before = remote[repoId].orEmpty()
            changeRemote(repoId) { read.merge(it) }
            read.commits.onSuccess { list ->
                commitsRead.removeIf { it.startsWith("$repoId ") }
                list.forEach { commitsRead.add("$repoId ${it.anchor.commit}") }
            }
            summaries = summaries + (
                repoId to ReadSummary(
                    entry.branch, read.review.pull, read.review.comments.size, read.review.conversation?.size,
                    read.commits.getOrNull()?.size, read.issues.getOrNull()?.count { it.replyTo == null }, System.currentTimeMillis(),
                )
                )
            val fresh = read.fresh(before, login)
            if (fresh > 0) {
                model.say(tr("تعليقات جديدة على GitHub في ${entry.name}: $fresh", "New comments on GitHub in ${entry.name}: $fresh"), tr("عرض", "Show")) {
                    model.select(repoId)
                    model.github.pane = DesktopGitHub.Pane.COMMENTS
                }
            }
            read.problem?.let(::readFailure)
        }.onFailure(::readFailure)
    }

    private fun readFailure(e: Throwable) {
        val github = e as? GitHubException ?: return
        // صلاحية ناقصة تُقال؛ انقطاع الاتصال لا يُذكر: المحفوظ يبقى معروضاً
        if (github.kind == GitHubErrorKind.FORBIDDEN && github.requiredPermission != null) {
            model.message = tr(
                "تعذّرت قراءة التعليقات من GitHub: الدخول الحالي لا يملك الصلاحية التي يطلبها GitHub وهي ${github.requiredPermission}.",
                "Could not read comments from GitHub: the current sign-in lacks the permission GitHub asks for: ${github.requiredPermission}.",
            )
        }
    }

    /** تعليقات commit معروض، مرة في التشغيل. بصمت: القراءة بلا اتصال لا تُقاطَع برسائل. */
    suspend fun readCommit(repoId: String, sha: String) {
        val entry = model.state.repo(repoId) ?: return
        val where = entry.remote?.takeIf { canSend(repoId) } ?: return
        if (model.gitHubAccountOf(entry) == null) return
        val key = "$repoId $sha"
        if (!commitsRead.add(key)) return
        val list = withContext(Dispatchers.IO) { model.withGitHub(entry) { CommentFetcher(it, where).commit(sha) } }?.getOrNull()
        if (list == null) commitsRead.remove(key)
        else changeRemote(repoId) { current -> current.filterNot { it.target == CommentTarget.COMMIT && it.anchor.commit == sha } + list }
    }

    // ───── المواضع في النسخة المعروضة (تقرأ git: خارج خيط الواجهة) ─────

    private fun reader(repoId: String, path: String): (String) -> String? {
        val repo = model.repoForId(repoId)
        return { c -> repo?.readFile(c, path)?.toString(Charsets.UTF_8) }
    }

    /** أين تُرسم نقاشات GitHub لملف على النسخة [commit] منه. */
    fun placeRemote(repoId: String, path: String, commit: String): List<RemoteMark> {
        val threads = RemoteThread.of(remote[repoId].orEmpty().filter { it.path == path })
        if (threads.isEmpty()) return emptyList()
        return RemotePlacement.place(threads, commit, reader(repoId, path))
    }

    /** أين تُرسم تعليقات (كلها على الملف نفسه) على النسخة [commit]؛ ما تغيّرت سطوره لا يعود هنا. */
    fun place(repoId: String, path: String, commit: String, list: List<Comment>): List<CommentMark> {
        if (list.isEmpty()) return emptyList()
        return CommentPlacement.place(list, commit, reader(repoId, path))
    }

    /** السطور المختارة في العارض كما ستُحفظ: بلا أسطر فارغة في طرفيها، مع نصها. null إن لم يكن فيها نص. */
    fun quote(repoId: String, path: String, commit: String, range: LineRange): Pair<LineRange, String>? {
        val text = runCatching { reader(repoId, path)(commit) }.getOrNull() ?: return null
        val trimmed = CommentLines.trim(text, range) ?: return null
        return CommentLines.source(text, trimmed)?.let { trimmed to it }
    }

    // ───── الفتح ─────

    /** يفتح الملف عند سطور تعليق: على الفرع الحالي إن بقيت السطور كما هي، وإلا على النسخة التي كُتب عليها. */
    suspend fun open(c: Comment) {
        val entry = model.state.repo(c.repoId) ?: return
        val onBranch = withContext(Dispatchers.IO) {
            val repo = model.repoForId(entry.id) ?: return@withContext null
            val tip = runCatching { repo.resolveCommit(entry.branch)?.name }.getOrNull() ?: return@withContext null
            CommentPlacement.place(listOf(c), tip, reader(entry.id, c.path)).firstOrNull()?.range
        }
        model.navigate(
            if (onBranch != null) Location.File(entry.id, c.path, null, line = onBranch.line, lineEnd = onBranch.lineEnd)
            else Location.File(entry.id, c.path, c.commit, line = c.line, lineEnd = c.lineEnd),
        )
    }

    /** يفتح الملف عند سطور نقاش: على الفرع إن بقيت كما هي، وإلا على نسخته، وإلا على GitHub. */
    suspend fun open(repoId: String, thread: RemoteThread) {
        val entry = model.state.repo(repoId) ?: return
        val root = thread.root
        // تعليق على الـ commit كله أو في محادثة Pull Request بلا رابط سطر: لا ملف يُفتح
        if (!root.onFile) return model.browse(root.url)
        val target = withContext(Dispatchers.IO) {
            val repo = model.repoForId(entry.id) ?: return@withContext null
            val read = reader(entry.id, root.path)
            val tip = runCatching { repo.resolveCommit(entry.branch)?.name }.getOrNull()
            val onBranch = tip?.let { RemotePlacement.place(listOf(thread), it, read).firstOrNull()?.range }
            if (onBranch != null) return@withContext Location.File(entry.id, root.path, null, line = onBranch.line, lineEnd = onBranch.lineEnd)
            root.anchors.firstOrNull { a -> runCatching { read(a.commit) }.getOrNull() != null }
                ?.let { Location.File(entry.id, root.path, it.commit, line = it.line, lineEnd = it.lineEnd) }
        }
        if (target != null) model.navigate(target) else model.browse(root.url)
    }

    companion object {
        /** «تعليق مراجعة على Pull Request رقم 7» وما شابه. */
        fun sentLabel(sent: Sent): String = when (sent.target) {
            CommentTarget.REVIEW -> tr("تعليق مراجعة على Pull Request رقم ${sent.number ?: 0}", "Review comment on pull request #${sent.number ?: 0}")
            CommentTarget.COMMIT -> tr("تعليق على الـ commit", "Commit comment")
            CommentTarget.ISSUE -> tr("Issue رقم ${sent.number ?: 0}", "Issue #${sent.number ?: 0}")
        }

        /** أين نقاش من GitHub: مراجعة، أو Issue، أو محادثة Pull Request، أو commit. */
        fun remoteWhere(c: RemoteComment): String = when {
            c.target == CommentTarget.REVIEW -> tr("تعليق مراجعة على Pull Request رقم ${c.pull ?: 0}", "Review comment on pull request #${c.pull ?: 0}")
            c.target == CommentTarget.ISSUE && c.issue != null -> tr("Issue رقم ${c.issue}", "Issue #${c.issue}")
            c.target == CommentTarget.ISSUE -> tr("محادثة Pull Request رقم ${c.pull ?: 0}", "Pull request #${c.pull ?: 0} conversation")
            else -> tr("تعليق على الـ commit", "Commit comment")
        }

        /** حالة التعليق: لم يُرسل، ينتظر، يُرسَل، أُرسل إلى ...، أو يبقى على الجهاز لمستودع خارج GitHub. */
        fun status(c: Comment, sending: Boolean, sendable: Boolean): String {
            val sent = c.sent
            return when {
                sent != null -> sentLabel(sent)
                sending -> tr("يُرسَل…", "Sending…")
                c.queued -> tr("ينتظر الإرسال", "Waiting to be sent")
                !sendable -> tr("يبقى على هذا الجهاز", "Stays on this device")
                else -> tr("لم يُرسل بعد", "Not sent yet")
            }
        }

        /** سبب رفض GitHub لتعليق، وما يمكن فعله. */
        fun failureText(f: SendFailure, reply: Boolean = false): String {
            val permission = f.permission
            return when {
                f.status == 410 -> tr("الـ Issues مطفأة في هذا المستودع، فلا مكان يُرسل إليه التعليق.", "Issues are turned off in this repository, so the comment has nowhere to go.")
                reply && f.kind == GitHubErrorKind.NOT_FOUND -> tr("لم يجد GitHub هذا النقاش: حُذف، أو أن الدخول الحالي لا يشمل المستودع.", "GitHub did not find this discussion: it was deleted, or the current sign-in does not include the repository.")
                f.kind == GitHubErrorKind.FORBIDDEN && permission != null ->
                    if (permission.startsWith("pull_requests=read")) tr("الدخول الحالي لا يقرأ الـ Pull Requests (GitHub يطلب: $permission). الإرسال كـ Issue ممكن.", "The current sign-in cannot read pull requests (GitHub asks for: $permission). You can send it as an issue.")
                    else tr("الدخول الحالي لا يسمح بهذا. GitHub يطلب الصلاحية: $permission", "The current sign-in does not allow this. GitHub asks for the permission: $permission")
                f.kind == GitHubErrorKind.NOT_FOUND -> tr("لم يجد GitHub هذا المستودع بالدخول الحالي. يلزم أن يشمله الدخول.", "GitHub did not find this repository with the current sign-in. The sign-in must include it.")
                else -> tr("رفض GitHub: ${f.message}", "GitHub refused: ${f.message}")
            }
        }

        fun typeLabel(type: CommentType): String = when (type) {
            CommentType.NOTE -> tr("ملاحظة", "Note")
            CommentType.QUESTION -> tr("سؤال", "Question")
            CommentType.SUGGESTION -> tr("اقتراح", "Suggestion")
            CommentType.ERROR -> tr("خطأ", "Error")
        }

        /** «السطر 6» أو «السطور 3-4»، والمدى معزول فلا ينقلب بعد كلمة عربية. */
        fun linesLabel(range: LineRange): String =
            (if (range.count == 1) tr("السطر ", "Line ") else tr("السطور ", "Lines ")) + "⁦$range⁩"
    }
}
