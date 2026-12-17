package io.github.ehabshweiki.repolens.core

/**
 * طلب إلى GitHub بحساب المستودع [repoId] (P4.43): الحساب الذي رُبط به وحده، فلا يُرسَل تعليق مستودع بحساب
 * غيره. null إن لم يكن له حساب على GitHub. كلٌّ من التطبيقين يجدّد الرمز المرفوض قبل موعده مرة.
 */
interface GitHubCalls {
    fun <T> call(repoId: String, block: (GitHubApi) -> T): Result<T>?
}

/** ما انتهت إليه جولة إرسال، لتقوله الواجهة. */
data class QueueOutcome(
    /** ما أُرسل في هذه الجولة. */
    val sent: Int = 0,
    /** ما أُرسل منها مراجعةً واحدة، ورقم الـ Pull Request. */
    val grouped: Int = 0,
    val groupedPull: Int? = null,
    /** آخر ما أُرسل، لرابطه. */
    val last: Sent? = null,
    /** ما رفضه GitHub، وسببه محفوظ مع كل تعليق. */
    val refused: Int = 0,
    /** سبب مؤقت أوقف الطابور (انقطاع، حدّ الطلبات، عطل في GitHub، رمز مرفوض)؛ تعليقاته باقية فيه. */
    val stopped: GitHubErrorKind? = null,
    /** المستودع الذي أوقف طلبُه الطابور: برمز مرفوض يُخرج حسابه وحده. */
    val stoppedRepo: String? = null,
    /** ما بقي في الطابور بعدها. */
    val waiting: Int = 0,
    /** بقي منها ما لا حساب لمستودعه: ينتظر في الطابور إلى أن يُختار له حساب. */
    val signedOut: Boolean = false,
)

/**
 * طابور إرسال التعليقات إلى GitHub، كما يرسله التطبيقان: بالترتيب، وتعليقات المراجعة على الفرع نفسه والـ commit
 * نفسه مراجعةً واحدة (إشعار واحد للمراجِع)، وما لا يصلح لمجموعة يُرسل وحده بشكله ([CommentSender]).
 * سبب مؤقت يوقف الطابور وتبقى تعليقاته فيه، وغيره يُسجَّل سبباً تحت التعليق ويخرج من الطابور.
 *
 * [comments] تعليقات المستخدم كما هي الآن، و[update] يغيّر تعليقاً بمعرّفه، و[remoteOf] موضع المستودع على GitHub
 * إن أمكن الإرسال إليه، و[sending] يبلّغ ما يُرسل الآن. يُستدعى [run] خارج خيط الواجهة.
 */
