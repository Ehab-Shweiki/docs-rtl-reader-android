package io.github.ehabshweiki.repolens.core

/** صيغة روابط الموقع الذي استُنسخ منه المستودع (P4.33). */
enum class WebHostKind { GITHUB, GITLAB, BITBUCKET, GITEA, OTHER }

/**
 * موقع المستودع على الويب: نوعه، وأساس صفحاته ([base]، مثل https://gitlab.com)، واسمه كما يُكتب على الزر
 * («فتح على GitLab»). لموقع لا تُعرف صيغته اسمُه هو اسم الخادم، ويُفتح عليه المستودع نفسه.
 */
data class RepoSite(val kind: WebHostKind, val base: String, val remote: RemoteIdentity, val name: String)

/**
 * صفحات المستودع على موقعه (P4.33): المجلد، والملف وسطوره، والسجلّ، والـ commit، والمقارنة، بصيغة كل
 * موقع: GitHub، وGitLab (ومنه الخوادم الخاصة التي في اسمها gitlab)، وBitbucket، وGitea وForgejo وCodeberg.
 * وما لا تُعرف صيغته يُفتح على صفحة المستودع.
 */
object WebLinks {

    /** موقع المستودع [entry]، أو null إن لم يُعرف له رابط. GitHub (والخادم الوهمي في الاختبارات) من [endpoints]. */
    fun site(entry: RepoEntry, endpoints: GitHubEndpoints, account: HostAccount? = null): RepoSite? {
        val remote = entry.remote ?: return null
        if (GitHubLinks.onGitHub(entry, endpoints)) return RepoSite(WebHostKind.GITHUB, endpoints.loginBase.trimEnd('/'), remote, "GitHub")
        // حسابه يعرف نوع موقعه، ولو كان خادماً ذاتياً لا يدلّ عليه اسمه (P4.43)
        if (account != null && account.serves(entry.url) && account.kind != WebHostKind.OTHER) {
            return RepoSite(account.kind, account.webBase, remote, HostSite.of(account).name)
        }
        val host = remote.host.lowercase()
        val (kind, name) = when {
            host == "github.com" -> WebHostKind.GITHUB to "GitHub"
            host == "gitlab.com" || "gitlab" in host -> WebHostKind.GITLAB to "GitLab"
            host == "bitbucket.org" -> WebHostKind.BITBUCKET to "Bitbucket"
            host == "codeberg.org" -> WebHostKind.GITEA to "Codeberg"
            "forgejo" in host -> WebHostKind.GITEA to "Forgejo"
            host == "gitea.com" || "gitea" in host -> WebHostKind.GITEA to "Gitea"
            else -> WebHostKind.OTHER to host
        }
        return RepoSite(kind, base(entry.url, host), remote, name)
    }

    private val HTTP_BASE = Regex("""^(https?)://(?:[^@/]+@)?([^/]+)""", RegexOption.IGNORE_CASE)

    /** أساس الصفحات من رابط الاستنساخ: بروتوكوله وخادمه ومنفذه إن كان https أو http، وإلا https على الخادم. */
    private fun base(url: String, host: String): String =
        HTTP_BASE.find(url.trim())?.let { "${it.groupValues[1].lowercase()}://${it.groupValues[2]}" } ?: "https://$host"

    /** صفحة الموقع لما هو مفتوح في [loc] من [entry] (null لما لا صفحة له، كالإعدادات). */
    fun at(site: RepoSite, entry: RepoEntry, loc: Location, parentOf: (String) -> String? = { null }): String? =
        at(pages(site), entry, loc, parentOf)

    /** صفحة الملف [path] في [ref]، لمشاركة رابطه؛ null لموقع لا تُعرف صيغته. */
    fun file(site: RepoSite, ref: String, path: String): String? =
        if (site.kind == WebHostKind.OTHER) null else pages(site).blob(ref, path, null, null, false)

    /** صفحات موقع بعينه. ما لا مقابل له في الموقع يُفتح على صفحة المستودع. */
    internal interface SitePages {
        fun home(): String
        fun tree(ref: String, path: String): String = home()
        fun blob(ref: String, path: String, line: Int?, lineEnd: Int?, plain: Boolean): String = home()
        fun commits(ref: String, path: String): String = home()
        fun commit(sha: String, path: String?): String = home()
        fun compare(base: String, head: String, path: String?): String = home()
        fun issues(pulls: Boolean, closed: Boolean, query: String): String = home()
        fun issue(number: Int): String = home()
    }

    internal fun pages(site: RepoSite): SitePages {
        val home = "${site.base}/${site.remote.owner}/${site.remote.name}"
        return when (site.kind) {
            WebHostKind.GITHUB -> GitHubLinks.pages(site.base, site.remote)
            WebHostKind.GITLAB -> GitLab(home)
            WebHostKind.BITBUCKET -> Bitbucket(home)
            WebHostKind.GITEA -> Gitea(home)
            WebHostKind.OTHER -> object : SitePages { override fun home() = home }
        }
    }

