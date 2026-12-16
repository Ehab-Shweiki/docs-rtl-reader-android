package io.github.ehabshweiki.docsreader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** صفحات المستودع على موقعه، لا على GitHub وحده (P4.33): GitLab وBitbucket وGitea وما لا تُعرف صيغته. */
class WebLinksTest {
    private val a = "a".repeat(40)
    private val b = "b".repeat(40)
    private val parents = mapOf(b to a)

    private fun entry(url: String) = RepoEntry(
        id = "r", name = "handbook", url = url, branch = "main", dirName = "r", addedAt = 0, remote = RemoteIdentity.parse(url),
    )

    private fun site(url: String) = WebLinks.site(entry(url), GitHubEndpoints())!!

    private fun at(url: String, loc: Location): String? = WebLinks.at(site(url), entry(url), loc) { parents[it] }

    @Test
    fun theButtonIsNamedAfterTheSiteTheRepositoryWasClonedFrom() {
        assertEquals(WebHostKind.GITHUB to "GitHub", site("https://github.com/team/handbook.git").let { it.kind to it.name })
        assertEquals(WebHostKind.GITLAB to "GitLab", site("https://gitlab.com/team/sub/handbook.git").let { it.kind to it.name })
        // خادم GitLab خاص: في اسمه gitlab، ومنفذه وبروتوكوله من رابط الاستنساخ
        val own = site("http://gitlab.example.org:8080/team/handbook.git")
        assertEquals(WebHostKind.GITLAB, own.kind)
        assertEquals("http://gitlab.example.org:8080", own.base)
        assertEquals(WebHostKind.BITBUCKET to "Bitbucket", site("git@bitbucket.org:team/handbook.git").let { it.kind to it.name })
        assertEquals("https://bitbucket.org", site("git@bitbucket.org:team/handbook.git").base)
        assertEquals(WebHostKind.GITEA to "Codeberg", site("https://codeberg.org/team/handbook.git").let { it.kind to it.name })
        assertEquals(WebHostKind.GITEA to "Gitea", site("https://gitea.com/team/handbook.git").let { it.kind to it.name })
        assertEquals(WebHostKind.GITEA to "Forgejo", site("https://forgejo.example.org/team/handbook.git").let { it.kind to it.name })
        // ما لا تُعرف صيغته: اسم خادمه، ولا يُكشف اسم المستخدم الذي في الرابط
        val other = site("https://someone@git.example.org/team/handbook.git")
        assertEquals(WebHostKind.OTHER to "git.example.org", other.kind to other.name)
        assertEquals("https://git.example.org", other.base)
        // مستودع بلا رابط بعيد: لا موقع له
        assertNull(WebLinks.site(entry("/storage/handbook").copy(remote = null), GitHubEndpoints()))
    }

    @Test
    fun gitLabOpensEachPageInItsOwnLinks() {
        val u = "https://gitlab.com/team/sub/handbook.git"
        val repo = "https://gitlab.com/team/sub/handbook"
        assertEquals(repo, at(u, Location.Dir("r")))
        assertEquals("$repo/-/tree/main/docs/guides", at(u, Location.Dir("r", "docs/guides")))
        assertEquals("$repo/-/tree/$a", at(u, Location.Dir("r", rev = a)))
        assertEquals("$repo/-/blob/main/src/App.kt#L4-9", at(u, Location.File("r", "src/App.kt", line = 4, lineEnd = 9)))
        assertEquals("$repo/-/blob/$a/docs/guide.md?plain=1#L6", at(u, Location.File("r", "docs/guide.md", rev = a, line = 6)))
        assertEquals("$repo/-/blob/main/docs/guide.md", at(u, Location.File("r", "docs/guide.md")))
        assertEquals("$repo/-/commits/main/docs/guide.md", at(u, Location.History("r", "docs/guide.md")))
        assertEquals("$repo/-/commits/main", at(u, Location.Log("r")))
        // مقارنة الـ commit بأصله صفحتُه، وغيرها مقارنة مباشرة
        assertEquals("$repo/-/commit/$b", at(u, Location.Diff("r", "docs/guide.md", b, baseRev = a)))
        assertEquals("$repo/-/compare/$b...main?straight=true", at(u, Location.Diff("r", "docs/guide.md", null, baseRev = b)))
        assertEquals("$repo/-/commit/$b", at(u, Location.Changes("r", a, b)))
        assertEquals("$repo/-/tree/main/%D8%AF%D9%84%D9%8A%D9%84/a%20b", at(u, Location.Dir("r", "دليل/a b")))
    }