class CommentQueue(
    private val comments: () -> List<Comment>,
    private val update: (id: String, f: (Comment) -> Comment) -> Unit,
    private val remoteOf: (repoId: String) -> RemoteIdentity?,
    private val sending: (ids: Collection<String>, on: Boolean) -> Unit,
    private val github: GitHubCalls,
) {
    fun run(): QueueOutcome {
        val tried = HashSet<String>()
        var sentCount = 0
        var lastSent: Sent? = null
        var refused = 0
        var stopped: GitHubErrorKind? = null
        var stoppedRepo: String? = null
        var grouped = 0
        var groupedPull: Int? = null
        var signedOut = false
        // ما رُفضت مجموعته: يُرسل كل واحد وحده، ولا تُجرَّب له مجموعة أخرى
        val noGroup = HashSet<String>()

        fun failed(error: Throwable?, ids: List<String>, repoId: String) {
            val github = error as? GitHubException
            when (github?.kind) {
                GitHubErrorKind.NETWORK, GitHubErrorKind.RATE_LIMITED, GitHubErrorKind.SERVER, GitHubErrorKind.UNAUTHORIZED -> {
                    stopped = github.kind
                    stoppedRepo = repoId
                }
                else -> {
                    refused += ids.size
                    val failure = SendFailure(
                        github?.kind ?: GitHubErrorKind.INVALID,
                        error?.message ?: error?.javaClass?.simpleName.orEmpty(),
                        github?.status,
                        github?.requiredPermission,
                    )
                    ids.forEach { id -> update(id) { it.copy(queued = false, failure = failure) } }
                }
            }
        }

        while (stopped == null) {
            val all = comments()
            val next = all.firstOrNull { it.queued && !it.isSent && it.id !in tried } ?: break
            tried += next.id
            val remote = remoteOf(next.repoId)
            if (remote == null) {
                update(next.id) { it.copy(queued = false) }
                continue
            }
            val group = if (next.branch == null || next.replyTo != null || next.asIssue || next.id in noGroup) emptyList() else listOf(next) + all.filter {
                it.queued && !it.isSent && it.id !in tried && it.id !in noGroup && it.repoId == next.repoId && it.branch == next.branch &&
                    it.commit == next.commit && it.replyTo == null && !it.asIssue
            }
            if (group.size >= 2) {
                group.forEach { tried += it.id }
                val ids = group.map { it.id }
                sending(ids, true)
                val result = github.call(next.repoId) { CommentSender(it, remote).sendReviewGroup(group) }
                sending(ids, false)
                // لا حساب لهذا المستودع: تبقى في الطابور، ويمضي غيرها
                if (result == null) {
                    signedOut = true
                    continue
                }
                val sentMap = result.getOrNull()
                if (sentMap != null) {
                    group.forEach { c -> update(c.id) { it.copy(sent = sentMap[c.id], queued = false, failure = null) } }
                    sentCount += group.size
                    grouped += group.size
                    lastSent = sentMap.values.last()
                    groupedPull = lastSent.number
                    continue
                }
                if (result.isFailure) {
                    failed(result.exceptionOrNull(), ids, next.repoId)
                    continue
                }
                // لا تصلح مجموعةً (لا Pull Request مفتوح، أو سطر خارج ما غُيّر): يُرسل كل تعليق وحده فيأخذ شكله
                noGroup += ids
                ids.drop(1).forEach { tried -= it }
            }
            sending(listOf(next.id), true)
            val result = github.call(next.repoId) { CommentSender(it, remote).send(next) }
            sending(listOf(next.id), false)
            if (result == null) {
                signedOut = true
                continue
            }
            val sent = result.getOrNull()
            if (sent != null) {
                update(next.id) { it.copy(sent = sent, queued = false, failure = null) }
                sentCount++
                lastSent = sent
                continue
            }
            failed(result.exceptionOrNull(), listOf(next.id), next.repoId)
        }
        val waiting = comments().count { it.queued && !it.isSent }
        return QueueOutcome(sentCount, grouped, groupedPull, lastSent, refused, stopped, stoppedRepo, waiting, signedOut)
    }

    companion object {
        /**
         * يضع التعليقات [ids] في الطابور: ما لم يُرسل منها وأمكن إرساله ([canSend]). [asIssue] يرسلها Issue مهما
         * كان موضعها، و null يُبقي لكل تعليق ما اختير له من قبل (لـ «إرسال الكل»). يمسح سبب رفض سابق.
         */
        fun enqueue(list: List<Comment>, ids: Collection<String>, asIssue: Boolean?, canSend: (repoId: String) -> Boolean): List<Comment> {
            val wanted = ids.toSet()
            return list.map { if (it.id in wanted && !it.isSent && canSend(it.repoId)) it.copy(queued = true, asIssue = asIssue ?: it.asIssue, failure = null) else it }
        }
    }
}

