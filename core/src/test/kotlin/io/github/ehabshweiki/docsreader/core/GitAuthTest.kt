package io.github.ehabshweiki.docsreader.core

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.transport.CredentialItem
import org.eclipse.jgit.transport.URIish
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.ServerSocket
import java.nio.file.Files
import java.util.UUID

/** الرمز يذهب إلى خادم GitHub وحده، والمستودع الخاص يُستنسخ به ويُرفض بدونه. */
class GitAuthTest {
    private lateinit var tmp: File
    private val token = "ghp_" + UUID.randomUUID().toString().replace("-", "")

    @Before
    fun setUp() {
        AndroidSafeSystemReader.install()
        tmp = Files.createTempDirectory("gitauth-test").toFile()
    }

    @After
    fun tearDown() {
        tmp.deleteRecursively()
    }

    @Test
    fun credentialsAreOfferedToGitHubOverHttpsOnly() {
        assertNotNull(GitCredentials.forUrl("https://github.com/owner/name", token))
        assertNotNull(GitCredentials.forUrl("https://GitHub.com/owner/name.git", token))
        assertNotNull(GitCredentials.forUrl("https://someone@github.com/owner/name.git", token))

        assertNull("plain http", GitCredentials.forUrl("http://github.com/owner/name", token))
        assertNull("git protocol", GitCredentials.forUrl("git://github.com/owner/name", token))
        assertNull("ssh", GitCredentials.forUrl("git@github.com:owner/name.git", token))
        assertNull("another host", GitCredentials.forUrl("https://gitlab.com/owner/name", token))
        assertNull("look-alike host", GitCredentials.forUrl("https://github.com.example.org/owner/name", token))
        assertNull("look-alike host", GitCredentials.forUrl("https://notgithub.com/owner/name", token))
        assertNull("github.com as a user name", GitCredentials.forUrl("https://github.com@example.org/owner/name", token))
        assertNull("no token", GitCredentials.forUrl("https://github.com/owner/name", null))
        assertNull("empty token", GitCredentials.forUrl("https://github.com/owner/name", ""))
    }

    @Test
    fun theProviderAnswersForItsHostOnly() {
        val provider = GitCredentials(token).provider()
        val user = CredentialItem.Username()
        val pass = CredentialItem.Password()
        assertTrue(provider.get(URIish("https://github.com/owner/name.git"), user, pass))
        assertEquals("x-access-token", user.value)
        assertEquals(token, String(pass.value))

        val user2 = CredentialItem.Username()
        val pass2 = CredentialItem.Password()
        // عنوان تحويل إلى خادم آخر: لا يُعطى الرمز
        assertFalse(provider.get(URIish("https://example.org/owner/name.git"), user2, pass2))
        assertNull(user2.value)
        assertNull(pass2.value)
        assertFalse(provider.get(URIish("http://github.com/owner/name.git"), user2, pass2))
    }

    @Test
    fun theTokenIsNotPrinted() {
        assertFalse(GitCredentials(token).toString().contains(token))
    }

    @Test
    fun privateRepositoryOverHttp() {
        assumeTrue("needs git http-backend", FakeGitHub.gitAvailable())
        val root = File(tmp, "served")
        val work = File(root, "team/handbook.git")
        val upstream = Git.init().setDirectory(work).setInitialBranch("main").call()
        fun commit(name: String, text: String): String {
            File(work, name).writeText(text)
            upstream.add().addFilepattern(".").call()
            return upstream.commit().setMessage("add $name").call().name
        }
        val first = commit("README.md", "# دليل الفريق\n")
        val publicWork = File(root, "team/site.git")
        Git.init().setDirectory(publicWork).setInitialBranch("main").call().use {
            File(publicWork, "index.md").writeText("public\n")
            it.add().addFilepattern(".").call()
            it.commit().setMessage("public").call()
        }

        FakeGitHub(root).use { fake ->
            fake.privateRepos += "team/handbook"
            fake.users[token] = FakeGitHub.User("octo")
            val url = fake.repoUrl("team/handbook")
            val endpoints = fake.endpoints()
            var n = 0
            fun target() = File(tmp, "clone-${n++}")
            fun kindOf(block: () -> Unit) = runCatching(block).exceptionOrNull()?.let(::gitErrorKind)

            // بلا رمز: يُرفض، ويُفهم الرفض أنه طلب دخول
            assertEquals(GitErrorKind.AUTH, kindOf { GitRepo.clone(url, target()) })

            // رمز مقيَّد بـ github.com لا يُرسَل إلى خادم آخر
            fake.requests.clear()
            assertNull(GitCredentials.forUrl(url, token))
            assertEquals(GitErrorKind.AUTH, kindOf { GitRepo.clone(url, target(), credentials = GitCredentials(token)) })
            assertTrue("no credentials may reach a foreign host", fake.requests.none { it.authorization != null })

            // رمز خاطئ
            val wrong = GitCredentials("ghp_wrong", endpoints.gitHost, allowHttp = true)
            assertEquals(GitErrorKind.AUTH, kindOf { GitRepo.clone(url, target(), credentials = wrong) })

            // الرمز الصحيح: استنساخ كامل وسطحي، ثم تحديث
            val creds = GitCredentials.forUrl(url, token, endpoints)
            assertNotNull(creds)
            GitRepo.clone(url, target(), credentials = creds).use { repo ->
                assertEquals(first, repo.resolveCommit("main")?.name)
                assertEquals("# دليل الفريق\n", repo.readFile("main", "README.md")?.toString(Charsets.UTF_8))
                val second = commit("guide.md", "خطوات\n")
                assertEquals(GitErrorKind.AUTH, kindOf { repo.fetch() })
                assertEquals(first, repo.resolveCommit("main")?.name)
                val updates = repo.fetch(credentials = creds)
                assertEquals(second, updates.single().newId)
                assertEquals(second, repo.resolveCommit("main")?.name)
            }
            GitRepo.clone(url, target(), depth = 1, credentials = creds).use { repo ->
                assertTrue(repo.isShallow)
                assertEquals("خطوات\n", repo.readFile("main", "guide.md")?.toString(Charsets.UTF_8))
            }

            // رمز صحيح لم يُمنح هذا المستودع: GitHub يجيب «غير موجود»
            fake.denied[token] = setOf("team/handbook")
            assertEquals(GitErrorKind.NOT_FOUND, kindOf { GitRepo.clone(url, target(), credentials = creds) })
            fake.denied.clear()

            // مستودع عام: يُستنسخ دون أن يُرسَل الرمز أصلاً
            fake.requests.clear()
            val publicUrl = fake.repoUrl("team/site")
            GitRepo.clone(publicUrl, target(), credentials = GitCredentials.forUrl(publicUrl, token, endpoints)).use { repo ->
                assertEquals("public\n", repo.readFile("main", "index.md")?.toString(Charsets.UTF_8))
            }
            assertTrue("a public repository needs no token", fake.requests.none { it.authorization != null })

            // مستودع غير موجود، بلا رمز: طلب دخول كما في GitHub
            assertEquals(GitErrorKind.AUTH, kindOf { GitRepo.clone(fake.repoUrl("team/none"), target()) })
        }
        upstream.close()
    }

    @Test
    fun anUnreachableServerIsANetworkError() {
        val port = ServerSocket(0).use { it.localPort }
        val error = runCatching { GitRepo.clone("http://127.0.0.1:$port/a/b.git", File(tmp, "x")) }.exceptionOrNull()
        assertNotNull(error)
        assertEquals(GitErrorKind.NETWORK, gitErrorKind(error!!))
    }
}
