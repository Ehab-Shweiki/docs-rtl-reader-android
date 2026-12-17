package io.github.ehabshweiki.repolens.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class RepoRenamesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun entry(url: String, name: String? = null): RepoEntry {
        val remote = RemoteIdentity.parse(url)!!
        return RepoEntry("id1", name ?: remote.name, url, "main", "dir1", addedAt = 1, remote = remote, folder = "f", accountId = "a", lastOpenedAt = 5)
    }

    @Test
    fun aRenamedRepositoryKeepsEverythingButItsLinkAndName() {
        val before = entry("https://github.com/Ehab-Shweiki/docs-rtl-reader-android")
        val after = RepoRenames.follow(before, "Ehab-Shweiki/repo-lens-rtl")!!
        assertEquals("https://github.com/Ehab-Shweiki/repo-lens-rtl", after.url)
        assertEquals(RemoteIdentity("github.com", "Ehab-Shweiki", "repo-lens-rtl"), after.remote)
        assertEquals("repo-lens-rtl", after.name)
        // ما يربطه ببياناته لم يتغيّر
        assertEquals(listOf("id1", "dir1", "f", "a"), listOf(after.id, after.dirName, after.folder, after.accountId))
        assertEquals(5L, after.lastOpenedAt)
        assertEquals("Ehab-Shweiki/docs-rtl-reader-android" to "Ehab-Shweiki/repo-lens-rtl", RepoRenames.describe(before, after))
    }

    @Test
    fun theLinkKeepsItsFormAndANameTheUserChoseStays() {
        // نقل إلى مالك آخر، و.git، ومجموعات GitLab المتداخلة، وSSH
        assertEquals("https://gitlab.com/team/sub/new.git", RepoRenames.follow(entry("https://gitlab.com/me/old.git"), "team/sub/new")!!.url)
        assertEquals("git@codeberg.org:o/new.git", RepoRenames.follow(entry("git@codeberg.org:o/old.git"), "o/new")!!.url)
        assertEquals("ملاحظاتي", RepoRenames.follow(entry("https://github.com/o/old", name = "ملاحظاتي"), "o/new")!!.name)
    }

    @Test
    fun noChangeOnlyCaseOrAnOddAnswerChangesNothing() {
        val e = entry("https://github.com/ehab-shweiki/repo-lens-rtl")
        assertNull(RepoRenames.follow(e, "ehab-shweiki/repo-lens-rtl"))
        assertNull(RepoRenames.follow(e, "Ehab-Shweiki/Repo-Lens-RTL"))
        assertNull(RepoRenames.follow(e, "no-slash"))
        assertNull(RepoRenames.follow(e, "/"))
    }

    @Test
    fun theSiteIsAskedOnceADayAndNotForAnUnknownSite() {
        val e = entry("https://github.com/o/r")
        val gh = WebLinks.site(e, GitHubEndpoints())
        assertTrue(RepoRenames.due(e, gh, 1000))
        assertFalse(RepoRenames.due(e.copy(renameCheckedAt = 1000), gh, 1000 + RepoRenames.INTERVAL_MS - 1))
        assertTrue(RepoRenames.due(e.copy(renameCheckedAt = 1000), gh, 1000 + RepoRenames.INTERVAL_MS))
        val other = entry("https://example.org/o/r")
        assertFalse(RepoRenames.due(other, WebLinks.site(other, GitHubEndpoints()), 1000))
    }

    private class Recorder(val answer: (HttpRequest) -> HttpResponse) : HttpTransport {
        val seen = mutableListOf<HttpRequest>()
        override fun execute(request: HttpRequest): HttpResponse = answer(request).also { seen += request }
    }

    @Test
    fun eachSiteIsAskedAtItsOwnAddressAndARedirectOnTheSameServerIsFollowed() {
        // GitHub: الاسم القديم يُحوَّل إلى /repositories/<id> على الخادم نفسه، وبلا رمز لا ترويسة دخول
        val gh = Recorder { r ->
            if (r.url.endsWith("/repos/o/old")) HttpResponse(301, mapOf("location" to "https://api.github.com/repositories/7"), "")
            else HttpResponse(200, emptyMap(), """{"full_name":"o/new"}""")
        }
        val ghEntry = entry("https://github.com/o/old")
        val ghApi = HostApis.anonymous(WebLinks.site(ghEntry, GitHubEndpoints())!!, GitHubEndpoints(), gh)!!
        assertEquals("o/new", RepoRenames.ask(ghEntry, ghApi))
        assertEquals(listOf("https://api.github.com/repos/o/old", "https://api.github.com/repositories/7"), gh.seen.map { it.url })
        assertTrue(gh.seen.none { "Authorization" in it.headers })

        val gl = Recorder { HttpResponse(200, emptyMap(), """{"path_with_namespace":"team/sub/new"}""") }
        val glEntry = entry("https://gitlab.com/team/sub/old")
        assertEquals("team/sub/new", RepoRenames.ask(glEntry, HostApis.anonymous(WebLinks.site(glEntry, GitHubEndpoints())!!, GitHubEndpoints(), gl)!!))
        assertEquals("https://gitlab.com/api/v4/projects/team%2Fsub%2Fold", gl.seen.single().url)
        assertTrue(gl.seen.none { "PRIVATE-TOKEN" in it.headers })

        val cb = Recorder { HttpResponse(200, emptyMap(), """{"full_name":"o/new"}""") }
        val cbEntry = entry("https://codeberg.org/o/old")
        assertEquals("o/new", RepoRenames.ask(cbEntry, HostApis.anonymous(WebLinks.site(cbEntry, GitHubEndpoints())!!, GitHubEndpoints(), cb)!!))
        assertEquals("https://codeberg.org/api/v1/repos/o/old", cb.seen.single().url)

        val bb = Recorder { HttpResponse(200, emptyMap(), """{"full_name":"w/new"}""") }
        val bbEntry = entry("https://bitbucket.org/w/old.git")
        assertEquals("w/new", RepoRenames.ask(bbEntry, HostApis.anonymous(WebLinks.site(bbEntry, GitHubEndpoints())!!, GitHubEndpoints(), bb)!!))
        assertEquals("https://api.bitbucket.org/2.0/repositories/w/old", bb.seen.single().url)

        // تحويل إلى خادم آخر، أو لم يُعثر عليه: لا اسم، ولا يتغيّر شيء
        val away = Recorder { HttpResponse(301, mapOf("location" to "https://evil.example/x"), "") }
        assertNull(RepoRenames.ask(ghEntry, HostApis.anonymous(WebLinks.site(ghEntry, GitHubEndpoints())!!, GitHubEndpoints(), away)!!))
        val gone = Recorder { HttpResponse(404, emptyMap(), """{"message":"Not Found"}""") }
        assertNull(RepoRenames.ask(ghEntry, HostApis.anonymous(WebLinks.site(ghEntry, GitHubEndpoints())!!, GitHubEndpoints(), gone)!!))
    }

    @Test
    fun theCopyOnDiskFetchesFromTheNewLink() {
        val dir = tmp.newFolder("r")
        // النسخ على الجهاز مستودعات git بلا ملفات عمل (bare)، كما يستنسخها التطبيق
        org.eclipse.jgit.api.Git.init().setBare(true).setDirectory(dir).call().use { git ->
            git.repository.config.apply { setString("remote", "origin", "url", "https://github.com/o/old"); save() }
        }
        GitRepo.open(dir).use { it.setOriginUrl("https://github.com/o/new") }
        GitRepo.open(dir).use { assertEquals("https://github.com/o/new", it.repository.config.getString("remote", "origin", "url")) }
        // والمفتوح من جديد يقرأ الرابط الجديد من ملف الإعدادات
        assertTrue(java.io.File(dir, "config").readText().contains("https://github.com/o/new"))
    }
}
