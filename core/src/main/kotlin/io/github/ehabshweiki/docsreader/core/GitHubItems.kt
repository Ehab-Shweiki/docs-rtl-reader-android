package io.github.ehabshweiki.docsreader.core

/** حال Issue أو Pull Request. */
enum class ItemState { OPEN, CLOSED, MERGED }

/** Issue أو Pull Request كما يُعرض في قائمة المستودع وفي صفحته داخل التطبيق. */
data class GitHubItem(
    val number: Int,
    val pull: Boolean,
    val title: String,
    val body: String,
    val author: String,
    val createdAt: Long,
    val updatedAt: Long,
    val url: String,
    val state: ItemState,
    val draft: Boolean = false,
    /** عدد تعليقات المحادثة العامة. */
    val comments: Int = 0,
    val labels: List<String> = emptyList(),
    /** للـ Pull Request: فرعه وهدفه، وآخر commit في كلٍّ منهما كما يعرفه GitHub. */
    val head: String? = null,
    val base: String? = null,
    val headSha: String? = null,
    val baseSha: String? = null,
    /** فرعه في مستودع آخر (fork). */
    val fromFork: Boolean = false,
    val changedFiles: Int? = null,
    val additions: Int? = null,
    val deletions: Int? = null,
)

/** صفحة من قائمة، و[more] صحيح إن كان بعدها صفحة أخرى. */
data class ItemPage(val items: List<GitHubItem>, val more: Boolean)

enum class TalkKind { COMMENT, REVIEW, REVIEW_COMMENT }

/** ما كُتب في محادثة Issue أو Pull Request: تعليق، أو مراجعة، أو تعليق مراجعة على سطر. */
data class ItemEntry(
    val kind: TalkKind,
    val id: Long,
    val author: String,
    val body: String,
    val at: Long,
    val url: String,
    /** المراجعة: APPROVED أو CHANGES_REQUESTED أو COMMENTED أو DISMISSED. */
    val reviewState: String? = null,
    /** تعليق المراجعة: ملفه وسطره (null لسطر لم يعد في الـ diff). */
    val path: String? = null,
    val line: Int? = null,
    /** ردّ على تعليق مراجعة. */
    val replyTo: Long? = null,
)

/**
 * صفحة Issue أو Pull Request مكتوبة Markdown ليعرضها العارض نفسه (اتجاه كل فقرة، والمعادلات، والروابط):
 * العنوان، وحاله وكاتبه، ونصه، ثم محادثته بترتيبها. ونصوص الواجهة تأتي من المنصة.
 */
object ItemDocs {

    /** نصوص الصفحة بلغة الواجهة. */
    data class Words(
        val open: String,
        val closed: String,
        val merged: String,
        val draft: String,
        val noDescription: String,
        val approved: String,
        val changesRequested: String,
        val reviewed: String,
        val dismissed: String,
        val files: String,
        val noComments: String,
    )

    /**
     * يرتّب المحادثة: كل شيء بوقته، وردود تعليق المراجعة تحته مباشرة. مراجعة بلا نص ولا حكم (تعليقاتها على
     * السطور وحدها) لا تُعرض: تعليقاتها تظهر بأنفسها.
     */
    fun order(entries: List<ItemEntry>): List<ItemEntry> {
        val shown = entries.filter { e ->
            e.kind != TalkKind.REVIEW || e.body.isNotBlank() || e.reviewState == "APPROVED" || e.reviewState == "CHANGES_REQUESTED"
        }
        val ids = shown.filter { it.kind == TalkKind.REVIEW_COMMENT }.map { it.id }.toSet()
        val replies = shown.filter { it.kind == TalkKind.REVIEW_COMMENT && it.replyTo != null && it.replyTo in ids }.groupBy { it.replyTo }
        val roots = shown.filter { !(it.kind == TalkKind.REVIEW_COMMENT && it.replyTo != null && it.replyTo in ids) }
        return roots.sortedWith(compareBy({ it.at }, { it.id })).flatMap { r -> listOf(r) + replies[r.id].orEmpty().sortedBy { it.at } }
    }

