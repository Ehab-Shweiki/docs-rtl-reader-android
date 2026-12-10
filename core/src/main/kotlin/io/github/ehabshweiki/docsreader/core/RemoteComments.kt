package io.github.ehabshweiki.docsreader.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File

/** سطور من ملف في commit بعينه. */
@Serializable
data class Anchor(val commit: String, val line: Int, val lineEnd: Int) {
    val range: LineRange get() = LineRange(line, lineEnd)
}

/**
 * تعليق قُرئ من GitHub: تعليق مراجعة على Pull Request، أو تعليق على commit، أو Issue (وتعليقاته) ربط بسطر في ملف،
 * أو تعليق في المحادثة العامة لـ Pull Request.
 * يُحفظ على الجهاز ليُقرأ بلا اتصال، ويُستبدل كله عند كل تحديث للمستودع.
 */
@Serializable
data class RemoteComment(
    val id: Long,
    /** REVIEW أو COMMIT أو ISSUE (Issue ربط بسطر في ملف، أو تعليق عام على Pull Request). */
    val target: CommentTarget,
    val path: String,
    /** السطور كما كانت حين كُتب التعليق. */
    val anchor: Anchor,
    /** أين يضعه GitHub الآن على آخر نسخة من الـ Pull Request، إن بقي عليها واختلف عن [anchor]. */
    val current: Anchor? = null,
    val author: String,
    val body: String,
    val createdAt: Long,
    val url: String,
    /** رقم الـ Pull Request لتعليق المراجعة، أو لتعليق في محادثته العامة. */
    val pull: Int? = null,
    /** لردّ في نقاش مراجعة أو Issue: معرّف أول تعليق فيه. */
    val replyTo: Long? = null,
    /** رقم الـ Issue الذي ينتمي إليه التعليق (الـ Issue نفسه وتعليقاته). */
    val issue: Int? = null,
    /** عنوان الـ Issue، في أول تعليق من نقاشه. */
    val title: String? = null,
    /** الـ Issue مغلق. */
    val closed: Boolean = false,
) {
    /** معرّف النقاش: أول تعليق فيه. */
    val thread: Long get() = replyTo ?: id

    /** له موضع في ملف: مسار وسطر. تعليق على الـ commit كله أو على محادثة الـ Pull Request بلا رابط سطر لا موضع له. */
    val onFile: Boolean get() = path.isNotEmpty() && anchor.line >= 1

    /** المواضع التي يُجرَّب رسمه عليها، بالترتيب. ما بلا سطر (تعليق على الـ commit أو الـ Pull Request كله) لا موضع له. */
    val anchors: List<Anchor> get() = listOfNotNull(anchor, current).filter { it.line >= 1 }
}

/** نقاش: تعليق والردود عليه، الأقدم أولاً. تعليق على commit نقاش من تعليق واحد. */
data class RemoteThread(val comments: List<RemoteComment>) {
    val root: RemoteComment get() = comments.first()
    val id: Long get() = root.thread

    /**
     * ما يلزم للردّ على هذا النقاش: ردّ في مراجعة، أو تعليق على الـ Issue، أو تعليق جديد في محادثة الـ Pull Request،
     * أو (لتعليق commit) تعليق جديد على السطر نفسه.
     */
    fun replyTo(): ReplyTo = ReplyTo(
        id = id,
        pull = root.pull.takeIf { root.target == CommentTarget.REVIEW },
        author = comments.last().author,
        // محادثة الـ Pull Request تُرسَل تعليقاً على رقمه كما يُرسَل تعليق الـ Issue
        issue = if (root.target == CommentTarget.ISSUE) root.issue ?: root.pull else null,
    )

    companion object {
        /** يجمع التعليقات في نقاشات، بترتيب أول تعليق في كل منها. ردّ حُذف أصله يبدأ نقاشه. */
        fun of(comments: List<RemoteComment>): List<RemoteThread> =
            comments.sortedWith(compareBy({ it.createdAt }, { it.id }))
                // معرّفات الأنواع من تسلسلات مختلفة عند GitHub: لا يُدمج نقاشان من نوعين لتشابه رقميهما
                .groupBy { it.target to it.thread }
                .values.map { list -> RemoteThread(list.sortedBy { if (it.replyTo == null) 0 else 1 }) }
    }
}

/**
 * ما أرسله المستخدم من التطبيق، للتعرّف عليه حين يُقرأ من GitHub: ما كُتب في التطبيق يبقى بهيئته
 * (لون نوعه، بلا @) وما كتبه غيره أو كتبه المستخدم نفسه على GitHub يُعرض بهيئة GitHub (شارة بنفسجية بـ @)،
 * ليُعرف من أين جاء كل تعليق. المطابقة بنوع التعليق ومعرّفه عند GitHub.
 */
class SentIndex(mine: Collection<Comment>) {
    private val byRemote: Map<Pair<CommentTarget, Long>, Comment> = mine.mapNotNull { c ->
        val sent = c.sent ?: return@mapNotNull null
        val id = sent.remoteId ?: return@mapNotNull null
        (sent.target to id) to c
    }.toMap()

