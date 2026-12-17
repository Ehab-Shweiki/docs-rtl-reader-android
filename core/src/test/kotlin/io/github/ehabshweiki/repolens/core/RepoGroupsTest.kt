package io.github.ehabshweiki.repolens.core

import org.junit.Assert.assertEquals
import org.junit.Test

class RepoGroupsTest {
    private fun account(id: String, login: String, web: String, added: Long) =
        HostAccount(id, WebHostKind.GITHUB, web, "$web/api", login, gitUser = login, addedAt = added)

    private fun repo(id: String, host: String, account: String?, added: Long, opened: Long? = null) = RepoEntry(
        id, id, "https://$host/o/$id.git", "main", id, addedAt = added, lastOpenedAt = opened, accountId = account,
    )

    private val zed = account("z", "zed", "https://github.com", added = 1)
    private val amy = account("a", "amy", "https://gitlab.com", added = 5)
    private val accounts = listOf(zed, amy)
    private val repos = listOf(
        repo("r1", "github.com", "z", added = 10, opened = 100),
        repo("r2", "gitlab.com", "a", added = 11, opened = 50),
        repo("r3", "github.com", null, added = 12, opened = 300),
        repo("r4", "github.com", "z", added = 13),
        repo("r5", "gitlab.com", "a", added = 14, opened = 200),
    )

    private fun shape(groups: List<RepoGroup>) = groups.map { (it.account?.login ?: "-") + ":" + it.repos.joinToString(",") { r -> r.id } }

    @Test
    fun groupsKeepTheOrderInsideAndAreOrderedByTheSameSort() {
        // بالاسم: amy قبل zed، وبلا حساب آخراً؛ والترتيب داخل كل مجموعة كما جاء
        val byName = RepoGroups.of(RepoSorting.sort(repos, RepoSort.NAME, true), accounts, RepoSort.NAME, true)
        assertEquals(listOf("amy:r2,r5", "zed:r1,r4", "-:r3"), shape(byName))
        // تنازلياً: zed قبل amy، و«بلا حساب» آخراً دائماً
        assertEquals(listOf("zed:r4,r1", "amy:r5,r2", "-:r3"), shape(RepoGroups.of(RepoSorting.sort(repos, RepoSort.NAME, false), accounts, RepoSort.NAME, false)))
        // بالإضافة: وقت إضافة الحساب (zed أُضيف أولاً)
        assertEquals(listOf("zed:r1,r4", "amy:r2,r5", "-:r3"), shape(RepoGroups.of(RepoSorting.sort(repos, RepoSort.ADDED, true), accounts, RepoSort.ADDED, true)))
        // بآخر فتح، الأحدث أولاً: في amy فُتح r5 عند 200، وفي zed أحدثه r1 عند 100
        val opened = RepoGroups.of(RepoSorting.sort(repos, RepoSort.OPENED, false), accounts, RepoSort.OPENED, false)
        assertEquals(listOf("amy:r5,r2", "zed:r1,r4", "-:r3"), shape(opened))
    }

    @Test
    fun aRepoBoundToAnAccountOnAnotherHostOrAGoneAccountIsWithoutAccount() {
        val odd = listOf(repo("x", "gitlab.com", "z", added = 1), repo("y", "github.com", "gone", added = 2))
        assertEquals(listOf("-:x,y"), shape(RepoGroups.of(odd, accounts, RepoSort.ADDED, true)))
        assertEquals(emptyList<String>(), shape(RepoGroups.of(emptyList(), accounts, RepoSort.ADDED, true)))
    }

    @Test
    fun theSharedLinkIsTheSitePageOrTheCloneLinkWithoutCredentials() {
        val gh = repo("r", "github.com", null, 1).copy(url = "https://github.com/o/r.git", remote = RemoteIdentity("github.com", "o", "r"))
        assertEquals("https://github.com/o/r", RepoGroups.shareLink(gh, WebLinks.site(gh, GitHubEndpoints())))
        val other = repo("s", "example.org", null, 1).copy(url = "https://me:secret@example.org/git/s.git")
        assertEquals("https://example.org/git/s.git", RepoGroups.shareLink(other, null))
    }

    @Test
    fun groupingIsOnByDefaultAndOldSettingsKeepIt() {
        assertEquals(true, ViewSettings().groupByAccount)
        val old = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(ViewSettings.serializer(), """{"repoSort":"NAME"}""")
        assertEquals(true, old.groupByAccount)
    }
}
