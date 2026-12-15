package io.github.ehabshweiki.docsreader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** صفحة GitHub لما هو مفتوح في التبويب (P4.28): المجلد والملف والمقارنة والسجلّ، لا المستودع وحده. */
class GitHubPagesTest {
    private val web = "https://github.com"
    private val entry = RepoEntry(
        id = "r", name = "handbook", url = "https://github.com/team/handbook.git", branch = "main", dirName = "r",
        addedAt = 0, remote = RemoteIdentity("github.com", "team", "handbook"),
    )
    private val repo = "https://github.com/team/handbook"
    private val a = "a".repeat(40)
    private val b = "b".repeat(40)
    private val parents = mapOf(b to a)
    private fun at(loc: Location) = GitHubLinks.at(web, entry, loc) { parents[it] }

    @Test
    fun aFolderOpensItsTreeAtTheBranchOrTheCommit() {
        assertEquals(repo, at(Location.Dir("r")))
        assertEquals("$repo/tree/main/docs/guides", at(Location.Dir("r", "docs/guides")))
        assertEquals("$repo/tree/$a", at(Location.Dir("r", rev = a)))
        assertEquals("$repo/tree/$a/docs", at(Location.Dir("r", "docs", rev = a, mark = true, base = b)))
        // العربية والمسافة مرمّزتان في كل جزء، والشرطة باقية
        assertEquals("$repo/tree/main/%D8%AF%D9%84%D9%8A%D9%84/a%20b", at(Location.Dir("r", "دليل/a b")))
    }

    @Test
    fun aFileOpensAtItsVersionAndItsLines() {
        assertEquals("$repo/blob/main/src/App.kt", at(Location.File("r", "src/App.kt")))
        assertEquals("$repo/blob/$a/src/App.kt#L4", at(Location.File("r", "src/App.kt", rev = a, line = 4)))
        assertEquals("$repo/blob/main/src/App.kt#L4-L9", at(Location.File("r", "src/App.kt", line = 4, lineEnd = 9)))
        // Markdown منسّق على GitHub بلا سطور: مصدره حين تُطلب سطوره أو يُعرض مصدراً
        assertEquals("$repo/blob/main/docs/guide.md", at(Location.File("r", "docs/guide.md", anchor = "intro")))
        assertEquals("$repo/blob/main/docs/guide.md?plain=1#L6", at(Location.File("r", "docs/guide.md", line = 6)))
        assertEquals("$repo/blob/main/docs/guide.md?plain=1", at(Location.File("r", "docs/guide.md", asSource = true)))
        // ملف محلي ليس على GitHub: مجلده في الفرع
        assertEquals("$repo/tree/main/docs", at(Location.File("r", "docs/mine.md", local = true)))
    }

    @Test
    fun aComparisonOpensTheCommitOrTheComparisonAtItsFile() {
        val anchor = "#diff-b335630551682c19a781afebcf4d07bf978fb1f8ac04c6bf87428ed5106870f5"
        assertEquals(anchor, GitHubLinks.fileAnchor("README.md"))
        // الـ commit مع أصله: صفحة الـ commit على الملف
        assertEquals("$repo/commit/$b$anchor", at(Location.Diff("r", "README.md", rev = b, baseRev = a)))
        // نسختان بعيدتان، أو آخر الفرع: مقارنة مباشرة على الملف
        assertEquals("$repo/compare/$b..$a$anchor", at(Location.Diff("r", "README.md", rev = a, baseRev = b)))
        assertEquals("$repo/compare/$a..main$anchor", at(Location.Diff("r", "README.md", baseRev = a)))
        // ملف أُضيف: الملف نفسه
        assertEquals("$repo/blob/$b/new.md", at(Location.Diff("r", "new.md", rev = b, baseRev = null)))
        // ملفان مختلفان: لا مقارنة لهما على GitHub، فالملف الجديد؛ والأصل إن كان الجديد محلياً
        assertEquals("$repo/blob/main/b.md", at(Location.Diff("r", "b.md", baseRev = a, basePath = "a.md", files = true)))
        assertEquals("$repo/blob/$a/a.md", at(Location.Diff("r", "mine.md", rev = LocalFiles.REV, baseRev = a, basePath = "a.md", files = true)))
        assertEquals("$repo/blob/main/b.md", at(Location.Diff("r", "b.md", baseRev = LocalFiles.REV, basePath = "mine.md", files = true)))
    }

    @Test
    fun historyChangesAndIssuesOpenTheirPages() {
        assertEquals("$repo/commits/main/docs/guide.md", at(Location.History("r", "docs/guide.md")))
        assertEquals("$repo/commits/$a/docs", at(Location.History("r", "docs", rev = a)))
        assertEquals("$repo/commits/main", at(Location.Log("r")))
        assertEquals("$repo/commit/$b", at(Location.Changes("r", fromRev = a, toRev = b)))
        assertEquals("$repo/commit/$a", at(Location.Changes("r", fromRev = null, toRev = a)))
        assertEquals("$repo/compare/$b..$a", at(Location.Changes("r", fromRev = b, toRev = a)))
        assertEquals("$repo/issues/12", at(Location.Issue("r", 12)))
        assertEquals("$repo/pulls?q=is%3Apr+is%3Aopen", at(Location.Issues("r", pulls = true)))
        assertNull(at(Location.Home))
        assertNull(GitHubLinks.at(web, entry.copy(remote = null), Location.Dir("r")))
    }
}