    /** تعليق المستخدم الذي صار [c] على GitHub؛ null إن لم يُكتب في التطبيق. */
    fun of(c: RemoteComment): Comment? = byRemote[c.target to c.id]
}

/** نقاش وموضعه في النسخة المعروضة من الملف، والموضع الأصلي الذي عُثر عليه منه. */
data class RemoteMark(val thread: RemoteThread, val range: LineRange, val anchor: Anchor)

/** تعليقات GitHub المحفوظة لكل مستودع (remote-comments.json). تُعاد قراءتها من GitHub، فتلفها لا يُفقد شيئاً. */
class RemoteCommentStore(private val file: File) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }
    private val serializer = MapSerializer(String.serializer(), ListSerializer(RemoteComment.serializer()))

    fun load(): Map<String, List<RemoteComment>> = try {
        if (file.exists()) json.decodeFromString(serializer, file.readText()) else emptyMap()
    } catch (_: Exception) {
        emptyMap()
    }

    @Synchronized
    fun save(comments: Map<String, List<RemoteComment>>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(serializer, comments))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}

/**
 * نتيجة قراءة المراجعة: رقم الـ Pull Request المفتوح للفرع (null إن لم يكن له واحد) وتعليقات مراجعته،
 * وتعليقات محادثته العامة؛ [conversation] null إن تعذّرت قراءتها، فيبقى ما حُفظ منها.
 */
data class ReviewRead(val pull: Int?, val comments: List<RemoteComment>, val conversation: List<RemoteComment>? = emptyList())

/** رابط ثابت لسطور من ملف في المستودع: ما يكتبه التطبيق في الـ Issue، وما ينسخه المستخدم من GitHub. */
data class FileLink(val ref: String, val path: String, val range: LineRange)

object FileLinks {
    /**
     * أول رابط في [text] إلى سطر أو سطور من ملف في مستودع [remote] (الخادم والمالك والاسم بلا مراعاة حالة الأحرف).
     * بلا سطر (blob/main/file.md) لا يُعدّ: لا موضع له في الملف. المرجع commit (7–40 خانة سداسية عشرية) أو فرع بلا شرطة مائلة.
     */
    fun find(remote: RemoteIdentity, text: String): FileLink? {
        val base = "https?://" + Regex.escape(remote.host) + "/" + Regex.escape(remote.owner) + "/" + Regex.escape(remote.name) + "/blob/"
        val regex = Regex(base + """([^/\s?#)>\]]+)/([^\s?#)>\]]+)(?:\?[^\s#)>\]]*)?#L(\d+)(?:C\d+)?(?:-L(\d+)(?:C\d+)?)?""", RegexOption.IGNORE_CASE)
        for (m in regex.findAll(text)) {
            val first = m.groupValues[3].toIntOrNull() ?: continue
            val last = m.groupValues[4].toIntOrNull() ?: first
            val range = runCatching { LineRange(minOf(first, last), maxOf(first, last)) }.getOrNull() ?: continue
            if (range.line < 1) continue
            val path = m.groupValues[2].split('/').joinToString("/") { runCatching { java.net.URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }.getOrDefault(it) }
            return FileLink(m.groupValues[1], path, range)
        }
        return null
    }
}

/** يقرأ من GitHub التعليقات التي تُعرض في مواضعها. يرمي [GitHubException] إن رفض GitHub أو انقطع الاتصال. */
class CommentFetcher(private val api: GitHubApi, private val remote: RemoteIdentity) {
    /** تعليقات المراجعة على الـ Pull Request المفتوح للفرع؛ قائمة فارغة إن لم يكن له واحد. */
    fun review(branch: String): List<RemoteComment> = readReview(branch).comments

    /** كـ [review] مع رقم الـ Pull Request، ليُقال للمستخدم ماذا قُرئ بالضبط. */
    fun readReview(branch: String): ReviewRead {
        val pull = api.openPull(remote, branch) ?: return ReviewRead(null, emptyList())
        val review = api.reviewComments(remote, pull.number)
        // فشل المحادثة العامة لا يُسقط المراجعة، إلا إن كان الرمز نفسه مرفوضاً
        val conversation = try {
            conversation(pull.number)
        } catch (e: GitHubException) {
            if (e.kind == GitHubErrorKind.UNAUTHORIZED) throw e else null
        }
        return ReviewRead(pull.number, review, conversation)
    }

    /**
     * المحادثة العامة لـ Pull Request: كل تعليق نقاش قائم بذاته (لا ترتيب ردود فيها عند GitHub).
     * ما فيه رابط ثابت لسطر من ملف يُرسم في موضعه، وغيره بمسار فارغ يُعرض في قائمة التعليقات ويُفتح على GitHub.
     */
    fun conversation(pull: Int): List<RemoteComment> = api.issueComments(remote, pull).map { c ->
        val link = FileLinks.find(remote, c.body)
        RemoteComment(
            id = c.id, target = CommentTarget.ISSUE, path = link?.path.orEmpty(),
            anchor = Anchor(link?.ref.orEmpty(), link?.range?.line ?: 0, link?.range?.lineEnd ?: 0),
            author = c.author, body = c.body, createdAt = c.createdAt, url = c.url, pull = pull,
        )
    }

