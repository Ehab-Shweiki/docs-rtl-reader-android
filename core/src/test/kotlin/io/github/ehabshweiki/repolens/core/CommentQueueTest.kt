package io.github.ehabshweiki.repolens.core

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

/** طابور الإرسال وجولة القراءة وعلامات العارض، كما يستعملها أندرويد وسطح المكتب. أمام الخادم الوهمي. */
class CommentQueueTest {
    private lateinit var tmp: File
    private lateinit var fake: FakeGitHub
    private lateinit var work: File
    private lateinit var git: Git
    private val token = "ghp_" + UUID.randomUUID().toString().replace("-", "")
    private val remote = RemoteIdentity("github.com", "team", "handbook")
    private lateinit var changed: String

    private fun guide(vararg replace: Pair<Int, String>): String {
        val lines = (1..20).map { "سطر $it" }.toMutableList()
        replace.forEach { (n, text) -> lines[n - 1] = text }
        return lines.joinToString("\n", postfix = "\n")
    }

    private fun commit(name: String, text: String): String {
        File(work, name).apply { parentFile.mkdirs() }.writeText(text)
        git.add().addFilepattern(".").call()
        return git.commit().setMessage("change $name").call().name
    }

    @Before
    fun setUp() {
        AndroidSafeSystemReader.install()
        tmp = Files.createTempDirectory("queue-test").toFile()
        work = File(tmp, "team/handbook.git")
        git = Git.init().setDirectory(work).setInitialBranch("main").call()
        commit("docs/guide.md", guide())
        git.checkout().setCreateBranch(true).setName("feature").call()
        changed = commit("docs/guide.md", guide(3 to "سطر ثالث جديد", 4 to "سطر رابع جديد"))
        fake = FakeGitHub(tmp)
        fake.users[token] = FakeGitHub.User("octo")
        fake.pulls += FakeGitHub.Pull("team/handbook", 7, "feature", "main")
    }

    @After
    fun tearDown() {
        fake.close()
        git.close()
        tmp.deleteRecursively()
    }

    private fun comment(id: String, range: LineRange, branch: String? = "feature", asIssue: Boolean = false, queued: Boolean = true, repoId: String = "r1") = Comment(
        id = id, repoId = repoId, path = "docs/guide.md", commit = changed, line = range.line, lineEnd = range.lineEnd,
        type = CommentType.NOTE, body = "تعليق $id", quote = "سطر", createdAt = 1, branch = branch, asIssue = asIssue, queued = queued,
    )

    /** قائمة التعليقات كما يحفظها التطبيق، والطابور فوقها. */
    private class Harness(start: List<Comment>, private val api: (repoId: String) -> GitHubApi?, private val remote: RemoteIdentity?) {
        var list = start
        val sendingNow = mutableSetOf<String>()
        var maxSending = 0
        fun queue() = CommentQueue(
            comments = { list },
            update = { id, f -> list = list.map { if (it.id == id) f(it) else it } },
            remoteOf = { remote },
            sending = { ids, on -> if (on) sendingNow += ids else sendingNow -= ids.toSet(); maxSending = maxOf(maxSending, sendingNow.size) },
            github = object : GitHubCalls {
                override fun <T> call(repoId: String, block: (GitHubApi) -> T): Result<T>? = api(repoId)?.let { a -> runCatching { block(a) } }
            },
        )
    }

    private fun api() = GitHubApi(token, fake.endpoints())

