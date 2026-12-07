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
 * تعليق قُرئ من GitHub: تعليق مراجعة على Pull Request، أو تعليق على commit.
 * يُحفظ على الجهاز ليُقرأ بلا اتصال، ويُستبدل كله عند كل تحديث للمستودع.
 */
@Serializable
data class RemoteComment(
    val id: Long,
    /** REVIEW أو COMMIT. الـ Issues لا تُعرض في مواضعها. */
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
    /** رقم الـ Pull Request لتعليق المراجعة. */
    val pull: Int? = null,
    /** لردّ في نقاش مراجعة: معرّف أول تعليق فيه. */
    val replyTo: Long? = null,
) {
    /** معرّف النقاش: أول تعليق فيه. */
    val thread: Long get() = replyTo ?: id

    /** المواضع التي يُجرَّب رسمه عليها، بالترتيب. */
    val anchors: List<Anchor> get() = listOfNotNull(anchor, current)
}

/** نقاش: تعليق والردود عليه، الأقدم أولاً. تعليق على commit نقاش من تعليق واحد. */
data class RemoteThread(val comments: List<RemoteComment>) {
    val root: RemoteComment get() = comments.first()
    val id: Long get() = root.thread

    companion object {
        /** يجمع التعليقات في نقاشات، بترتيب أول تعليق في كل منها. ردّ حُذف أصله يبدأ نقاشه. */
        fun of(comments: List<RemoteComment>): List<RemoteThread> =
            comments.sortedWith(compareBy({ it.createdAt }, { it.id }))
                .groupBy { it.thread }
                .values.map { list -> RemoteThread(list.sortedBy { if (it.replyTo == null) 0 else 1 }) }
    }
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

/** نتيجة قراءة المراجعة: رقم الـ Pull Request المفتوح للفرع (null إن لم يكن له واحد) وتعليقاته. */
data class ReviewRead(val pull: Int?, val comments: List<RemoteComment>)

/** يقرأ من GitHub التعليقات التي تُعرض في مواضعها. يرمي [GitHubException] إن رفض GitHub أو انقطع الاتصال. */
class CommentFetcher(private val api: GitHubApi, private val remote: RemoteIdentity) {
    /** تعليقات المراجعة على الـ Pull Request المفتوح للفرع؛ قائمة فارغة إن لم يكن له واحد. */
    fun review(branch: String): List<RemoteComment> = readReview(branch).comments

    /** كـ [review] مع رقم الـ Pull Request، ليُقال للمستخدم ماذا قُرئ بالضبط. */
    fun readReview(branch: String): ReviewRead {
        val pull = api.openPull(remote, branch) ?: return ReviewRead(null, emptyList())
        return ReviewRead(pull.number, api.reviewComments(remote, pull.number))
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
