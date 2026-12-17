package io.github.ehabshweiki.repolens.desktop

import io.github.ehabshweiki.repolens.core.Account
import io.github.ehabshweiki.repolens.core.AppState
import io.github.ehabshweiki.repolens.core.GitErrorKind
import io.github.ehabshweiki.repolens.core.GitRepo
import io.github.ehabshweiki.repolens.core.HostAccount
import io.github.ehabshweiki.repolens.core.RepoEntry
import io.github.ehabshweiki.repolens.core.StateStore
import io.github.ehabshweiki.repolens.core.TokenSet
import io.github.ehabshweiki.repolens.core.WebHostKind
import kotlinx.coroutines.runBlocking
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.errors.TransportException
import org.eclipse.jgit.lib.PersonIdent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneOffset

/**
 * الحسابات على سطح المكتب (P4.43) دون شبكة: لكل حساب ملف رمزه، وكل مستودع بحسابه وحده، والرمز لا يُعطى
 * إلا لخادم حسابه.
 */
class DesktopAccountsTest {
    private lateinit var tmp: File
    private lateinit var base: File

    private val work = HostAccount("work-1", WebHostKind.GITHUB, "https://github.com", "https://api.github.com", "work", gitUser = "x-access-token")
    private val home = HostAccount("home-2", WebHostKind.GITHUB, "https://github.com", "https://api.github.com", "home", gitUser = "x-access-token")
    private val lab = HostAccount("lab-3", WebHostKind.GITLAB, "https://gitlab.com", "https://gitlab.com/api/v4", "lab", gitUser = "lab")

    @Before
    fun setUp() {
        GitRepo.Companion
        tmp = Files.createTempDirectory("desktop-accounts").toFile()
        base = File(tmp, "data")
    }

    @After
    fun tearDown() {
        tmp.deleteRecursively()
    }

    private fun repo(id: String, url: String, accountId: String?) =
        RepoEntry(id = id, name = id, url = url, branch = "main", dirName = id, addedAt = 1, accountId = accountId)

    private fun model(vararg repos: RepoEntry, accounts: List<HostAccount> = listOf(work, home, lab)): DesktopModel {
        StateStore(File(base, "state.json")).save(AppState(repos = repos.toList(), accounts = accounts))
        return DesktopModel(base)
    }

    @Test
    fun eachAccountHasItsOwnTokenFile() {
        assumeFalse("DPAPI على ويندوز يفحصه Smoke", DesktopVault.isWindows())
        val a = DesktopVault.forAccount(base, "work-1")
        val b = DesktopVault.forAccount(base, "home-2")
        a.save("{\"access\":\"w\"}")
        b.save("{\"access\":\"h\"}")
        assertEquals("{\"access\":\"w\"}", a.load())
        assertEquals("{\"access\":\"h\"}", b.load())
        assertEquals(setOf("work-1.bin", "home-2.bin"), File(base, "accounts").list()!!.toSet())
        // حذف حساب يحذف ملفه وحده
        a.clear()
        assertNull(a.load())
        assertEquals("{\"access\":\"h\"}", b.load())
        // معرّف لا يصلح اسم ملف لا يُقبل: لا يخرج المسار من مجلد الحسابات
        assertTrue(runCatching { DesktopVault.forAccount(base, "../state") }.isFailure)
        assertTrue(runCatching { DesktopVault.forAccount(base, "") }.isFailure)
    }

    @Test
    fun aRepositoryUsesItsOwnAccountAndNoOther() {
        assumeFalse("DPAPI على ويندوز يفحصه Smoke", DesktopVault.isWindows())
        val m = model(
            repo("w", "https://github.com/acme/private", "work-1"),
            repo("h", "https://github.com/me/notes", "home-2"),
            repo("none", "https://github.com/o/public", null),
            // حساب GitLab رُبط بمستودع على GitHub (حالة تالفة): لا يُستعمل
            repo("odd", "https://github.com/o/odd", "lab-3"),
        )
        m.sessions.set(work, TokenSet("work-token"))
        m.sessions.set(home, TokenSet("home-token"))
        m.sessions.set(lab, TokenSet("lab-token"))
        assertEquals(work, m.accountOf(m.state.repo("w")))
        assertEquals(home, m.accountOf(m.state.repo("h")))
        assertNull(m.accountOf(m.state.repo("none")))
        assertNull(m.accountOf(m.state.repo("odd")))

        // الاستنساخ والجلب برمز حساب المستودع وحده، ولخادمه وحده
        assertEquals("work-token", m.withGit("https://github.com/acme/private", m.accountOf(m.state.repo("w"))) { it }!!.token)
        assertEquals("home-token", m.withGit("https://github.com/me/notes", m.accountOf(m.state.repo("h"))) { it }!!.token)
        assertNull(m.withGit("https://github.com/o/public", null) { it })
        assertNull(m.withGit("https://gitlab.com/acme/private", work) { it })
        assertNull(m.withGit("http://github.com/acme/private", work) { it })

        // ما يُطلب من GitHub لمستودع بلا حساب GitHub لا يُرسل برمز حساب آخر
        assertNull(m.withGitHub(m.state.repo("none")) { "called" })
        assertNull(m.withGitHub(m.state.repo("odd")) { "called" })
        assertFalse(m.comments.hasAccount("none"))
        assertTrue(m.comments.hasAccount("w"))
    }

    @Test
    fun aRepositoryIsBoundOnlyToAnAccountOnItsServer() {
        val m = model(repo("w", "https://github.com/acme/private", null))
        m.setRepoAccount("w", "lab-3")
        assertNull(m.state.repo("w")!!.accountId)
        m.setRepoAccount("w", "home-2")
        assertEquals("home-2", m.state.repo("w")!!.accountId)
        m.setRepoAccount("w", null)
        assertNull(m.state.repo("w")!!.accountId)
        // الربط يبقى بعد إعادة الفتح
        m.setRepoAccount("w", "work-1")
        assertEquals("work-1", DesktopModel(base).state.repo("w")!!.accountId)
    }