/** ما قرأته جولة واحدة من GitHub لمستودع: المراجعة ومحادثة الـ Pull Request، وتعليقات الـ commits، والـ Issues التي تربط سطراً. */
data class CommentRead(
    val branch: String,
    val review: ReviewRead,
    val commits: Result<List<RemoteComment>>,
    val issues: Result<List<RemoteComment>>,
) {
    /** كل ما قُرئ. */
    val all: List<RemoteComment> get() = review.comments + review.conversation.orEmpty() + commits.getOrNull().orEmpty() + issues.getOrNull().orEmpty()

    /**
     * المحفوظ لمستودع بعد هذه القراءة: كل نوع قُرئ يحلّ محل ما حُفظ منه (ولو فارغاً، فلا يبقى ما حُذف)،
     * وما تعذّرت قراءته يبقى كما حُفظ.
     */
    fun merge(current: List<RemoteComment>): List<RemoteComment> {
        var list = current.filterNot { it.target == CommentTarget.REVIEW } + review.comments
        review.conversation?.let { conv -> list = list.filterNot { it.target == CommentTarget.ISSUE && it.issue == null } + conv }
        commits.getOrNull()?.let { c -> list = list.filterNot { it.target == CommentTarget.COMMIT } + c }
        issues.getOrNull()?.let { i -> list = list.filterNot { it.target == CommentTarget.ISSUE && it.issue != null } + i }
        return list
    }

    /** عدد ما جاء جديداً من غير [login] منذ [before]. */
    fun fresh(before: List<RemoteComment>, login: String?): Int {
        val known = before.map { it.target to it.id }.toSet()
        return all.count { (it.target to it.id) !in known && it.author != login }
    }

    /** أول سبب لتعذّر قراءة جزء منها، ليُقال للمستخدم إن احتاج تصرّفاً (صلاحية ناقصة). */
    val problem: Throwable? get() = commits.exceptionOrNull() ?: issues.exceptionOrNull()

    companion object {
        /** يقرأ الجولة. الـ commits والـ Issues لا يُسقطان قراءة المراجعة: كلٌّ منهما قد يُرفض وحده (Issues مطفأة، صلاحية ناقصة). */
        fun read(api: GitHubApi, remote: RemoteIdentity, branch: String): CommentRead {
            val fetcher = CommentFetcher(api, remote)
            return CommentRead(branch, fetcher.readReview(branch), runCatching { fetcher.commits() }, runCatching { fetcher.issues() })
        }
    }
}

/** علامة يرسمها العارض (`setComments`): نقاش من GitHub (`r` ومعرّفه) أو تعليق للمستخدم أو عنصر إضافي منه (`id#n`). */
data class ViewerMark(val id: String, val line: Int, val lineEnd: Int, val type: String)

object CommentMarks {
    /** تعليقات المستخدم على ملف، إلا ما أرسله ثم قُرئ من GitHub: يُعرض مرة واحدة، في نقاشه. */
    fun own(all: List<Comment>, fileRemote: List<RemoteComment>, repoId: String, path: String): List<Comment> {
        val onGitHub = fileRemote.map { it.target to it.id }.toSet()
        return all.filter { c -> c.repoId == repoId && c.path == path && c.sent?.let { (it.target to it.remoteId) in onGitHub } != true }
    }

    /** كل عنصر إضافي علامةٌ مستقلة تُتبَّع كما يُتبَّع التعليق، ولمستها تفتح التعليق نفسه. */
    fun parts(mine: List<Comment>): List<Comment> =
        mine.flatMap { c -> c.more.mapIndexed { i, p -> c.copy(id = "${c.id}#$i", line = p.line, lineEnd = p.lineEnd, more = emptyList(), sentence = null) } }

    /**
     * ما يُرسم: النقاشات أولاً بلون نوع تعليق المستخدم إن بدأه من التطبيق، وإلا `remote`؛ ثم تعليقاته وعناصرها،
     * إلا الردود على نقاش مرسوم (تُعرض داخله).
     */
    fun viewerList(remote: List<RemoteMark>, mine: List<CommentMark>, sentIndex: SentIndex): List<ViewerMark> {
        val threads = remote.map { it.thread.id }.toSet()
        return remote.map { m ->
            val type = sentIndex.of(m.thread.root)?.takeIf { it.replyTo == null }?.type?.name?.lowercase() ?: "remote"
            ViewerMark("r${m.thread.id}", m.range.line, m.range.lineEnd, type)
        } + mine.filter { it.comment.replyTo?.id !in threads }.map { m ->
            ViewerMark(m.comment.id, m.range.line, m.range.lineEnd, m.comment.type.name.lowercase())
        }
    }
}
