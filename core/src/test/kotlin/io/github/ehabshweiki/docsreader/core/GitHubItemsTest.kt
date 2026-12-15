package io.github.ehabshweiki.docsreader.core

import org.eclipse.jgit.api.Git
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.UUID

/**
 * الـ Issues والـ Pull Requests داخل التطبيق: قوائمها، وصفحة كل منها بمحادثته، وملفات الـ Pull Request
 * مقارنةً محلية. أمام الخادم الوهمي ومستودع git حقيقي.
 */
class GitHubItemsTest {
    private lateinit var tmp: File
    private lateinit var fake: FakeGitHub
    private lateinit var work: File
    private lateinit var git: Git

    private val token = "ghp_" + UUID.randomUUID().toString().replace("-", "")
    private val remote = RemoteIdentity("github.com", "team", "handbook")
    private val repo = "team/handbook"
    private lateinit var forked: String
    private lateinit var head: String

    private fun commit(name: String, text: String): String {
        File(work, name).apply { parentFile.mkdirs() }.writeText(text)
        git.add().addFilepattern(".").call()
        return git.commit().setMessage("change $name").call().name
    }

    private val words = ItemDocs.Words(
        open = "مفتوح", closed = "مغلق", merged = "مدموج", draft = "مسودة", noDescription = "لا وصف",
        approved = "موافقة", changesRequested = "طلب تعديلات", reviewed = "مراجعة", dismissed = "مراجعة أُلغيت",
        files = "ملفات", noComments = "لا تعليقات",
    )

    @Before
    fun setUp() {
        AndroidSafeSystemReader.install()
        tmp = Files.createTempDirectory("items-test").toFile()
        work = File(tmp, "team/handbook.git")
        git = Git.init().setDirectory(work).setInitialBranch("main").call()
        forked = commit("docs/guide.md", "# دليل\n\nفقرة أولى.\n")
        git.checkout().setCreateBranch(true).setName("feature").call()
        commit("docs/guide.md", "# دليل\n\nفقرة أولى معدّلة.\n")
        head = commit("docs/new.md", "ملف جديد\n")
        git.checkout().setName("main").call()
        // الفرع الهدف تقدّم بعد التفرّع: المقارنة من نقطة التفرّع لا من رأسه
        commit("docs/other.md", "على main وحده\n")
        // كما ينشر GitHub فرع كل Pull Request
        git.repository.updateRef("refs/pull/7/head").apply { setNewObjectId(git.repository.resolve(head)); forceUpdate() }
        fake = FakeGitHub(tmp)
        fake.users[token] = FakeGitHub.User("octo")
        fake.pulls += FakeGitHub.Pull(repo, 7, "feature", "main", body = "يصلح #3 ويضيف ملفاً.", title = "تحسين الدليل")
        fake.pulls += FakeGitHub.Pull(repo, 8, "feature", "main", title = "قديم", state = "closed", merged = true)
        fake.addIssue(repo, 3, "الفقرة الأولى ناقصة", "تنقصها **أمثلة**.", login = "ana", at = "2026-01-02T00:00:00Z")
        fake.addIssue(repo, 4, "خطأ إملائي", "", closed = true)
        fake.addIssueComment(repo, 3, "سأضيفها", login = "bob", at = "2026-01-03T00:00:00Z")
        fake.addIssueComment(repo, 7, "جاهز للمراجعة", login = "ana", at = "2026-01-03T00:00:00Z")
        fake.addReview(repo, 7, "APPROVED", "", at = "2026-01-08T00:00:00Z")
        fake.addReview(repo, 7, "COMMENTED", "", at = "2026-01-04T00:00:00Z")
        val root = fake.addReviewComment(repo, 7, "docs/guide.md", 3, "كلمة «معدّلة» زائدة", at = "2026-01-05T00:00:00Z")
        fake.addReviewComment(repo, 7, "docs/guide.md", 3, "صحيح، سأحذفها", login = "ana", replyTo = root, at = "2026-01-09T00:00:00Z")
    }