    @Test
    fun aSignedOutAccountIsNotUsedAndKeepsItsRepositories() {
        val m = model(repo("w", "https://github.com/acme/private", "work-1"), accounts = listOf(work.copy(signedOut = true), home))
        // لا يُستعمل حساب خرج، ولا يُستعمل حساب آخر على الخادم نفسه بدلاً منه
        assertNull(m.accountOf(m.state.repo("w")))
        assertEquals("work-1", m.state.repo("w")!!.accountId)
    }

    @Test
    fun removingAnAccountUnbindsItsRepositoriesAndDeletesItsToken() {
        assumeFalse("DPAPI على ويندوز يفحصه Smoke", DesktopVault.isWindows())
        val m = model(repo("w", "https://github.com/acme/private", "work-1"), repo("h", "https://github.com/me/notes", "home-2"))
        m.sessions.set(work, TokenSet("work-token"))
        m.sessions.set(home, TokenSet("home-token"))
        runBlocking { m.github.removeAccount("work-1") }
        assertEquals(listOf("home-2", "lab-3"), m.state.accounts.map { it.id })
        assertNull(m.state.repo("w")!!.accountId)
        assertEquals("home-2", m.state.repo("h")!!.accountId)
        assertFalse(File(base, "accounts/work-1.bin").exists())
        assertTrue(File(base, "accounts/home-2.bin").exists())
    }

    @Test
    fun cloningBindsOnlyAnAccountOnTheLinksServer() {
        val src = Git.init().setDirectory(File(tmp, "src")).setInitialBranch("main").call()
        File(tmp, "src/README.md").writeText("# أهلاً\n")
        src.add().addFilepattern(".").call()
        val who = PersonIdent("T", "t@example.com", Instant.ofEpochSecond(1_700_000_000), ZoneOffset.UTC)
        src.commit().setMessage("one").setAuthor(who).setCommitter(who).call()
        src.close()
        val m = model()
        val path = File(tmp, "src").absoluteFile.invariantSeparatorsPath
        // حساب GitHub طُلب لرابط على القرص: لا يُربط به، ولا يُعطى رمزه
        runBlocking { m.add("file://" + if (path.startsWith("/")) path else "/$path", accountId = "work-1") }
        assertNull(m.selected!!.accountId)
    }

    @Test
    fun aFailureSaysWhatToDoForTheRepositorysAccount() {
        val m = model()
        val auth = TransportException("https://github.com/acme/private: not authorized")
        assertEquals(GitErrorKind.AUTH, io.github.ehabshweiki.repolens.core.gitErrorKind(auth))
        // حسابات على الخادم ولا حساب للمستودع: يُختار له أحدها
        assertTrue(m.gitFailure(auth, "https://github.com/acme/private", null).contains("الحساب…"))
        assertTrue(m.gitFailure(auth, "https://github.com/acme/private", null, adding = true).contains("خيارات الاستنساخ"))
        // لا حساب على الخادم: يُضاف حساب
        assertTrue(m.gitFailure(auth, "https://gitea.example.com/a/b", null).contains("gitea.example.com"))
        // للمستودع حساب: يُراجع هو، باسمه
        assertTrue(m.gitFailure(auth, "https://github.com/acme/private", home).contains(home.label))
    }

    @Test
    fun theDataOf033MovesToTheNewFolderWithItsAccount() {
        val old = File(tmp, "DocsRtlReader")
        StateStore(File(old, "state.json")).save(
            AppState(repos = listOf(repo("r1", "https://github.com/a/b", null)), legacyAccount = Account("me", scopes = listOf("repo"))),
        )
        File(old, "repos/r1").mkdirs()
        File(old, "repos/r1/HEAD").writeText("ref: refs/heads/main")
        File(old, "notes.json").writeText("[]")
        File(old, "chromium/bin").mkdirs()
        DesktopVault.legacy(old).save("old-token")
        assertTrue(DesktopDirs.adoptLegacy(old, base))
        assertFalse(old.exists())
        assertTrue(File(base, "repos/r1/HEAD").isFile)
        assertTrue(File(base, "notes.json").isFile)
        // ملفات Chromium القديمة لا تُنقل
        assertFalse(File(base, "chromium").exists())
        val m = DesktopModel(base)
        val a = m.state.accounts.single()
        assertEquals("me", a.login)
        assertFalse(a.signedOut)
        assertEquals(a.id, m.state.repos.single().accountId)
        assertEquals("old-token", DesktopVault.forAccount(base, a.id).load())
        assertFalse(File(base, "account.bin").exists())
        assertNull(StateStore(File(base, "state.json")).load().legacyAccount)
        // مجلد فيه مستودعات لا يُكتب فوقه
        val again = File(tmp, "again")
        StateStore(File(again, "state.json")).save(AppState(repos = listOf(repo("x", "https://github.com/x/y", null))))
        assertFalse(DesktopDirs.adoptLegacy(again, base))
        assertTrue(File(again, "state.json").isFile)
        assertFalse(DesktopDirs.adoptLegacy(null, base))
        assertEquals("DocsRtlReader", DesktopDirs.legacyDir("Windows 11", mapOf("LOCALAPPDATA" to "C:\\L"), "C:\\U")!!.name)
        assertNull(DesktopDirs.legacyDir("Linux", mapOf(DesktopDirs.OVERRIDE to "/x"), "/home/u"))
    }
}

