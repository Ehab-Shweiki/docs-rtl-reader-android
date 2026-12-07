package io.github.ehabshweiki.docsreader.core

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.eclipse.jgit.api.Git
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.UUID

/** قراءة التعليقات الموجودة على GitHub، أين تُرسم، والردّ عليها. أمام الخادم الوهمي ومستودع git حقيقي. */
class RemoteCommentsTest {
    private lateinit var tmp: File
    private lateinit var fake: FakeGitHub
    private lateinit var work: File
    private lateinit var git: Git

    // رمزان وهميان يُبنيان عند التشغيل: المستخدم، وزميل يعلّق «على GitHub»
    private val token = "ghp_" + UUID.randomUUID().toString().replace("-", "")
    private val other = "ghp_" + UUID.randomUUID().toString().replace("-", "")
    private val remote = RemoteIdentity("github.com", "team", "handbook")

    private lateinit var base: String
    private lateinit var changed: String
    private lateinit var head: String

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
        tmp = Files.createTempDirectory("remote-test").toFile()
        work = File(tmp, "team/handbook.git")
        git = Git.init().setDirectory(work).setInitialBranch("main").call()
        base = commit("docs/guide.md", guide())
        git.checkout().setCreateBranch(true).setName("feature").call()
        // يغيّر السطرين 3 و4: المقطع يشمل السطور 1-7
        changed = commit("docs/guide.md", guide(3 to "سطر ثالث جديد", 4 to "سطر رابع جديد"))
        head = commit("docs/notes.md", "ملاحظات\n")
        fake = FakeGitHub(tmp)
        fake.users[token] = FakeGitHub.User("octo")
        fake.users[other] = FakeGitHub.User("reviewer")
        fake.pulls += FakeGitHub.Pull("team/handbook", 7, "feature", "main")
    }

    @After
    fun tearDown() {
        fake.close()
        git.close()
        tmp.deleteRecursively()
    }

    private fun api(t: String = token) = GitHubApi(t, fake.endpoints())
    private fun fetcher() = CommentFetcher(api(), remote)

    /** نص ملف في commit، كما يقرؤه التطبيق من المستودع المحلي. */
    private fun read(path: String): (String) -> String? = { sha ->
        val out = ProcessBuilder("git", "-C", work.absolutePath, "show", "$sha:$path").redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val text = out.inputStream.readBytes().toString(Charsets.UTF_8)
        if (out.waitFor() == 0) text else null
    }

    private fun mine(range: LineRange, commit: String = head, branch: String? = "feature", body: String = "هل هذا صحيح؟") = Comment(
        id = "c1", repoId = "r1", path = "docs/guide.md", commit = commit, line = range.line, lineEnd = range.lineEnd,
        type = CommentType.QUESTION, body = body, quote = "", createdAt = 1, branch = branch,
    )

    @Test
    fun lineOfAPositionInAPatch() {
        val patch = """
            @@ -1,4 +1,5 @@
             one
            -two
            +two!
            +two and a half
             three
            @@ -10,3 +11,3 @@
             ten
            -eleven
            +ELEVEN
        """.trimIndent()
        assertEquals(1, Patch.lineAt(patch, 1))
        assertNull("a removed line has no line in the new version", Patch.lineAt(patch, 2))
        assertEquals(2, Patch.lineAt(patch, 3))
        assertEquals(4, Patch.lineAt(patch, 5))
        assertNull("the second @@ line", Patch.lineAt(patch, 6))
        assertEquals(11, Patch.lineAt(patch, 7))
        assertEquals(12, Patch.lineAt(patch, 9))
        assertNull(Patch.lineAt(patch, 10))
        assertNull(Patch.lineAt(patch, 0))
        // كل سطر جديد يعود إلى موضعه
        for (line in listOf(1, 2, 3, 4, 11, 12)) assertEquals(line, Patch.lineAt(patch, Patch.place(patch, line)!!.position))
    }

    @Test
    fun typeIsReadFromThePrefix() {
        assertEquals(CommentType.QUESTION to "لماذا؟", CommentText.parse("**question:** لماذا؟"))
        assertEquals(CommentType.SUGGESTION to "```suggestion\nx\n```", CommentText.parse("**Suggestion:**\n\n```suggestion\nx\n```"))
        assertEquals(null to "تعليق عادي", CommentText.parse("تعليق عادي"))
        assertEquals(null to "**bold** text", CommentText.parse("**bold** text"))
    }

    @Test
    fun reviewCommentsOfTheBranchWithTheirReplies() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        assertTrue("a pull request without comments", fetcher().review("feature").isEmpty())

        // الزميل يعلّق على سطرين من الـ Pull Request، والمستخدم يعلّق على سطر آخر
        val theirs = api(other).createReviewComment(remote, 7, head, "docs/guide.md", LineRange(3, 4), "**question:** لماذا تغيّر هذا؟")
        val ours = CommentSender(api(), remote).send(mine(LineRange(6, 6)))
        api(other).replyToReviewComment(remote, 7, ours.remoteId!!, "نعم صحيح")

        val list = fetcher().review("feature")
        assertEquals(3, list.size)
        val first = list.first { it.id == theirs.id }
        assertEquals(CommentTarget.REVIEW, first.target)
        assertEquals("docs/guide.md", first.path)
        assertEquals(Anchor(head, 3, 4), first.anchor)
        assertNull("the same place now as when written", first.current)
        assertEquals("reviewer", first.author)
        assertEquals("**question:** لماذا تغيّر هذا؟", first.body)
        assertEquals(7, first.pull)
        assertEquals(theirs.url, first.url)
        assertTrue("the time is read", first.createdAt > 1_700_000_000_000)

        val threads = RemoteThread.of(list)
        assertEquals(2, threads.size)
        val discussion = threads.first { it.id == ours.remoteId }
        assertEquals(listOf("octo", "reviewer"), discussion.comments.map { it.author })
        assertEquals("the reply sits where its thread sits", Anchor(head, 6, 6), discussion.comments[1].anchor)
        assertEquals(ours.remoteId, discussion.comments[1].replyTo)

        // فرع بلا Pull Request: لا شيء، ولا تُطلب تعليقات
        fake.requests.clear()
        assertTrue(fetcher().review("main").isEmpty())
        assertEquals(1, fake.requests.size)
    }

    @Test
    fun whatGitHubSendsBesidesLinesOfTheNewSide() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        fun seed(id: Long, block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) {
            fake.reviewComments += buildJsonObject {
                put("_repo", "team/handbook")
                put("_pull", "7")
                put("id", id)
                put("path", "docs/guide.md")
                put("body", "نص $id")
                putJsonObject("user") { put("login", "reviewer") }
                put("created_at", "2026-12-06T10:00:0${id}Z")
                put("html_url", "https://github.com/team/handbook/pull/7#discussion_r$id")
                block()
            }
        }
        // صار قديماً عند GitHub: line فارغ، ويبقى الموضع الأصلي
        seed(1) { put("side", "RIGHT"); put("commit_id", head); put("original_commit_id", changed); put("line", JsonNull); put("original_line", 3) }
        // تحرّك مع الفرع: موضع أصلي وموضع حالي مختلفان
        seed(2) { put("side", "RIGHT"); put("commit_id", head); put("original_commit_id", "0".repeat(40)); put("line", 4); put("original_line", 9); put("start_line", 3); put("original_start_line", 8) }
        // على سطر محذوف (الجهة القديمة)، وعلى الملف كله: لا سطر لهما في النسخة المعروضة
        seed(3) { put("side", "LEFT"); put("commit_id", head); put("original_commit_id", head); put("line", 3); put("original_line", 3) }
        seed(4) { put("side", "RIGHT"); put("subject_type", "file"); put("commit_id", head); put("original_commit_id", head); put("line", JsonNull); put("original_line", JsonNull) }
        // ردّ على تعليق لا يُعرض
        seed(5) { put("in_reply_to_id", 3); put("side", "LEFT"); put("commit_id", head); put("original_commit_id", head); put("line", 3); put("original_line", 3) }

        val list = fetcher().review("feature")
        assertEquals(listOf(1L, 2L), list.map { it.id })
        assertEquals(Anchor(changed, 3, 3), list[0].anchor)
        assertNull(list[0].current)
        assertEquals(Anchor("0".repeat(40), 8, 9), list[1].anchor)
        assertEquals(Anchor(head, 3, 4), list[1].current)
        assertEquals(1796551201000L, list[0].createdAt)

        // الأول يُتبَّع من نسخته الأصلية، والثاني (نسخته الأصلية ليست على الجهاز) من موضعه الحالي
        val marks = RemotePlacement.place(RemoteThread.of(list), head, read("docs/guide.md"))
        assertEquals(listOf(LineRange(3, 3), LineRange(3, 4)), marks.map { it.range })
        assertEquals(listOf(list[0].anchor, list[1].current), marks.map { it.anchor })
        // على نسخة أقدم تغيّرت سطورها: لا يُرسم شيء
        assertTrue(RemotePlacement.place(RemoteThread.of(list), base, read("docs/guide.md")).isEmpty())
    }

    @Test
    fun manyCommentsComeInPages() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        repeat(120) { i ->
            fake.reviewComments += buildJsonObject {
                put("_repo", "team/handbook"); put("_pull", "7"); put("id", 5000 + i); put("path", "docs/guide.md"); put("side", "RIGHT")
                put("commit_id", head); put("original_commit_id", head); put("line", 3); put("original_line", 3); put("body", "c$i")
                putJsonObject("user") { put("login", "reviewer") }
                put("created_at", "2026-12-06T10:00:00Z"); put("html_url", "u")
            }
        }
        assertEquals(120, fetcher().review("feature").size)
        assertEquals(listOf("page=1", "page=2"), fake.requests.filter { it.path.endsWith("/pulls/7/comments") }.map { it.query!!.substringAfterLast('&') })
    }

    @Test
    fun commentsOnACommitAreTurnedIntoLines() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        assertTrue(fetcher().commit(changed).isEmpty())
        assertEquals("no patch is asked for when there is nothing to place", 1, fake.requests.size)

        // المقطع: سطران من السياق (1 و2)، محذوفان (3 و4)، مضافان (5 و6)
        val onLine = api(other).createCommitComment(remote, changed, "docs/guide.md", 6, "السطر الرابع غير واضح")
        api(other).createCommitComment(remote, changed, "docs/guide.md", 3, "على سطر محذوف")
        fake.commitComments += buildJsonObject {
            put("_repo", "team/handbook"); put("id", 77); put("commit_id", changed); put("body", "على الـ commit كله")
            put("path", JsonNull); put("position", JsonNull); put("line", JsonNull)
            putJsonObject("user") { put("login", "reviewer") }
            put("created_at", "2026-12-06T10:00:00Z"); put("html_url", "u")
        }

        val list = fetcher().commit(changed)
        // الذي على سطر محذوف لا يُعرض؛ والذي على الـ commit كله يُحفظ بمسار فارغ
        assertEquals("", list.single { it.id == 77L }.path)
        val only = list.single { it.path.isNotEmpty() }
        assertEquals(onLine.id, only.id)
        assertEquals(CommentTarget.COMMIT, only.target)
        assertEquals(Anchor(changed, 4, 4), only.anchor)
        assertEquals("reviewer", only.author)
        assertNull(only.pull)
        assertEquals(onLine.url, only.url)

        // يُرسم على آخر نسخة من الفرع أيضاً: السطر لم يتغيّر بعده
        val mark = RemotePlacement.place(RemoteThread.of(list.filter { it.path.isNotEmpty() }), head, read("docs/guide.md")).single()
        assertEquals(LineRange(4, 4), mark.range)
        assertTrue("another commit has no comments", fetcher().commit(head).isEmpty())
    }

    @Test
    fun commentsOnAnyCommitOfTheRepositoryAreRead() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        // لا تعليق: لا يُطلب شيء من الـ diff
        assertTrue(fetcher().commits().isEmpty())

        // تعليقات كتبها غيري على commit لم أعلّق عليه أنا، وعلى commit آخر، وعلى الـ commit كله
        val onChanged = api(other).createCommitComment(remote, changed, "docs/guide.md", 6, "السطر الرابع غير واضح")
        val onHead = api(other).createCommitComment(remote, head, "docs/notes.md", 1, "ملاحظة على الملف الجديد")
        fake.commitComments += buildJsonObject {
            put("_repo", "team/handbook"); put("id", 77); put("commit_id", head); put("body", "أحسنتم")
            put("path", JsonNull); put("position", JsonNull); put("line", JsonNull)
            putJsonObject("user") { put("login", "reviewer") }
            put("created_at", "2026-12-06T10:00:00Z"); put("html_url", "https://github.example/c77")
        }

        val byId = fetcher().commits().associateBy { it.id }
        assertEquals(setOf(onChanged.id, onHead.id, 77L), byId.keys)
        assertEquals(Anchor(changed, 4, 4), byId[onChanged.id]!!.anchor)
        assertEquals(Anchor(head, 1, 1), byId[onHead.id]!!.anchor)
        assertEquals("docs/notes.md", byId[onHead.id]!!.path)
        // ما على الـ commit كله بلا ملف: مسار فارغ، ورابط يُفتح على GitHub
        assertEquals("", byId[77L]!!.path)
        assertEquals("https://github.example/c77", byId[77L]!!.url)
        assertTrue(byId.values.all { it.target == CommentTarget.COMMIT })
    }

    @Test
    fun theReviewReadSaysWhichPullRequestWasRead() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val empty = fetcher().readReview("feature")
        assertEquals(7, empty.pull)
        assertTrue(empty.comments.isEmpty())
        // فرع بلا Pull Request مفتوح: يُعرف ذلك ولا يُظن أنه بلا تعليقات
        val none = fetcher().readReview("main")
        assertNull(none.pull)
        assertTrue(none.comments.isEmpty())
    }

    @Test
    fun replyGoesToTheThread() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val theirs = api(other).createReviewComment(remote, 7, head, "docs/guide.md", LineRange(3, 4), "لماذا تغيّر هذا؟")
        val root = fetcher().review("feature").single()
        fake.created.clear()
        fake.requests.clear()

        // ردّ في نقاش المراجعة: نصه كما هو، بلا بادئة نوع، ولا يُسأل عن Pull Request من جديد
        val reply = mine(LineRange(root.anchor.line, root.anchor.lineEnd), commit = root.anchor.commit, branch = null, body = "  لتوضيح الخطوة  ")
            .copy(type = CommentType.NOTE, replyTo = ReplyTo(root.thread, root.pull, root.author))
        val sent = CommentSender(api(), remote).send(reply, now = 9)
        assertEquals(CommentTarget.REVIEW, sent.target)
        assertEquals(7, sent.number)
        assertEquals("لتوضيح الخطوة", fake.created.single().string("body"))
        assertEquals(listOf("POST /api/repos/team/handbook/pulls/7/comments/${theirs.id}/replies"), fake.requests.map { "${it.method} ${it.path}" })

        val thread = RemoteThread.of(fetcher().review("feature")).single()
        assertEquals(listOf("reviewer", "octo"), thread.comments.map { it.author })
        assertEquals(sent.remoteId, thread.comments[1].id)

        // نقاش حُذف من GitHub: رفض يُعرض، ولا يتحوّل الردّ إلى Issue
        fake.created.clear()
        val gone = reply.copy(replyTo = ReplyTo(424242, 7, "reviewer"))
        try {
            CommentSender(api(), remote).send(gone)
            fail("expected a refusal")
        } catch (e: GitHubException) {
            assertEquals(GitHubErrorKind.NOT_FOUND, e.kind)
        }
        assertTrue(fake.created.isEmpty())

        // تعليقات الـ commit بلا نقاشات: الردّ تعليق جديد على السطر نفسه
        api(other).createCommitComment(remote, changed, "docs/guide.md", 6, "غير واضح")
        val onCommit = fetcher().commit(changed).single()
        fake.created.clear()
        val answer = mine(onCommit.anchor.range, commit = changed, branch = null, body = "سأوضحه")
            .copy(type = CommentType.NOTE, replyTo = ReplyTo(onCommit.thread, null, onCommit.author))
        val posted = CommentSender(api(), remote).send(answer)
        assertEquals(CommentTarget.COMMIT, posted.target)
        assertEquals(6, fake.created.single().int("position"))
        assertEquals("سأوضحه", fake.created.single().string("body"))
        // وعند القراءة يُجمع ما على السطر نفسه نقاشاً واحداً، والردّ التالي يذهب إلى أوله
        val both = fetcher().commit(changed)
        assertEquals(listOf("reviewer", "octo"), both.map { it.author })
        assertEquals(listOf(null, onCommit.id), both.map { it.replyTo })
        assertEquals(onCommit.id, RemoteThread.of(both).single().id)
        // تعليق على سطر آخر من الـ commit نفسه نقاش مستقل
        api(other).createCommitComment(remote, changed, "docs/guide.md", 5, "وهذا السطر أيضاً")
        assertEquals(2, RemoteThread.of(fetcher().commit(changed)).size)
    }

    @Test
    fun readingNeedsThePermission() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        fake.missing[token] = setOf("pull_requests")
        try {
            fetcher().review("feature")
            fail("expected a refusal")
        } catch (e: GitHubException) {
            assertEquals(GitHubErrorKind.FORBIDDEN, e.kind)
            assertEquals("pull_requests=read", e.requiredPermission)
        }
    }

    @Test
    fun commentsFromGitHubAreKeptForOfflineReading() {
        val store = RemoteCommentStore(File(tmp, "remote-comments.json"))
        assertTrue(store.load().isEmpty())
        val c = RemoteComment(
            id = 12, target = CommentTarget.REVIEW, path = "docs/guide.md", anchor = Anchor("a".repeat(40), 3, 4), current = Anchor("b".repeat(40), 5, 6),
            author = "reviewer", body = "نص", createdAt = 5, url = "https://github.com/team/handbook/pull/7#discussion_r12", pull = 7,
        )
        val all = mapOf("r1" to listOf(c, c.copy(id = 13, replyTo = 12, current = null)), "r2" to emptyList())
        store.save(all)
        assertEquals(all, store.load())

        // ملف تالف: يُقرأ فارغاً، فالتعليقات تعود من GitHub عند التحديث التالي
        File(tmp, "remote-comments.json").writeText("{ not json")
        assertTrue(store.load().isEmpty())

        // ردّ المستخدم يُحفظ مع ما يدل على نقاشه
        val mineStore = CommentStore(File(tmp, "comments.json"))
        val reply = mine(LineRange(3, 4)).copy(replyTo = ReplyTo(12, 7, "reviewer"))
        mineStore.save(listOf(reply))
        assertEquals(reply, mineStore.load().single())
    }
}