    /**
     * الـ Issues التي ربطت سطراً في ملف من هذا المستودع (برابط ثابت في نصها)، وتعليقاتها. يُرسم الـ Issue في موضع السطر،
     * وردوده في نقاشه. معرّف أول تعليق هو معرّف الـ Issue العام، وهو ما أعاده GitHub عند إرساله من التطبيق.
     * ما بلا رابط إلى سطر لا يُقرأ: ليس تعليقاً على ملف.
     */
    fun issues(): List<RemoteComment> {
        val out = ArrayList<RemoteComment>()
        for (issue in api.issues(remote)) {
            val link = FileLinks.find(remote, issue.body) ?: continue
            val anchor = Anchor(link.ref, link.range.line, link.range.lineEnd)
            out += RemoteComment(
                id = issue.id, target = CommentTarget.ISSUE, path = link.path, anchor = anchor, author = issue.author, body = issue.body,
                createdAt = issue.createdAt, url = issue.url, issue = issue.number, title = issue.title, closed = issue.closed,
            )
            if (issue.comments > 0) {
                api.issueComments(remote, issue.number).mapTo(out) { c ->
                    RemoteComment(
                        id = c.id, target = CommentTarget.ISSUE, path = link.path, anchor = anchor, author = c.author, body = c.body,
                        createdAt = c.createdAt, url = c.url, replyTo = issue.id, issue = issue.number, closed = issue.closed,
                    )
                }
            }
        }
        return out
    }

    /**
     * التعليقات على سطور من commit. موضعها عند GitHub رقم في diff الـ commit، فيُحوَّل إلى سطر
     * من الملف بالـ diff نفسه. ما كان على سطر محذوف لا يُعرض.
     * GitHub لا يجمعها في نقاشات: ما على السطر نفسه يُجعل هنا نقاشاً واحداً، أوله الأقدم.
     */
    fun commit(sha: String): List<RemoteComment> = convert(sha, api.commitComments(remote, sha))

    /**
     * تعليقات كل الـ commits في المستودع، لا ما علّق عليه المستخدم وحده: من كتب على commit من موقع GitHub
     * يراه هنا بعد التحديث. تُطلب مسارات الـ diff لما له موضع في ملف فقط.
     */
    fun commits(): List<RemoteComment> =
        api.repoCommitComments(remote).groupBy { it.sha }.flatMap { (sha, raw) -> convert(sha, raw) }

    /**
     * ما على سطر في ملف يُرسم في موضعه. ما على الـ commit كله بلا ملف يُحفظ بمسار فارغ (anchor.line = 0):
     * لا يُرسم في ملف، ويُعرض في قائمة التعليقات ويُفتح على GitHub.
     */
    private fun convert(sha: String, raw: List<RawCommitComment>): List<RemoteComment> {
        if (raw.isEmpty()) return emptyList()
        val patches = HashMap<String, String?>()
        val placed = raw.mapNotNull { c ->
            val path = c.path
            val line = when {
                path == null -> 0
                c.position == null -> c.line
                else -> patches.getOrPut(path) { api.commitPatch(remote, sha, path) }?.let { Patch.lineAt(it, c.position) } ?: c.line
            } ?: return@mapNotNull null
            RemoteComment(
                id = c.id, target = CommentTarget.COMMIT, path = path.orEmpty(), anchor = Anchor(sha, line, line),
                author = c.author, body = c.body, createdAt = c.createdAt, url = c.url,
            )
        }.sortedWith(compareBy({ it.createdAt }, { it.id }))
        val first = HashMap<Pair<String, Int>, Long>()
        return placed.map { c ->
            // تعليقات الـ commit كله لا تُجمع: لكل منها نقاشه
            if (c.path.isEmpty()) return@map c
            val root = first.getOrPut(c.path to c.anchor.line) { c.id }
            if (root == c.id) c else c.copy(replyTo = root)
        }
    }
}

object RemotePlacement {
    /**
     * أين تُرسم نقاشات ملف على نسخة معيّنة منه: يُتبَّع أول تعليق في النقاش من موضعه الأصلي،
     * وإن لم يوجد ذلك الـ commit محلياً فمن الموضع الذي يضعه فيه GitHub الآن.
     */
    fun place(threads: List<RemoteThread>, commit: String, read: (commit: String) -> String?): List<RemoteMark> {
        val anchors = threads.flatMap { t -> t.root.anchors.map { t to it } }
        val located = CommentPlacement.locate(anchors, commit, { it.second }, read)
        // أول موضع نجح لكل نقاش
        return located.distinctBy { it.first.first.id }.map { (pair, range) -> RemoteMark(pair.first, range, pair.second) }
    }
}
