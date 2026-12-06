package io.github.ehabshweiki.docsreader.core

/** قراءة diff ملف واحد بالصيغة الموحَّدة (الحقل patch عند GitHub): أين يقع سطر من النسخة الجديدة فيه. */
object Patch {
    private val HUNK = Regex("""^@@ -\d+(?:,\d+)? \+(\d+)(?:,\d+)? @@""")

    /** موضع سطر في الـ diff ورقم المقطع (hunk) الذي يقع فيه. */
    data class Place(val position: Int, val hunk: Int)

    /**
     * موضع السطر [line] (من النسخة الجديدة، يبدأ من 1) في الـ diff، أو null إن لم يظهر فيه.
     * الموضع كما يعدّه GitHub: السطر الذي يلي أول @@ هو 1، ويستمر العدّ عبر المقاطع وسطور @@ التالية.
     */
    fun place(patch: String, line: Int): Place? {
        var position = 0
        var hunk = 0
        var newLine = 0
        var started = false
        for (text in patch.split('\n')) {
            val header = HUNK.find(text)
            if (header != null) {
                if (started) position++
                started = true
                hunk++
                newLine = header.groupValues[1].toInt()
                continue
            }
            if (!started) continue
            position++
            when (text.firstOrNull()) {
                '+', ' ' -> {
                    if (newLine == line) return Place(position, hunk)
                    newLine++
                }
                // سطر محذوف، أو «\ No newline at end of file»: له موضع وليس له رقم في النسخة الجديدة
                else -> Unit
            }
        }
        return null
    }

    /** السطر من النسخة الجديدة عند موضع في الـ diff، أو null إن كان الموضع سطراً محذوفاً أو خارج الـ diff. */
    fun lineAt(patch: String, position: Int): Int? {
        var at = 0
        var newLine = 0
        var started = false
        for (text in patch.split('\n')) {
            val header = HUNK.find(text)
            if (header != null) {
                if (started) at++
                started = true
                newLine = header.groupValues[1].toInt()
                if (at == position) return null
                continue
            }
            if (!started) continue
            at++
            val counts = text.firstOrNull() == '+' || text.firstOrNull() == ' '
            if (at == position) return if (counts) newLine else null
            if (counts) newLine++
        }
        return null
    }

    /** هل السطور كلها ظاهرة في الـ diff وفي مقطع واحد منه (شرط GitHub لتعليق على عدة سطور). */
    fun contains(patch: String, range: LineRange): Boolean {
        val first = place(patch, range.line) ?: return false
        val last = place(patch, range.lineEnd) ?: return false
        return first.hunk == last.hunk
    }
}

/** نص التعليق كما يُرسَل إلى GitHub. النوع بادئة في أوله على طريقة Conventional Comments (ADR-0005). */
object CommentText {
    private const val TITLE_MAX = 80

    fun prefix(type: CommentType): String = "**${type.name.lowercase()}:**"

    /** نوع تعليق قُرئ من GitHub إن بدأ ببادئة من بادئاتنا، ونصه بعدها. */
    fun parse(body: String): Pair<CommentType?, String> {
        val text = body.trimStart()
        val type = CommentType.entries.firstOrNull { text.startsWith(prefix(it), ignoreCase = true) } ?: return null to body
        return type to text.substring(prefix(type).length).trimStart()
    }

    /** سياج شيفرة أطول من أي سياج داخل النص، فلا يقطعه النص. */
    private fun fence(text: String): String {
        val longest = Regex("`+").findAll(text).maxOfOrNull { it.value.length } ?: 0
        return "`".repeat(maxOf(3, longest + 1))
    }

    private fun block(text: String, info: String = ""): String {
        val f = fence(text)
        return "$f$info\n${text.trimEnd('\n')}\n$f"
    }

    private fun lead(c: Comment): String = when {
        // الردّ جزء من نقاش قائم: نصه كما هو
        c.replyTo != null -> c.body.trim()
        c.body.isBlank() -> prefix(c.type)
        else -> "${prefix(c.type)} ${c.body.trim()}"
    }

    fun reply(c: Comment): String = c.body.trim()

    /** الاقتراح مقارنةً نصية (قبل وبعد)، حيث لا يدعم GitHub زر «تطبيق الاقتراح». */
    private fun suggestionDiff(c: Comment): String? = c.suggestion?.let { new ->
        val old = c.quote.split('\n').joinToString("\n") { "- $it" }
        val added = new.trimEnd('\n').split('\n').joinToString("\n") { "+ $it" }
        block("$old\n$added", "diff")
    }

    /** تعليق مراجعة: الاقتراح كتلة suggestion يطبّقها صاحب الـ Pull Request بضغطة. */
    fun review(c: Comment): String = listOfNotNull(lead(c), c.suggestion?.let { block(it, "suggestion") }).joinToString("\n\n")

