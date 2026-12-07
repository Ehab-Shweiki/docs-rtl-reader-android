package io.github.ehabshweiki.docsreader.core

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.PersonIdent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Date
import java.util.TimeZone
import java.util.UUID

/** مستودعات الحساب التي يصل إليها الدخول: برمز ملصوق، وبتطبيق GitHub. أمام الخادم الوهمي ومستودعات git حقيقية. */
class AccountReposTest {
    private lateinit var tmp: File
    private lateinit var fake: FakeGitHub

    // رمز ومعرّف وهميان يُبنيان عند التشغيل: لا رمز في المستودع أبداً
    private val token = "ghp_" + UUID.randomUUID().toString().replace("-", "")
    private val client = "Iv23" + UUID.randomUUID().toString().replace("-", "").take(16)

    /** مستودع فيه commit واحد وقته [day] من ديسمبر 2026. */
    private fun repo(name: String, day: Int, description: String? = null) {
        val dir = File(tmp, "$name.git")
        Git.init().setDirectory(dir).setInitialBranch("main").call().use { git ->
            File(dir, "README.md").writeText("# $name\n")
            git.add().addFilepattern(".").call()
            val who = PersonIdent("Test", "test@example.invalid", Date(1_796_083_200_000L + day * 86_400_000L), TimeZone.getTimeZone("UTC"))
            git.commit().setMessage("first").setAuthor(who).setCommitter(who).call()
        }
        if (description != null) File(dir, ".git/description").writeText(description + "\n")
    }

    @Before
    fun setUp() {
        AndroidSafeSystemReader.install()
        tmp = Files.createTempDirectory("account-repos").toFile()
        repo("team/handbook", 3, "دليل الفريق")
        repo("team/notes", 5)
        repo("team/secret", 1)
        repo("octo/blog", 4)
        fake = FakeGitHub(tmp)
        fake.privateRepos += listOf("team/handbook", "team/secret", "octo/blog")
        fake.users[token] = FakeGitHub.User("octo")
        fake.clients += client
    }

    @After
    fun tearDown() {
        fake.close()
        tmp.deleteRecursively()
    }

    private fun api(t: String = token) = GitHubApi(t, fake.endpoints())

    private fun signIn(): String {
        val auth = GitHubAuth(client, fake.endpoints())
        val code = auth.start()
        assertTrue(fake.approve(code.userCode, "octo"))
        return (auth.poll(code) as DevicePoll.Granted).tokens.access
    }

    private fun failure(block: () -> Unit): GitHubException = try {
        block()
        fail("expected a GitHubException")
        throw AssertionError()
    } catch (e: GitHubException) {
        e
    }

    @Test
    fun aPastedTokenListsTheRepositoriesOfItsOwner() {
        val reachable = api().reachable(viaApp = false)
        assertEquals("the most recently pushed first", listOf("team/notes", "octo/blog", "team/handbook", "team/secret"), reachable.repos.map { it.fullName })
        assertTrue("a pasted token has no installations", reachable.installations.isEmpty())

        val handbook = reachable.repos.single { it.fullName == "team/handbook" }
        assertTrue(handbook.private)
        assertEquals(fake.repoUrl("team/handbook"), handbook.cloneUrl)
        assertEquals("main", handbook.defaultBranch)
        assertEquals("دليل الفريق", handbook.description)
        assertEquals(1_796_083_200_000L + 3 * 86_400_000L, handbook.pushedAt)
        val notes = reachable.repos.single { it.fullName == "team/notes" }
        assertFalse(notes.private)
        assertNull(notes.description)

        val asked = fake.requests.single()
        assertEquals("/api/user/repos", asked.path)
        assertEquals("sort=pushed&per_page=100&page=1", asked.query)

        // رمز دقيق لم يُمنح مستودعاً: لا يظهر في قائمته
        fake.denied[token] = setOf("team/secret")
        assertFalse(api().reachable(viaApp = false).repos.any { it.fullName == "team/secret" })

        // الرمز الملصوق لا يُسأل عن أماكن التثبيت: GitHub يرفضه هناك
        assertEquals(GitHubErrorKind.FORBIDDEN, failure { api().reachable(viaApp = true) }.kind)
    }