    @Test
    fun bitbucketOpensEachPageInItsOwnLinks() {
        val u = "https://bitbucket.org/team/handbook.git"
        val repo = "https://bitbucket.org/team/handbook"
        assertEquals(repo, at(u, Location.Dir("r")))
        assertEquals("$repo/src/main/docs/", at(u, Location.Dir("r", "docs")))
        assertEquals("$repo/src/main/src/App.kt#lines-4:9", at(u, Location.File("r", "src/App.kt", line = 4, lineEnd = 9)))
        assertEquals("$repo/src/$a/docs/guide.md#lines-6", at(u, Location.File("r", "docs/guide.md", rev = a, line = 6)))
        assertEquals("$repo/history-node/main/docs/guide.md", at(u, Location.History("r", "docs/guide.md")))
        assertEquals("$repo/commits/branch/main", at(u, Location.Log("r")))
        assertEquals("$repo/commits/$b", at(u, Location.Changes("r", a, b)))
        // الجديد أولاً ثم الأصل
        assertEquals("$repo/branches/compare/main%0D$b", at(u, Location.Diff("r", "docs/guide.md", null, baseRev = b)))
    }

    @Test
    fun giteaAndCodebergNameTheBranchOrTheCommitInThePath() {
        val u = "https://codeberg.org/team/handbook.git"
        val repo = "https://codeberg.org/team/handbook"
        assertEquals("$repo/src/branch/main/docs", at(u, Location.Dir("r", "docs")))
        assertEquals("$repo/src/commit/$a", at(u, Location.Dir("r", rev = a)))
        assertEquals("$repo/src/branch/main/docs/guide.md?display=source#L6-L8", at(u, Location.File("r", "docs/guide.md", line = 6, lineEnd = 8)))
        assertEquals("$repo/src/commit/$a/src/App.kt#L4", at(u, Location.File("r", "src/App.kt", rev = a, line = 4)))
        assertEquals("$repo/commits/branch/main/docs/guide.md", at(u, Location.History("r", "docs/guide.md")))
        assertEquals("$repo/commit/$b", at(u, Location.Changes("r", a, b)))
        assertEquals("$repo/compare/$b...main", at(u, Location.Diff("r", "docs/guide.md", null, baseRev = b)))
    }

    @Test
    fun anUnknownSiteOpensTheRepositoryAndAFileIsNotSharedByAGuess() {
        val u = "https://git.example.org/team/handbook.git"
        val repo = "https://git.example.org/team/handbook"
        assertEquals(repo, at(u, Location.File("r", "docs/guide.md", line = 3)))
        assertEquals(repo, at(u, Location.Changes("r", a, b)))
        assertNull(at(u, Location.Settings))
        assertNull(WebLinks.file(site(u), "main", "docs/guide.md"))
        assertEquals("https://gitlab.com/team/handbook/-/blob/main/docs/guide.md", WebLinks.file(site("https://gitlab.com/team/handbook"), "main", "docs/guide.md"))
    }

    @Test
    fun gitHubKeepsItsOwnLinksThroughTheSameMapping() {
        val u = "https://github.com/team/handbook.git"
        assertEquals("https://github.com/team/handbook/blob/main/docs/guide.md?plain=1#L6", at(u, Location.File("r", "docs/guide.md", line = 6)))
        assertEquals("https://github.com/team/handbook/commit/$b" + GitHubLinks.fileAnchor("docs/guide.md"), at(u, Location.Diff("r", "docs/guide.md", b, baseRev = a)))
    }
}
