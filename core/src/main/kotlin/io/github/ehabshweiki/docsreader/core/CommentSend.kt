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

    /** الجملة المحدّدة داخل العنصر، اقتباساً بعد النص. */
    private fun sentence(c: Comment): String? =
        c.sentence?.trim()?.takeIf { it.isNotEmpty() }?.lines()?.joinToString("\n") { "> $it" }

    /** العناصر الأخرى في التعليق: رابط ثابت لكل منها، يعرضه GitHub مقطعاً من الملف. */
    private fun alsoOn(c: Comment, remote: RemoteIdentity?): String? {
        if (c.more.isEmpty() || remote == null) return null
        return "Also on:\n" + c.more.joinToString("\n") { p -> "- " + permalink(remote, c, p.range) }
    }

    fun reply(c: Comment): String = c.body.trim()

    /** الاقتراح مقارنةً نصية (قبل وبعد)، حيث لا يدعم GitHub زر «تطبيق الاقتراح». */
    private fun suggestionDiff(c: Comment): String? = c.suggestion?.let { new ->
        val old = c.quote.split('\n').joinToString("\n") { "- $it" }
        val added = new.trimEnd('\n').split('\n').joinToString("\n") { "+ $it" }
        block("$old\n$added", "diff")
    }

    /** تعليق مراجعة: الاقتراح كتلة suggestion يطبّقها صاحب الـ Pull Request بضغطة. */
    fun review(c: Comment, remote: RemoteIdentity? = null): String =
        listOfNotNull(lead(c), sentence(c), alsoOn(c, remote), c.suggestion?.let { block(it, "suggestion") }).joinToString("\n\n")

    /** تعليق على commit. */
    fun commit(c: Comment, remote: RemoteIdentity? = null): String =
        listOfNotNull(lead(c), sentence(c), alsoOn(c, remote), suggestionDiff(c)).joinToString("\n\n")

    /** عنوان الـ Issue: أول سطر من التعليق. */
    fun issueTitle(c: Comment): String {
        val first = c.body.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
            ?: return "${c.type.name.lowercase()}: ${c.path}"
        return if (first.length <= TITLE_MAX) first else first.take(TITLE_MAX - 1).trimEnd() + "…"
    }

    /** نص الـ Issue: التعليق، ثم رابط ثابت للسطور، ثم نصها (أو الاقتراح مقارنةً). */
    fun issueBody(c: Comment, permalink: String, remote: RemoteIdentity? = null): String {
        fun where(r: LineRange) = if (r.count == 1) "line ${r.line}" else "lines ${r.line}-${r.lineEnd}"
        val first = listOf("[${c.path}, ${where(c.range)}]($permalink):", suggestionDiff(c) ?: block(c.quote))
        // كل عنصر آخر برابطه ونصه
        val more = if (remote == null) emptyList() else c.more.flatMap { p -> listOf("[${c.path}, ${where(p.range)}](${permalink(remote, c, p.range)}):", block(p.quote)) }
        return (listOfNotNull(lead(c), sentence(c)) + first + more).joinToString("\n\n")
    }

    /** رابط ثابت للسطور على موقع المنصة. ملفات Markdown تحتاج plain=1 ليشير الرابط إلى سطور المصدر. */
    fun permalink(remote: RemoteIdentity, c: Comment, range: LineRange = c.range): String {
        val path = c.path.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val plain = if (FileKinds.isMarkdown(c.path)) "?plain=1" else ""
        val lines = if (range.count == 1) "#L${range.line}" else "#L${range.line}-L${range.lineEnd}"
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
        } ?: (CommentTarget.ISSUE to api.createIssue(remote, CommentText.issueTitle(c), CommentText.issueBody(c, CommentText.permalink(remote, c), remote)))
        return Sent(target, posted.url, now, posted.number, posted.id)
    }

    /**
     * يرسل تعليقات مراجعة كتبها المستخدم على آخر نسخة من فرع واحد (وعلى commit واحد) **مراجعةً واحدة** على
     * الـ Pull Request، فيصل المراجِع إشعار واحد لا إشعار لكل تعليق. يعيد ما أُرسل بمعرّف كل تعليق،
     * أو null إن لم يمكن إرسالها مجموعة (لا Pull Request مفتوح، أو رفض GitHub سطراً منها)، فيرسلها المستدعي
     * واحداً واحداً، ولكل منها شكله. الردود والـ Issues والتعليقات على commit لا تدخل مجموعة.
     */
    fun sendReviewGroup(group: List<Comment>, now: Long = System.currentTimeMillis()): Map<String, Sent>? {
        val first = group.firstOrNull() ?: return null
        val branch = first.branch ?: return null
        if (group.size < 2 || group.any { it.branch != branch || it.commit != first.commit || it.replyTo != null || it.asIssue }) return null
        val pull = api.openPull(remote, branch) ?: return null
        val items = group.map { ReviewItem(it.path, it.range, CommentText.review(it, remote)) }
        val review = try {
            api.createReview(remote, pull.number, first.commit, items)
        } catch (e: GitHubException) {
            // 422: سطر منها ليس ضمن ما غيّره الـ Pull Request: يرفض GitHub المراجعة كلها
            if (e.status == 422) return null else throw e
        }
        // GitHub لا يعيد ما أنشأه في جواب المراجعة: يُقرأ من المراجعة لمعرّف كل تعليق ورابطه
        val made = try { api.reviewCommentsOf(remote, pull.number, review.id ?: 0) } catch (_: GitHubException) { emptyList() }
        val unused = made.toMutableList()
        return group.zip(items).associate { (c, item) ->
            val hit = unused.firstOrNull { it.path == item.path && it.body == item.body }?.also { unused.remove(it) }
            c.id to Sent(CommentTarget.REVIEW, hit?.url ?: review.url, now, pull.number, hit?.id)
        }
    }

    /** الردّ لا يتحوّل إلى Issue: إن لم يعد نقاشه موجوداً فذلك رفض يُعرض للمستخدم. */
    private fun reply(c: Comment, to: ReplyTo, now: Long): Sent {
        val pull = to.pull
        val issue = to.issue
        val (target, posted) = if (pull != null) {
            CommentTarget.REVIEW to api.replyToReviewComment(remote, pull, to.id, CommentText.reply(c))
        } else if (issue != null) {
            // Issue أو محادثة Pull Request العامة: الردّ تعليق جديد على الرقم نفسه
            CommentTarget.ISSUE to api.createIssueComment(remote, issue, CommentText.reply(c))
        } else {
            // تعليقات الـ commit بلا نقاشات: الردّ تعليق جديد على السطر نفسه
            CommentTarget.COMMIT to (commitComment(c) ?: throw GitHubException(GitHubErrorKind.NOT_FOUND, "The commented line is no longer on GitHub", 404))
        }
        return Sent(target, posted.url, now, posted.number, posted.id)
    }

    private fun review(c: Comment): Posted? {
        val pull = api.openPull(remote, c.branch ?: return null) ?: return null
        return try {
            api.createReviewComment(remote, pull.number, c.commit, c.path, c.range, CommentText.review(c, remote))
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
        return api.createCommitComment(remote, c.commit, c.path, position, CommentText.commit(c, remote))
    }
}