    /**
     * الصفحة كاملة.
     * @param time يكتب وقتاً كما تعرضه الواجهة.
     */
    fun markdown(item: GitHubItem, entries: List<ItemEntry>, remote: RemoteIdentity?, words: Words, time: (Long) -> String): String {
        val out = StringBuilder()
        out.append("# ").append(escape(item.title)).append("\n\n")
        val state = when {
            item.state == ItemState.MERGED -> words.merged
            item.state == ItemState.CLOSED -> words.closed
            item.draft -> words.draft
            else -> words.open
        }
        // كل جزء معزول باتجاهه (FSI…PDI): «#7» و«@name» والتاريخ لا تتبادل أماكنها في سطر من اليمين
        val head = listOf("**$state**") + listOf(
            "#${item.number}",
            "@${escape(item.author)}",
            time(item.createdAt),
        ).map(::isolate) + item.labels.map { isolate("`${it.replace("`", "'")}`") }
        out.append(head.joinToString(" · ")).append("\n\n")
        if (item.pull && item.head != null && item.base != null) {
            val counts = listOfNotNull(
                item.changedFiles?.let { "$it ${words.files}" },
                if (item.additions != null && item.deletions != null) "+${item.additions} −${item.deletions}" else null,
            )
            out.append((isolate("`${item.head.replace("`", "'")}` → `${item.base.replace("`", "'")}`") + counts.joinToString("") { " · " + isolate(it) })).append("\n\n")
        }
        val body = item.body.trim()
        out.append(if (body.isEmpty()) "*${escape(words.noDescription)}*" else linkRefs(body, remote)).append("\n")
        val ordered = order(entries)
        if (ordered.isEmpty()) {
            out.append("\n---\n\n*").append(escape(words.noComments)).append("*\n")
            return out.toString()
        }
        for (e in ordered) {
            out.append("\n---\n\n")
            val parts = mutableListOf(isolate("**@${escape(e.author)}**"), isolate(time(e.at)))
            when (e.reviewState) {
                "APPROVED" -> parts += "✅ ${words.approved}"
                "CHANGES_REQUESTED" -> parts += "⛔ ${words.changesRequested}"
                "DISMISSED" -> parts += words.dismissed
                "COMMENTED" -> if (e.kind == TalkKind.REVIEW) parts += words.reviewed
            }
            if (e.kind == TalkKind.REVIEW_COMMENT && e.path != null) {
                val where = e.path + (e.line?.let { ":$it" } ?: "")
                val link = remote?.let { r -> item.headSha?.let { sha -> "https://${r.host}/${r.owner}/${r.name}/blob/$sha/${e.path}" + (e.line?.let { "#L$it" } ?: "") } }
                parts += isolate(if (link != null) "[`$where`]($link)" else "`$where`")
            }
            val text = e.body.trim()
            val block = parts.joinToString(" · ") + (if (text.isEmpty()) "" else "\n\n" + linkRefs(text, remote))
            // الردّ على تعليق مراجعة يُقتبس تحته، فيُعرف أنه في نقاشه
            val reply = e.replyTo != null && e.kind == TalkKind.REVIEW_COMMENT
            out.append(if (reply) block.lines().joinToString("\n") { if (it.isEmpty()) ">" else "> $it" } else block).append("\n")
        }
        return out.toString()
    }

    /** يعزل نصاً باتجاهه الأول (U+2068 … U+2069)، فلا يختلط بما حوله في سطر من اليمين إلى اليسار. */
    fun isolate(text: String): String = "\u2068$text\u2069"

    private val SPECIAL = Regex("""([\\`*_\[\]<>|#])""")

    /** نص عادي (عنوان أو اسم) لا يُقرأ تنسيقاً. */
    fun escape(text: String): String = text.replace(SPECIAL, "\\\\$1")

    private val REF = Regex("""(?<!\])(^|[\s(,;:])#(\d{1,7})\b""")
    private val FENCE = Regex("""^ {0,3}(`{3,}|~{3,})""")

    /**
     * يجعل الإشارة إلى Issue أو Pull Request آخر (`#12`) رابطاً إليه في المستودع نفسه، كما يفعل GitHub،
     * خارج الشيفرة (كتلها والمقاطع بين علامتي `). الرابط يُفتح في التطبيق ([GitHubLinks.item]).
     */
    fun linkRefs(text: String, remote: RemoteIdentity?): String {
        if (remote == null || '#' !in text) return text
        val base = "https://${remote.host}/${remote.owner}/${remote.name}/issues/"
        var fence: String? = null
        return text.lines().joinToString("\n") { line ->
            val f = FENCE.find(line)?.groupValues?.get(1)
            when {
                fence != null -> {
                    if (f != null && f[0] == fence!![0] && f.length >= fence!!.length) fence = null
                    line
                }
                f != null -> {
                    fence = f
                    line
                }
                line.startsWith("    ") || line.startsWith("\t") -> line
                else -> outsideCode(line) { part -> part.replace(REF) { m -> "${m.groupValues[1]}[#${m.groupValues[2]}]($base${m.groupValues[2]})" } }
            }
        }
    }

    /** يطبّق [change] على أجزاء السطر التي ليست بين علامتي ` (بالعدد نفسه من العلامات). */
    private fun outsideCode(line: String, change: (String) -> String): String {
        val out = StringBuilder()
        var i = 0
        var from = 0
        while (i < line.length) {
            if (line[i] != '`') {
                i++
                continue
            }
            var n = 0
            while (i + n < line.length && line[i + n] == '`') n++
            val ticks = "`".repeat(n)
            val close = line.indexOf(ticks, i + n).takeIf { it >= 0 && (it + n == line.length || line[it + n] != '`') }
            if (close == null) {
                i += n
                continue
            }
            out.append(change(line.substring(from, i))).append(line, i, close + n)
            i = close + n
            from = i
        }
        out.append(change(line.substring(from)))
        return out.toString()
    }
}

/** روابط GitHub التي تُفتح في التطبيق، والصفحات التي يُفتح عليها المستودع في المتصفح. */
object GitHubLinks {
    private val ITEM = Regex("""^https?://([^/]+)/([^/]+)/([^/]+)/(issues|pull)/(\d+)(?:[/?#].*)?$""", RegexOption.IGNORE_CASE)

    /** رقم الـ Issue أو الـ Pull Request إن كان [url] صفحته في المستودع [remote] نفسه، وإلا null. */
    fun item(url: String, remote: RemoteIdentity?): Int? {
        remote ?: return null
        val m = ITEM.find(url.trim()) ?: return null
        val (host, owner, name) = m.destructured
        if (!host.substringBefore(':').equals(remote.host, ignoreCase = true) || !owner.equals(remote.owner, ignoreCase = true) ||
            !name.removeSuffix(".git").equals(remote.name, ignoreCase = true)
        ) return null
        return m.groupValues[5].toIntOrNull()
    }

    /** صفحة المستودع على GitHub ([web] أساس الصفحات، مثل https://github.com). */
    fun repo(web: String, remote: RemoteIdentity): String = "${web.trimEnd('/')}/${remote.owner}/${remote.name}"

    /** قائمة الـ Issues أو الـ Pull Requests المفتوحة أو المغلقة، وبحث فيها إن كان. */
    fun list(web: String, remote: RemoteIdentity, pulls: Boolean, closed: Boolean, query: String = ""): String {
        val q = listOf(if (pulls) "is:pr" else "is:issue", if (closed) "is:closed" else "is:open", query.trim()).filter { it.isNotEmpty() }.joinToString(" ")
        return repo(web, remote) + (if (pulls) "/pulls" else "/issues") + "?q=" + java.net.URLEncoder.encode(q, "UTF-8")
    }

    /** صفحة Issue أو Pull Request بعينه. */
    fun item(web: String, remote: RemoteIdentity, number: Int, pull: Boolean): String = repo(web, remote) + (if (pull) "/pull/" else "/issues/") + number

    /** نص البحث كما يُرسل إلى GitHub: كلمات المستخدم بلا قيود المستودع والنوع التي يضيفها التطبيق. */
    fun searchQuery(remote: RemoteIdentity, pulls: Boolean, closed: Boolean, words: String): String =
        listOf("repo:${remote.owner}/${remote.name}", if (pulls) "is:pr" else "is:issue", if (closed) "is:closed" else "is:open", words.trim())
            .filter { it.isNotEmpty() }.joinToString(" ")

    /** مسار أو مرجع في رابط صفحة: كل جزء مُرمَّز وحده (المسافة والعربية)، والشرطة المائلة بينها كما هي. */
    private fun segments(s: String): String =
        s.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    /** المجلد [path] في [ref] (فرع أو commit)، أو جذره إن كان فارغاً. */
    fun tree(web: String, remote: RemoteIdentity, ref: String, path: String = ""): String =
        repo(web, remote) + "/tree/" + segments(ref) + (if (path.isEmpty()) "" else "/" + segments(path))

    /**
     * الملف [path] في [ref]، وسطوره إن كانت. ملف Markdown يُعرض على GitHub منسّقاً فلا سطور فيه: يُطلب
     * مصدره (`plain=1`) حين تُطلب سطوره أو [plain].
     */
    fun blob(web: String, remote: RemoteIdentity, ref: String, path: String, line: Int? = null, lineEnd: Int? = null, plain: Boolean = false): String {
        val source = (plain || line != null) && FileKinds.isMarkdown(path)
        val lines = when {
            line == null -> ""
            lineEnd == null || lineEnd == line -> "#L$line"
            else -> "#L$line-L$lineEnd"
        }
        return repo(web, remote) + "/blob/" + segments(ref) + "/" + segments(path) + (if (source) "?plain=1" else "") + lines
    }

    /** سجلّ الـ commits في [ref]، أو سجلّ الملف أو المجلد [path] وحده. */
    fun commits(web: String, remote: RemoteIdentity, ref: String, path: String = ""): String =
        repo(web, remote) + "/commits/" + segments(ref) + (if (path.isEmpty()) "" else "/" + segments(path))

    /** صفحة commit، وعليها الملف [path] إن كان. */
    fun commit(web: String, remote: RemoteIdentity, sha: String, path: String? = null): String =
        repo(web, remote) + "/commit/" + sha + (path?.let(::fileAnchor) ?: "")

    /**
     * مقارنة نسختين مباشرة (`base..head`: ما بينهما كما يعرضه التطبيق، لا من نقطة الافتراق)، وعليها
     * الملف [path] إن كان.
     */
    fun compare(web: String, remote: RemoteIdentity, base: String, head: String, path: String? = null): String =
        repo(web, remote) + "/compare/" + segments(base) + ".." + segments(head) + (path?.let(::fileAnchor) ?: "")

    /** مرساة الملف في صفحة commit أو مقارنة على GitHub: `#diff-` ثم SHA-256 لمساره. */
    fun fileAnchor(path: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(path.toByteArray(Charsets.UTF_8))
        return "#diff-" + digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * صفحة GitHub لما هو مفتوح في التبويب [loc] من المستودع [entry] (P4.28): المجلد، أو الملف وسطوره، أو
     * المقارنة على ملفها، أو السجلّ، أو التغييرات، أو الـ Issues. ما بلا نسخة (null) هو آخر الفرع، فيُفتح
     * باسم الفرع. [parentOf] أول أصل لـ commit: مقارنة الـ commit بأصله تُفتح صفحتَه (فيها رسالته
     * وتعليقاته) بدل صفحة مقارنة. null لما لا صفحة له (الصفحة الرئيسية، الإعدادات).
     */
    fun at(web: String, entry: RepoEntry, loc: Location, parentOf: (String) -> String? = { null }): String? {
        val remote = entry.remote ?: return null
        fun ref(rev: String?) = rev?.takeIf { it != LocalFiles.REV } ?: entry.branch
        fun dir(path: String) = path.substringBeforeLast('/', "")
        return when (loc) {
            is Location.Dir ->
                if (loc.path.isEmpty() && loc.rev == null) repo(web, remote) else tree(web, remote, ref(loc.rev), loc.path)
            // ملف محلي ليس على GitHub: مجلده في الفرع
            is Location.File ->
                if (loc.local) tree(web, remote, entry.branch, dir(loc.path))
                else blob(web, remote, ref(loc.rev), loc.path, loc.line, loc.lineEnd, plain = loc.asSource)
            is Location.Diff -> diff(web, remote, entry, loc, parentOf)
            is Location.History -> commits(web, remote, ref(loc.rev), loc.path)
            is Location.Log -> commits(web, remote, ref(loc.rev))
            is Location.Changes -> {
                val from = loc.fromRev
                if (from == null || parentOf(loc.toRev) == from) commit(web, remote, loc.toRev) else compare(web, remote, from, loc.toRev)
            }
            is Location.Issues -> list(web, remote, loc.pulls, loc.closed, loc.query)
            // GitHub يحوّل /issues/N إلى /pull/N إن كان Pull Request
            is Location.Issue -> item(web, remote, loc.number, pull = false)
            else -> null
        }
    }

    private fun diff(web: String, remote: RemoteIdentity, entry: RepoEntry, loc: Location.Diff, parentOf: (String) -> String?): String {
        val head = loc.rev ?: entry.branch
        val basePath = loc.basePath ?: loc.path
        return when {
            // ملفان مختلفان: لا صفحة على GitHub تقارنهما، فالملف الجديد (أو الأصل إن كان الجديد محلياً)
            loc.files || loc.localNew || loc.localBase ->
                if (!loc.localNew) blob(web, remote, head, loc.path)
                else if (!loc.localBase && loc.baseRev != null) blob(web, remote, loc.baseRev, basePath)
                else tree(web, remote, entry.branch, loc.path.substringBeforeLast('/', ""))
            // ملف أُضيف: لا أصل له
            loc.baseRev == null -> blob(web, remote, head, loc.path)
            loc.rev != null && parentOf(loc.rev) == loc.baseRev -> commit(web, remote, loc.rev, loc.path)
            else -> compare(web, remote, loc.baseRev, head, loc.path)
        }
    }

    /** للمستودع Issues وPull Requests في التطبيق: مستودع على GitHub (أو على الخادم الوهمي في الاختبارات). */
    fun onGitHub(entry: RepoEntry, endpoints: GitHubEndpoints): Boolean =
        entry.remote != null && GitCredentials.forUrl(entry.url, "-", endpoints) != null
}

/**
 * لماذا تعذّرت قراءة قائمة أو صفحة من GitHub، بما يقوله التطبيق للمستخدم وما يدلّه عليه. قرار واحد
 * لأندرويد وسطح المكتب؛ النص بلغة كلٍّ منهما.
 */
enum class ItemsProblem {
    /** 410: الـ Issues مطفأة في المستودع. */
    ISSUES_OFF,
    NETWORK,
    /** حدّ الطلبات وفي الحساب دخول: ينتظر. */
    RATE_LIMITED,
    /** حدّ الطلبات دون حساب: الدخول يرفعه. */
    SIGN_IN_FOR_MORE,
    /** الحساب لا يملك قراءة المستودع. */
    NO_ACCESS,
    /** غير موجود دون حساب: قد يكون خاصاً. */
    SIGN_IN_TO_READ,
    OTHER;

    companion object {
        fun of(e: Throwable?, signedIn: Boolean): ItemsProblem {
            val g = e as? GitHubException ?: return OTHER
            return when {
                g.status == 410 -> ISSUES_OFF
                g.kind == GitHubErrorKind.NETWORK -> NETWORK
                g.kind == GitHubErrorKind.RATE_LIMITED -> if (signedIn) RATE_LIMITED else SIGN_IN_FOR_MORE
                g.kind == GitHubErrorKind.NOT_FOUND || g.kind == GitHubErrorKind.FORBIDDEN || g.kind == GitHubErrorKind.UNAUTHORIZED ->
                    if (signedIn) NO_ACCESS else SIGN_IN_TO_READ
                else -> OTHER
            }
        }
    }
}