    /** ما بين المسار والصفحة، واحد لكل المواقع: أي صفحة تقابل المجلد والملف والمقارنة والسجلّ. */
    internal fun at(p: SitePages, entry: RepoEntry, loc: Location, parentOf: (String) -> String?): String? {
        fun ref(rev: String?) = rev?.takeIf { !LocalFiles.isLocalRev(it) } ?: entry.branch
        fun dir(path: String) = path.substringBeforeLast('/', "")
        return when (loc) {
            is Location.Dir -> if (loc.path.isEmpty() && loc.rev == null) p.home() else p.tree(ref(loc.rev), loc.path)
            // ملف محلي ليس على الموقع: مجلده في الفرع
            is Location.File ->
                if (loc.local) p.tree(entry.branch, dir(loc.path))
                else p.blob(ref(loc.rev), loc.path, loc.line, loc.lineEnd, loc.asSource)
            is Location.Diff -> {
                val head = loc.rev ?: entry.branch
                val basePath = loc.basePath ?: loc.path
                when {
                    // ملفان مختلفان: لا صفحة تقارنهما، فالملف الجديد (أو الأصل إن كان الجديد محلياً)
                    loc.files || loc.localNew || loc.localBase ->
                        if (!loc.localNew) p.blob(head, loc.path, null, null, false)
                        else if (!loc.localBase && loc.baseRev != null) p.blob(loc.baseRev, basePath, null, null, false)
                        else p.tree(entry.branch, dir(loc.path))
                    // ملف أُضيف: لا أصل له
                    loc.baseRev == null -> p.blob(head, loc.path, null, null, false)
                    loc.rev != null && parentOf(loc.rev) == loc.baseRev -> p.commit(loc.rev, loc.path)
                    else -> p.compare(loc.baseRev, head, loc.path)
                }
            }
            is Location.History -> p.commits(ref(loc.rev), loc.path)
            is Location.Log -> p.commits(ref(loc.rev), "")
            is Location.Changes -> {
                val from = loc.fromRev
                if (from == null || parentOf(loc.toRev) == from) p.commit(loc.toRev, null) else p.compare(from, loc.toRev, null)
            }
            is Location.Issues -> p.issues(loc.pulls, loc.closed, loc.query)
            is Location.Issue -> p.issue(loc.number)
            else -> null
        }
    }

    /** مسار أو مرجع في رابط صفحة: كل جزء مُرمَّز وحده (المسافة والعربية)، والشرطة المائلة بينها كما هي. */
    internal fun segments(s: String): String =
        s.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    private fun sub(path: String) = if (path.isEmpty()) "" else "/" + segments(path)

    private val SHA = Regex("^[0-9a-f]{40}([0-9a-f]{24})?$")

    /** GitLab: الصفحات تحت `/-/`، والمقارنة المباشرة بـ `straight=true`، وسطور مصدر Markdown بـ `plain=1`. */
    private class GitLab(val home: String) : SitePages {
        override fun home() = home
        override fun tree(ref: String, path: String) = "$home/-/tree/" + segments(ref) + sub(path)
        override fun blob(ref: String, path: String, line: Int?, lineEnd: Int?, plain: Boolean): String {
            val source = (plain || line != null) && FileKinds.isMarkdown(path)
            val lines = when {
                line == null -> ""
                lineEnd == null || lineEnd == line -> "#L$line"
                else -> "#L$line-$lineEnd"
            }
            return "$home/-/blob/" + segments(ref) + "/" + segments(path) + (if (source) "?plain=1" else "") + lines
        }
        override fun commits(ref: String, path: String) = "$home/-/commits/" + segments(ref) + sub(path)
        override fun commit(sha: String, path: String?) = "$home/-/commit/$sha"
        override fun compare(base: String, head: String, path: String?) = "$home/-/compare/" + segments(base) + "..." + segments(head) + "?straight=true"
    }

    /** Bitbucket: الملفات والمجلدات تحت `/src/`، وسطور الملف `#lines-4:9`، وسجلّ الملف `history-node`. */
    private class Bitbucket(val home: String) : SitePages {
        override fun home() = home
        override fun tree(ref: String, path: String) = "$home/src/" + segments(ref) + sub(path) + "/"
        override fun blob(ref: String, path: String, line: Int?, lineEnd: Int?, plain: Boolean): String {
            val lines = when {
                line == null -> ""
                lineEnd == null || lineEnd == line -> "#lines-$line"
                else -> "#lines-$line:$lineEnd"
            }
            return "$home/src/" + segments(ref) + "/" + segments(path) + lines
        }
        override fun commits(ref: String, path: String) = when {
            path.isNotEmpty() -> "$home/history-node/" + segments(ref) + "/" + segments(path)
            SHA.matches(ref) -> "$home/commits/"
            else -> "$home/commits/branch/" + segments(ref)
        }
        override fun commit(sha: String, path: String?) = "$home/commits/$sha"
        // الجديد أولاً ثم الأصل، بينهما %0D، كما يكتبها Bitbucket
        override fun compare(base: String, head: String, path: String?) = "$home/branches/compare/" + segments(head) + "%0D" + segments(base)
    }

    /** Gitea وForgejo وCodeberg: الفرع والـ commit في المسار (`branch/main`، `commit/…`)، ومصدر Markdown بـ `display=source`. */
    private class Gitea(val home: String) : SitePages {
        override fun home() = home
        private fun at(ref: String) = (if (SHA.matches(ref)) "commit/" else "branch/") + segments(ref)
        override fun tree(ref: String, path: String) = "$home/src/" + at(ref) + sub(path)
        override fun blob(ref: String, path: String, line: Int?, lineEnd: Int?, plain: Boolean): String {
            val source = (plain || line != null) && FileKinds.isMarkdown(path)
            val lines = when {
                line == null -> ""
                lineEnd == null || lineEnd == line -> "#L$line"
                else -> "#L$line-L$lineEnd"
            }
            return "$home/src/" + at(ref) + "/" + segments(path) + (if (source) "?display=source" else "") + lines
        }
        override fun commits(ref: String, path: String) = "$home/commits/" + at(ref) + sub(path)
        override fun commit(sha: String, path: String?) = "$home/commit/$sha"
        override fun compare(base: String, head: String, path: String?) = "$home/compare/" + segments(base) + "..." + segments(head)
    }
}