    @Test
    fun reviewCommentsOnOneBranchGoAsOneReviewAndTheRestAlone() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val h = Harness(
            listOf(comment("a", LineRange(3, 3)), comment("b", LineRange(4, 4)), comment("c", LineRange(3, 3), asIssue = true), comment("d", LineRange(5, 5), queued = false)),
            { api() }, remote,
        )
        val out = h.queue().run()
        assertEquals(3, out.sent)
        assertEquals(2, out.grouped)
        assertEquals(7, out.groupedPull)
        assertEquals(0, out.refused)
        assertNull(out.stopped)
        assertEquals(0, out.waiting)
        // مراجعة واحدة بتعليقين، ثم Issue؛ وما لم يُطلب إرساله لم يُرسل
        assertEquals(listOf("review-group", "issue"), fake.created.map { it.kind })
        assertEquals(CommentTarget.REVIEW, h.list.first { it.id == "a" }.sent?.target)
        assertEquals(CommentTarget.ISSUE, h.list.first { it.id == "c" }.sent?.target)
        assertNull(h.list.first { it.id == "d" }.sent)
        assertTrue(h.list.none { it.queued })
        // «يُرسل الآن» يُبلَّغ ثم يُمسح
        assertEquals(2, h.maxSending)
        assertTrue(h.sendingNow.isEmpty())
    }

    @Test
    fun aGroupGitHubRefusesIsSentOneByOne() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val h = Harness(listOf(comment("good", LineRange(3, 3)), comment("outside", LineRange(15, 15))), { api() }, remote)
        val out = h.queue().run()
        assertEquals(2, out.sent)
        assertEquals(0, out.grouped)
        // السطر خارج ما غيّره الـ Pull Request صار Issue، والآخر تعليق مراجعة
        assertEquals(CommentTarget.REVIEW, h.list.first { it.id == "good" }.sent?.target)
        assertEquals(CommentTarget.ISSUE, h.list.first { it.id == "outside" }.sent?.target)
    }

    @Test
    fun noConnectionKeepsTheQueueAndARefusalIsKeptWithTheComment() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        // لا خادم: انقطاع يوقف الطابور وتبقى تعليقاته فيه
        val down = GitHubApi(token, GitHubEndpoints(apiBase = "http://127.0.0.1:1/api", gitHost = "127.0.0.1", loginBase = "http://127.0.0.1:1"))
        val offline = Harness(listOf(comment("a", LineRange(3, 3), branch = null), comment("b", LineRange(4, 4), branch = null)), { down }, remote)
        val stopped = offline.queue().run()
        assertEquals(GitHubErrorKind.NETWORK, stopped.stopped)
        assertEquals(0, stopped.sent)
        assertEquals(2, stopped.waiting)
        assertTrue(offline.list.all { it.queued && it.failure == null })

        // بلا دخول: يبقى الطابور إلى الدخول التالي
        val out = Harness(listOf(comment("a", LineRange(3, 3))), { null }, remote).queue().run()
        assertTrue(out.signedOut)
        assertEquals(1, out.waiting)

        // P4.43: مستودع بلا حساب ينتظر، ويمضي الإرسال لمستودع له حساب
        val mixed = Harness(
            listOf(comment("n", LineRange(3, 3), asIssue = true).copy(repoId = "none"), comment("m", LineRange(3, 3), asIssue = true)),
            { id -> if (id == "none") null else api() },
            remote,
        )
        val m = mixed.queue().run()
        assertTrue(m.signedOut)
        assertEquals(1, m.sent)
        assertEquals(1, m.waiting)
        assertTrue(mixed.list.first { it.id == "n" }.queued)

        // رمز بلا صلاحية الكتابة: رفض يُحفظ مع التعليق ويخرجه من الطابور
        fake.missing[token] = setOf("issues")
        val refused = Harness(listOf(comment("x", LineRange(3, 3), asIssue = true)), { api() }, remote)
        val r = refused.queue().run()
        assertEquals(1, r.refused)
        val c = refused.list.single()
        assertFalse(c.queued)
        assertEquals(GitHubErrorKind.FORBIDDEN, c.failure?.kind)

        // مستودع لا يُرسل إليه (ليس على GitHub): يخرج من الطابور بلا طلب
        val elsewhere = Harness(listOf(comment("y", LineRange(3, 3))), { api() }, null)
        assertEquals(0, elsewhere.queue().run().waiting)
        assertFalse(elsewhere.list.single().queued)
    }

    @Test
    fun enqueueKeepsWhatWasSentAndClearsAnOldRefusal() {
        val sent = comment("s", LineRange(1, 1), queued = false).copy(sent = Sent(CommentTarget.ISSUE, "u", 1, 3, 9))
        val failed = comment("f", LineRange(1, 1), queued = false).copy(failure = SendFailure(GitHubErrorKind.FORBIDDEN, "no"), asIssue = true)
        val other = comment("o", LineRange(1, 1), queued = false, repoId = "gitlab")
        val list = CommentQueue.enqueue(listOf(sent, failed, other), listOf("s", "f", "o"), asIssue = null) { it == "r1" }
        assertFalse(list[0].queued)
        assertTrue(list[1].queued && list[1].failure == null && list[1].asIssue)
        assertFalse(list[2].queued)
        // «إرسال Issue» يفرض الشكل
        assertTrue(CommentQueue.enqueue(listOf(comment("n", LineRange(1, 1), queued = false)), listOf("n"), asIssue = true) { true }.single().asIssue)
    }

    private fun rc(id: Long, target: CommentTarget, issue: Int? = null, author: String = "ana") =
        RemoteComment(id, target, "docs/guide.md", Anchor("c", 1, 1), author = author, body = "b", createdAt = id, url = "u", issue = issue)

    @Test
    fun aReadReplacesWhatItReadAndKeepsWhatItCouldNot() {
        val before = listOf(rc(1, CommentTarget.REVIEW), rc(2, CommentTarget.COMMIT), rc(3, CommentTarget.ISSUE, issue = 5), rc(4, CommentTarget.ISSUE))
        val read = CommentRead(
            "feature",
            ReviewRead(7, listOf(rc(10, CommentTarget.REVIEW, author = "octo")), conversation = null),
            Result.failure(GitHubException(GitHubErrorKind.FORBIDDEN, "no", 403)),
            Result.success(listOf(rc(11, CommentTarget.ISSUE, issue = 6))),
        )
        val after = read.merge(before)
        // المراجعة والـ Issues قُرئت فحلّت محل المحفوظ؛ الـ commits والمحادثة تعذّرتا فبقي المحفوظ منهما
        assertEquals(setOf(10L, 2L, 11L, 4L), after.map { it.id }.toSet())
        // الجديد من غير صاحب الحساب
        assertEquals(1, read.fresh(before, "octo"))
        assertEquals(2, read.fresh(before, null))
        assertEquals(GitHubErrorKind.FORBIDDEN, (read.problem as GitHubException).kind)
    }

    @Test
    fun marksForTheViewer() {
        val mine = comment("m", LineRange(3, 4)).copy(more = listOf(Part(8, 9, "x")), sentence = "جملة", type = CommentType.QUESTION)
        val sentMine = comment("s", LineRange(1, 1)).copy(sent = Sent(CommentTarget.REVIEW, "u", 1, 7, 50))
        val reply = comment("r", LineRange(6, 6)).copy(replyTo = ReplyTo(60))
        val remote = listOf(
            RemoteComment(50, CommentTarget.REVIEW, "docs/guide.md", Anchor("c", 1, 1), author = "octo", body = "b", createdAt = 1, url = "u"),
            RemoteComment(60, CommentTarget.REVIEW, "docs/guide.md", Anchor("c", 6, 6), author = "ana", body = "b", createdAt = 2, url = "u"),
        )
        // ما أُرسل ثم قُرئ من GitHub يُعرض في نقاشه وحده
        val own = CommentMarks.own(listOf(mine, sentMine, reply), remote, "r1", "docs/guide.md")
        assertEquals(listOf("m", "r"), own.map { it.id })
        val parts = CommentMarks.parts(own)
        assertEquals(listOf("m#0"), parts.map { it.id })
        assertEquals(8, parts.single().line)
        assertNull(parts.single().sentence)

        val threads = RemoteThread.of(remote)
        val marks = CommentMarks.viewerList(
            threads.map { RemoteMark(it, it.root.anchor.range, it.root.anchor) },
            listOf(CommentMark(mine, mine.range), CommentMark(parts.single(), parts.single().range), CommentMark(reply, reply.range)),
            SentIndex(listOf(sentMine)),
        )
        // نقاش بدأه المستخدم من التطبيق بلون نوعه، ونقاش غيره بنفسجي؛ والردّ داخل نقاشه لا علامة له
        assertEquals(
            listOf(ViewerMark("r50", 1, 1, "note"), ViewerMark("r60", 6, 6, "remote"), ViewerMark("m", 3, 4, "question"), ViewerMark("m#0", 8, 9, "question")),
            marks,
        )
    }
}