    /** تعليق على commit. */
    fun commit(c: Comment): String = listOfNotNull(lead(c), suggestionDiff(c)).joinToString("\n\n")

    /** عنوان الـ Issue: أول سطر من التعليق. */
    fun issueTitle(c: Comment): String {
        val first = c.body.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
            ?: return "${c.type.name.lowercase()}: ${c.path}"
        return if (first.length <= TITLE_MAX) first else first.take(TITLE_MAX - 1).trimEnd() + "…"
    }

    /** نص الـ Issue: التعليق، ثم رابط ثابت للسطور، ثم نصها (أو الاقتراح مقارنةً). */
    fun issueBody(c: Comment, permalink: String): String {
        val where = if (c.line == c.lineEnd) "line ${c.line}" else "lines ${c.line}-${c.lineEnd}"
        return listOf(lead(c), "[${c.path}, $where]($permalink):", suggestionDiff(c) ?: block(c.quote)).joinToString("\n\n")
    }

    /** رابط ثابت للسطور على موقع المنصة. ملفات Markdown تحتاج plain=1 ليشير الرابط إلى سطور المصدر. */
    fun permalink(remote: RemoteIdentity, c: Comment): String {
        val path = c.path.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val plain = if (FileKinds.isMarkdown(c.path)) "?plain=1" else ""
        val lines = if (c.line == c.lineEnd) "#L${c.line}" else "#L${c.line}-L${c.lineEnd}"
        return "https://${remote.host}/${remote.owner}/${remote.name}/blob/${c.commit}/$path$plain$lines"
    }
}

/**
 * يرسل تعليقاً بأول شكل يناسبه (ADR-0005):
 * - كُتب على آخر نسخة من فرع له Pull Request مفتوح، وسطوره ضمن ما غيّره: تعليق مراجعة.
 * - كُتب على commit بعينه، وسطوره ضمن ما غيّره ذلك الـ commit: تعليق على الـ commit.
 * - غير ذلك، أو بطلب المستخدم: Issue برابط ثابت للسطور.
 * والردّ على تعليق من GitHub يذهب إلى نقاشه: ردّ في المراجعة، أو تعليق جديد على السطر نفسه من الـ commit.
 * يرمي [GitHubException] إن رفض GitHub أو انقطع الاتصال.
 */
class CommentSender(private val api: GitHubApi, private val remote: RemoteIdentity) {
    fun send(c: Comment, now: Long = System.currentTimeMillis()): Sent {
        c.replyTo?.let { return reply(c, it, now) }
        val (target, posted) = when {
            c.asIssue -> null
            c.branch != null -> review(c)?.let { CommentTarget.REVIEW to it }
            else -> commitComment(c)?.let { CommentTarget.COMMIT to it }
        } ?: (CommentTarget.ISSUE to api.createIssue(remote, CommentText.issueTitle(c), CommentText.issueBody(c, CommentText.permalink(remote, c))))
        return Sent(target, posted.url, now, posted.number, posted.id)
    }

    /** الردّ لا يتحوّل إلى Issue: إن لم يعد نقاشه موجوداً فذلك رفض يُعرض للمستخدم. */
    private fun reply(c: Comment, to: ReplyTo, now: Long): Sent {
        val pull = to.pull
        val (target, posted) = if (pull != null) {
            CommentTarget.REVIEW to api.replyToReviewComment(remote, pull, to.id, CommentText.reply(c))
        } else {
            // تعليقات الـ commit بلا نقاشات: الردّ تعليق جديد على السطر نفسه
            CommentTarget.COMMIT to (commitComment(c) ?: throw GitHubException(GitHubErrorKind.NOT_FOUND, "The commented line is no longer on GitHub", 404))
        }
        return Sent(target, posted.url, now, posted.number, posted.id)
    }

    private fun review(c: Comment): Posted? {
        val pull = api.openPull(remote, c.branch ?: return null) ?: return null
        return try {
            api.createReviewComment(remote, pull.number, c.commit, c.path, c.range, CommentText.review(c))
        } catch (e: GitHubException) {
            // 422: السطور ليست ضمن ما غيّره الـ Pull Request، أو الـ commit ليس منه
            if (e.status == 422) null else throw e
        }
    }

    private fun commitComment(c: Comment): Posted? {
        val patch = try {
            api.commitPatch(remote, c.commit, c.path)
        } catch (e: GitHubException) {
            // commit لم يعد على GitHub (أُعيدت كتابة الفرع): الـ Issue سيقول إن كان المستودع نفسه غير متاح
            if (e.status == 404 || e.status == 422) null else throw e
        } ?: return null
        if (!Patch.contains(patch, c.range)) return null
        val position = Patch.place(patch, c.lineEnd)?.position ?: return null
        return api.createCommitComment(remote, c.commit, c.path, position, CommentText.commit(c))
    }
}