    @After
    fun tearDown() {
        fake.close()
        git.close()
        tmp.deleteRecursively()
    }

    private fun api() = GitHubApi(token, fake.endpoints())

    @Test
    fun listsTheIssuesAndThePullRequestsOpenOrClosed() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val open = api().items(remote, pulls = false, closed = false)
        // قائمة الـ Issues عند GitHub فيها الـ Pull Requests: لا تظهر هنا
        assertEquals(listOf(3), open.items.map { it.number })
        assertFalse(open.more)
        with(open.items.single()) {
            assertEquals("الفقرة الأولى ناقصة", title)
            assertEquals("ana", author)
            assertEquals(ItemState.OPEN, state)
            assertEquals(1, comments)
            assertFalse(pull)
        }
        assertEquals(listOf(4), api().items(remote, pulls = false, closed = true).items.map { it.number })
        val pulls = api().items(remote, pulls = true, closed = false).items
        assertEquals(listOf(7), pulls.map { it.number })
        assertEquals("feature", pulls.single().head)
        assertEquals("main", pulls.single().base)
        assertTrue(pulls.single().pull)
        val closed = api().items(remote, pulls = true, closed = true).items.single()
        assertEquals(ItemState.MERGED, closed.state)
        assertTrue(fake.requests.any { it.path.endsWith("/pulls") && it.query.orEmpty().contains("state=closed") })
    }

    @Test
    fun wordsAreSearchedOnGitHubInThisRepositoryOnly() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        assertEquals(listOf(3), api().items(remote, pulls = false, closed = false, words = "أمثلة").items.map { it.number })
        assertEquals(emptyList<Int>(), api().items(remote, pulls = false, closed = false, words = "غير موجود").items.map { it.number })
        val pr = api().items(remote, pulls = true, closed = false, words = "الدليل").items.single()
        assertEquals(7, pr.number)
        assertTrue(pr.pull)
        val sent = fake.requests.last { it.path.endsWith("/search/issues") }.query.orEmpty()
        val q = java.net.URLDecoder.decode(sent.substringAfter("q=").substringBefore('&'), "UTF-8")
        assertEquals("repo:team/handbook is:pr is:open الدليل", q)
    }

    @Test
    fun aPullRequestIsReadWithItsBranchesItsConversationAndItsReviews() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val item = api().item(remote, 7)
        assertTrue(item.pull)
        assertEquals("تحسين الدليل", item.title)
        assertEquals(head, item.headSha)
        assertEquals("feature", item.head)
        assertEquals(2, item.changedFiles)
        assertEquals(1, item.comments)
        assertFalse(item.fromFork)

        val entries = api().conversation(remote, item)
        val ordered = ItemDocs.order(entries)
        // المراجعة بلا نص ولا حكم لا تُعرض؛ والردّ تحت تعليقه وإن كُتب بعد الموافقة
        assertEquals(
            listOf(TalkKind.COMMENT to "ana", TalkKind.REVIEW_COMMENT to "rev", TalkKind.REVIEW_COMMENT to "ana", TalkKind.REVIEW to "rev"),
            ordered.map { it.kind to it.author },
        )
        assertEquals("APPROVED", ordered.last().reviewState)
        assertEquals("docs/guide.md", ordered[1].path)
        assertEquals(3, ordered[1].line)

        val page = ItemDocs.markdown(item, entries, remote, words) { "t$it" }
        // كل جزء من سطر الحال معزول باتجاهه: «#7» و«@ana» لا يتبادلان مكانيهما من اليمين
        val i = ItemDocs::isolate
        assertTrue(page, page.startsWith("# تحسين الدليل\n\n**مفتوح** · ${i("#7")} · ${i("@ana")} · "))
        assertTrue(page, page.contains("${i("`feature` → `main`")} · ${i("2 ملفات")} · ${i("+2 −1")}"))
        // الإشارة إلى Issue رابط إليه في المستودع نفسه
        assertTrue(page, page.contains("يصلح [#3](https://github.com/team/handbook/issues/3) ويضيف ملفاً."))
        assertTrue(page, page.contains(i("[`docs/guide.md:3`](https://github.com/team/handbook/blob/$head/docs/guide.md#L3)")))
        assertTrue(page, page.contains("> ${i("**@ana**")} · "))
        assertTrue(page, page.contains("✅ موافقة"))
    }

    @Test
    fun anIssueIsReadWithItsComments() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val item = api().item(remote, 3)
        assertFalse(item.pull)
        assertNull(item.head)
        val entries = api().conversation(remote, item)
        assertEquals(listOf("bob"), entries.map { it.author })
        // لا مراجعات لـ Issue: لا يُسأل عنها
        assertEquals(0, fake.requests.count { it.path.endsWith("/reviews") })
        val page = ItemDocs.markdown(item, entries, remote, words) { "t" }
        assertTrue(page, page.contains("تنقصها **أمثلة**."))
        assertTrue(page, page.contains("${ItemDocs.isolate("**@bob**")} · ${ItemDocs.isolate("t")}\n\nسأضيفها"))
        val empty = ItemDocs.markdown(api().item(remote, 4), emptyList(), remote, words) { "t" }
        assertTrue(empty, empty.contains("**مغلق**"))
        assertTrue(empty, empty.contains("*لا وصف*"))
        assertTrue(empty, empty.contains("*لا تعليقات*"))
    }

    @Test
    fun thePullRequestsFilesAreComparedFromWhereItsBranchLeftTheTarget() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        GitRepo.clone(fake.repoUrl(repo), File(tmp, "clone"), branch = "main", credentials = GitCredentials.forUrl(fake.repoUrl(repo), token, fake.endpoints())).use { local ->
            // الفرع feature ليس في النسخة المحلية (فرع واحد استُنسخ)
            assertNull(local.resolveCommit("feature"))
            val (base, tip) = local.fetchPull(7, listOf("main"), GitCredentials.forUrl(fake.repoUrl(repo), token, fake.endpoints()))!!
            assertEquals(head, tip.name)
            assertEquals(forked, base.name)
            assertEquals(listOf("docs/guide.md", "docs/new.md"), local.changedFiles(base.name, tip.name).map { it.newPath ?: it.oldPath }.sortedBy { it })
        }
    }

    @Test
    fun withoutAnAccountNoTokenIsSent() {
        val seen = ArrayList<HttpRequest>()
        val api = GitHubApi("", transport = HttpTransport { r -> seen += r; HttpResponse(200, emptyMap(), "[]") })
        assertEquals(0, api.items(remote, pulls = false, closed = false).items.size)
        assertFalse(seen.single().headers.containsKey("Authorization"))
        assertEquals("https://api.github.com/repos/team/handbook/issues?state=open&sort=updated&direction=desc&per_page=30&page=1", seen.single().url)
    }

    @Test
    fun linksToAnIssueOrAPullRequestOfTheSameRepositoryOpenInTheApp() {
        assertEquals(12, GitHubLinks.item("https://github.com/team/handbook/issues/12", remote))
        assertEquals(5, GitHubLinks.item("https://github.com/Team/Handbook/pull/5/files#diff-1", remote))
        assertEquals(5, GitHubLinks.item("https://github.com/team/handbook/pull/5#issuecomment-9", remote))
        assertNull(GitHubLinks.item("https://github.com/other/handbook/issues/12", remote))
        assertNull(GitHubLinks.item("https://gitlab.com/team/handbook/issues/12", remote))
        assertNull(GitHubLinks.item("https://github.com/team/handbook/blob/main/a.md", remote))
        // خادم بمنفذ (كالخادم الوهمي): المستودع يُعرف بلا منفذه
        assertEquals(7, GitHubLinks.item("http://127.0.0.1:8080/team/handbook/pull/7", RemoteIdentity("127.0.0.1", "team", "handbook")))
        assertEquals("https://github.com/team/handbook/pulls?q=is%3Apr+is%3Aclosed+%D8%AF%D9%84%D9%8A%D9%84",
            GitHubLinks.list("https://github.com", remote, pulls = true, closed = true, query = "دليل"))
        assertEquals("https://github.com/team/handbook/issues/3", GitHubLinks.item("https://github.com", remote, 3, pull = false))
    }

    @Test
    fun aReferenceIsLinkedOutsideCodeOnly() {
        val text = "انظر #3 و(#4).\n`#5` في سطر\n```\n#6\n```\nوكذلك #7 و`a` #8"
        assertEquals(
            "انظر [#3](https://github.com/team/handbook/issues/3) و([#4](https://github.com/team/handbook/issues/4)).\n`#5` في سطر\n```\n#6\n```\n" +
                "وكذلك [#7](https://github.com/team/handbook/issues/7) و`a` [#8](https://github.com/team/handbook/issues/8)",
            ItemDocs.linkRefs(text, remote),
        )
        // عنوان Markdown ورابط بمرساة لا يُمسّان
        assertEquals("# عنوان\n[x](#3)", ItemDocs.linkRefs("# عنوان\n[x](#3)", remote))
        assertEquals("العنوان \\*مهم\\* \\#1", ItemDocs.escape("العنوان *مهم* #1"))
    }
    @Test
    fun whyAListCouldNotBeReadIsDecidedOnceForBothApps() {
        fun e(kind: GitHubErrorKind, status: Int? = null) = GitHubException(kind, "x", status)
        assertEquals(ItemsProblem.ISSUES_OFF, ItemsProblem.of(e(GitHubErrorKind.INVALID, 410), signedIn = true))
        assertEquals(ItemsProblem.NETWORK, ItemsProblem.of(e(GitHubErrorKind.NETWORK), signedIn = false))
        assertEquals(ItemsProblem.RATE_LIMITED, ItemsProblem.of(e(GitHubErrorKind.RATE_LIMITED), signedIn = true))
        assertEquals(ItemsProblem.SIGN_IN_FOR_MORE, ItemsProblem.of(e(GitHubErrorKind.RATE_LIMITED), signedIn = false))
        assertEquals(ItemsProblem.NO_ACCESS, ItemsProblem.of(e(GitHubErrorKind.NOT_FOUND, 404), signedIn = true))
        assertEquals(ItemsProblem.SIGN_IN_TO_READ, ItemsProblem.of(e(GitHubErrorKind.NOT_FOUND, 404), signedIn = false))
        assertEquals(ItemsProblem.OTHER, ItemsProblem.of(IllegalStateException(), signedIn = true))
        // المستودع على GitHub وحده له Issues في التطبيق
        val gh = RepoEntry("a", "handbook", "https://github.com/team/handbook.git", "main", "a", addedAt = 0, remote = remote)
        val lab = RepoEntry("b", "handbook", "https://gitlab.com/team/handbook.git", "main", "b", addedAt = 0, remote = RemoteIdentity("gitlab.com", "team", "handbook"))
        assertTrue(GitHubLinks.onGitHub(gh, GitHubEndpoints()))
        assertFalse(GitHubLinks.onGitHub(lab, GitHubEndpoints()))
    }

    @Test
    fun aChangedFileOpensAsAComparisonOfItsTwoVersions() {
        val edited = FileChange(ChangeKind.MODIFIED, "a.md", "a.md")
        val moved = FileChange(ChangeKind.RENAMED, "old/b.md", "b.md")
        val gone = FileChange(ChangeKind.DELETED, "c.md", null)
        assertEquals(Location.Diff("r", "a.md", "t", baseRev = "f", basePath = "a.md", baseLabel = "f1"), FileCompare.ofChange("r", edited, "f", "t", "f1"))
        assertEquals("old/b.md", FileCompare.ofChange("r", moved, "f", "t", null).basePath)
        assertEquals(Location.Diff("r", "c.md", "t", baseRev = "f", basePath = "c.md", deleted = true), FileCompare.ofChange("r", gone, "f", "t", null))
    }
}