    @Test
    fun aGitHubSignInReachesOnlyWhereTheAppIsInstalled() {
        val access = signIn()

        // دخل ولم يختر مستودعاً بعد: لا مكان تثبيت، ولا مستودع
        fake.requests.clear()
        val nothing = api(access).reachable(viaApp = true)
        assertTrue(nothing.installations.isEmpty())
        assertTrue(nothing.repos.isEmpty())
        assertEquals(listOf("/api/user/installations"), fake.requests.map { it.path })

        // اختار مستودعين عند مالكين: مكانا تثبيت، ومستودعاهما فقط
        fake.installed["octo"] = setOf("team/handbook", "octo/blog")
        fake.requests.clear()
        val reachable = api(access).reachable(viaApp = true)
        assertEquals(setOf("team", "octo"), reachable.installations.map { it.account }.toSet())
        assertTrue(reachable.installations.none { it.allRepos })
        assertEquals(listOf("octo/blog", "team/handbook"), reachable.repos.map { it.fullName })
        assertEquals(3, fake.requests.size)
        assertTrue(fake.requests.drop(1).all { Regex("/api/user/installations/\\d+/repositories").matches(it.path) })
    }

    @Test
    fun aGitHubSignInClonesOnlyWhatWasChosen() {
        assumeTrue("needs git http-backend", FakeGitHub.gitAvailable())
        val access = signIn()
        fake.installed["octo"] = setOf("team/handbook")
        val endpoints = fake.endpoints()
        fun kindOf(block: () -> Unit) = runCatching(block).exceptionOrNull()?.let(::gitErrorKind)
        fun creds(repo: String) = GitCredentials.forUrl(fake.repoUrl(repo), access, endpoints)

        val chosen = api(access).reachable(viaApp = true).repos.single()
        GitRepo.clone(chosen.cloneUrl, File(tmp, "clone-1"), credentials = GitCredentials.forUrl(chosen.cloneUrl, access, endpoints)).use { repo ->
            assertEquals("# team/handbook\n", repo.readFile("main", "README.md")?.toString(Charsets.UTF_8))
        }
        // مستودع خاص لم يُختر: «غير موجود»، كما يجيب GitHub
        assertEquals(GitErrorKind.NOT_FOUND, kindOf { GitRepo.clone(fake.repoUrl("team/secret"), File(tmp, "clone-2"), credentials = creds("team/secret")) })
        // مستودع عام: يُقرأ دون اختيار
        GitRepo.clone(fake.repoUrl("team/notes"), File(tmp, "clone-3"), credentials = creds("team/notes")).use { repo ->
            assertEquals("# team/notes\n", repo.readFile("main", "README.md")?.toString(Charsets.UTF_8))
        }
    }

    @Test
    fun manyRepositoriesComeInPages() {
        fake.routes["GET /api/user/repos"] = { ex ->
            val page = Regex("(?:^|&)page=(\\d+)").find(ex.requestURI.rawQuery.orEmpty())!!.groupValues[1].toInt()
            val from = (page - 1) * 100
            val items = (from until minOf(from + 100, 130)).joinToString(",") { i ->
                // الصفحة الثانية فيها عنصر بلا اسم، وعنصر بلا رابط استنساخ
                when (i) {
                    110 -> """{"id":$i,"private":false}"""
                    111 -> """{"full_name":"octo/no-url","private":true}"""
                    else -> """{"full_name":"octo/repo-$i","private":false,"clone_url":"https://github.com/octo/repo-$i.git","pushed_at":"2026-01-01T00:00:00Z"}"""
                }
            }
            ex.reply(200, "[$items]")
        }
        val repos = api().reachable(viaApp = false).repos
        assertEquals("an entry without a name is skipped", 129, repos.size)
        assertEquals(2, fake.requests.size)
        // بلا رابط في الجواب: يُبنى من اسم المستودع وخادم git
        assertEquals("https://127.0.0.1/octo/no-url.git", repos.single { it.fullName == "octo/no-url" }.cloneUrl)
    }
}
