package io.github.ehabshweiki.docsreader.desktop

import io.github.ehabshweiki.docsreader.core.GitHubItem
import io.github.ehabshweiki.docsreader.core.GitRepo
import io.github.ehabshweiki.docsreader.core.ItemState
import io.github.ehabshweiki.docsreader.core.Location
import kotlinx.coroutines.runBlocking
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.PersonIdent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.time.Instant
import java.time.ZoneOffset

/** GitHub على سطح المكتب دون شبكة: مخزن الرمز، وما يُكتب في البناء، وصفحة Issue في العارض. */
class DesktopGitHubTest {
    private lateinit var tmp: File

    @Before
    fun setUp() {
        GitRepo.Companion
        tmp = Files.createTempDirectory("desktop-github").toFile()
    }

    @After
    fun tearDown() {
        tmp.deleteRecursively()
    }

    @Test
    fun theTokenIsKeptForItsOwnerAloneAndClearedOnSignOut() {
        assumeFalse("DPAPI على ويندوز يفحصه Smoke", DesktopVault.isWindows())
        val file = File(tmp, "data/account.bin")
        val vault = DesktopVault(file)
        assertNull(vault.load())
        vault.save("{\"access\":\"t1\"}")
        assertEquals("{\"access\":\"t1\"}", vault.load())
        // لا يقرؤه غير صاحبه، من أول كتابة
        assertEquals(setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE), Files.getPosixFilePermissions(file.toPath()))
        // الكتابة الثانية تستبدل الأولى، ولا يبقى ملف مؤقت
        vault.save("{\"access\":\"t2\"}")
        assertEquals("{\"access\":\"t2\"}", vault.load())
        assertEquals(listOf("account.bin"), file.parentFile.list()!!.toList())
        vault.clear()
        assertFalse(file.exists())
        assertNull(vault.load())
    }

    @Test
    fun aFileThatCannotBeDecryptedReadsAsSignedOut() {
        // ملف من حساب ويندوز آخر أو جهاز آخر: DPAPI يرفضه، فيُطلب الدخول من جديد بلا خطأ
        val file = File(tmp, "account.bin").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)) }
        assertNull(DesktopVault(file, windows = true).load())
    }

    @Test
    fun theBuildCarriesTheGitHubAppIdentity() {
        // من gradle.properties، كما في BuildConfig أندرويد: الدخول برمز قصير متاح في هذا البناء
        assertNotNull(DesktopBuild.clientId)
        assertNotNull(DesktopBuild.appSlug)
    }

    @Test
    fun aRepositoryOutsideGitHubShowsItsFilesAndAnIssueOpensAsAPage() {
        val src = Git.init().setDirectory(File(tmp, "src")).setInitialBranch("main").call()
        File(tmp, "src/README.md").writeText("# أهلاً\n")
        src.add().addFilepattern(".").call()
        val who = PersonIdent("T", "t@example.com", Instant.ofEpochSecond(1_700_000_000), ZoneOffset.UTC)
        src.commit().setMessage("one").setAuthor(who).setCommitter(who).call()
        src.close()
        val m = DesktopModel(File(tmp, "data"))
        val path = File(tmp, "src").absoluteFile.invariantSeparatorsPath
        runBlocking { m.add("file://" + if (path.startsWith("/")) path else "/$path") }
        val entry = m.selected!!
        // مستودع من القرص ليس على GitHub: لا قوائم له، ولو اختيرت قبلُ لمستودع آخر
        assertFalse(m.github.onGitHub(entry))
        m.github.pane = DesktopGitHub.Pane.ISSUES
        assertEquals(DesktopGitHub.Pane.FILES, m.github.paneFor(entry))
        assertNull(m.github.currentKey()?.let { m.github.lists[it] })

        // صفحة Issue محفوظة: تُفتح موضعاً في التبويب، وتُبنى صفحتها للعارض بعنوانها أولاً
        val loc = Location.Issue(entry.id, 7)
        val item = GitHubItem(7, false, "عنوان الـ Issue", "نص.", "octocat", 0, 0, "https://github.com/o/r/issues/7", ItemState.OPEN, labels = listOf("docs"))
        m.github.keep(loc, DesktopGitHub.ItemView(item = item, readAt = 5))
        m.navigate(loc)
        assertEquals(loc, m.location)
        assertEquals("#7", tabTitle(loc))
        val text = DesktopGitHub.page(m.github.view(loc)!!, entry)!!
        assertTrue(text, text.startsWith("# عنوان الـ Issue\n"))
        assertTrue(text, text.contains("**مفتوح**") && text.contains("\u2068`docs`\u2069"))
        val spec = DesktopRequests.document(m.state, entry, m.repoForId(entry.id)!!, "#7", text, "5")
        assertNotNull(spec)
        assertTrue(spec!!.json.toString(), spec.json.toString().contains("عنوان الـ Issue"))
        // قبل أن تُقرأ: رقمها وحال القراءة أو سبب تعذّرها
        assertEquals("# #7\n\nتُقرأ من GitHub…\n", DesktopGitHub.waiting(loc, null))
        assertTrue(DesktopGitHub.waiting(loc, "لا وصول.").contains("لا وصول."))
        // رجوع إلى README كما في المتصفح
        m.back()
        assertEquals(Location.File(entry.id, "README.md"), m.location)
    }
}
