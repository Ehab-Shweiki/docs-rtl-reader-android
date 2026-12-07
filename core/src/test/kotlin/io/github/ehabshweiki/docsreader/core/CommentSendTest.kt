package io.github.ehabshweiki.docsreader.core

import org.eclipse.jgit.api.Git
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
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
import java.util.UUID

/** إرسال التعليق إلى GitHub: أي شكل يأخذه، وما يُرسَل فيه، وكيف يُفهم الرفض. أمام الخادم الوهمي ومستودع git حقيقي. */
class CommentSendTest {
    private lateinit var tmp: File
    private lateinit var fake: FakeGitHub
    private lateinit var work: File
    private lateinit var git: Git

    // رمز وهمي يُبنى عند التشغيل: لا رمز في المستودع أبداً
    private val token = "ghp_" + UUID.randomUUID().toString().replace("-", "")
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
        tmp = Files.createTempDirectory("send-test").toFile()
        work = File(tmp, "team/handbook.git")
        git = Git.init().setDirectory(work).setInitialBranch("main").call()
        base = commit("docs/guide.md", guide())
        git.checkout().setCreateBranch(true).setName("feature").call()
        // يغيّر السطرين 3 و4: المقطع يشمل السطور 1-7
        changed = commit("docs/guide.md", guide(3 to "سطر ثالث جديد", 4 to "سطر رابع جديد"))
        head = commit("docs/notes.md", "ملاحظات\n")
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

    private fun sender() = CommentSender(GitHubApi(token, fake.endpoints()), remote)

    private fun comment(
        commit: String,
        range: LineRange,
        branch: String? = null,
        type: CommentType = CommentType.QUESTION,
        body: String = "هل هذا صحيح؟",
        suggestion: String? = null,
        asIssue: Boolean = false,
    ) = Comment(
        id = "c1", repoId = "r1", path = "docs/guide.md", commit = commit, line = range.line, lineEnd = range.lineEnd,
        type = type, body = body, quote = (range.line..range.lineEnd).joinToString("\n") { "سطر $it" },
        suggestion = suggestion, createdAt = 1, branch = branch, asIssue = asIssue,
    )

    private fun failure(block: () -> Unit): GitHubException = try {
        block()
        fail("expected a GitHubException")
        throw AssertionError()
    } catch (e: GitHubException) {
        e
    }

    @Test
    fun positionsInAPatch() {
        val patch = """
            @@ -1,4 +1,5 @@
             one
            -two
            +two!
            +two and a half
             three
             four
            \ No newline at end of file
            @@ -10,3 +11,3 @@
             ten
            -eleven
            +ELEVEN
             twelve
        """.trimIndent()
        assertEquals(Patch.Place(1, 1), Patch.place(patch, 1))
        assertEquals("the removed line has a position but no new line number", Patch.Place(3, 1), Patch.place(patch, 2))
        assertEquals(Patch.Place(4, 1), Patch.place(patch, 3))
        assertEquals(Patch.Place(6, 1), Patch.place(patch, 5))
        // سطر @@ الثاني وسطر «No newline» يُعدّان في المواضع
        assertEquals(Patch.Place(9, 2), Patch.place(patch, 11))
        assertEquals(Patch.Place(11, 2), Patch.place(patch, 12))
        assertNull("between the hunks", Patch.place(patch, 8))
        assertNull(Patch.place(patch, 14))

        assertTrue(Patch.contains(patch, LineRange(2, 5)))
        assertFalse("a range may not span two hunks", Patch.contains(patch, LineRange(5, 11)))
        assertFalse(Patch.contains(patch, LineRange(5, 6)))
        assertNull(Patch.place("", 1))
    }

    @Test
    fun textOfEachForm() {
        val c = comment(head, LineRange(3, 4), type = CommentType.SUGGESTION, body = "أوضح هكذا", suggestion = "سطر واحد بدل اثنين\n")
        assertEquals("**suggestion:** أوضح هكذا\n\n```suggestion\nسطر واحد بدل اثنين\n```", CommentText.review(c))
        assertEquals("**suggestion:** أوضح هكذا\n\n```diff\n- سطر 3\n- سطر 4\n+ سطر واحد بدل اثنين\n```", CommentText.commit(c))

        // نص فيه سياج شيفرة: السياج الخارجي أطول منه
        val code = c.copy(suggestion = "```sh\nls\n```")
        assertTrue(CommentText.review(code).endsWith("````suggestion\n```sh\nls\n```\n````"))

        // اقتراح بلا شرح
        assertEquals("**suggestion:**\n\n```suggestion\nجديد\n```", CommentText.review(c.copy(body = "", suggestion = "جديد")))

        val q = comment(head, LineRange(18, 18), body = "\n  هل هذا صحيح؟  \nتفصيل أطول")
        val link = CommentText.permalink(remote, q)
        assertEquals("https://github.com/team/handbook/blob/$head/docs/guide.md?plain=1#L18", link)
        assertEquals("هل هذا صحيح؟", CommentText.issueTitle(q))
        assertEquals(
            "**question:** هل هذا صحيح؟  \nتفصيل أطول\n\n[docs/guide.md, line 18]($link):\n\n```\nسطر 18\n```",
            CommentText.issueBody(q, link),
        )
        assertEquals(80, CommentText.issueTitle(q.copy(body = "كلمة ".repeat(40))).length)
        assertEquals("suggestion: docs/guide.md", CommentText.issueTitle(c.copy(body = "")))

        // مسار عربي فيه مسافة، وملف شيفرة (بلا plain=1)، وعدة سطور
        val other = q.copy(path = "دليل الفريق/main.kt", line = 3, lineEnd = 5)
        assertEquals(
            "https://github.com/team/handbook/blob/$head/%D8%AF%D9%84%D9%8A%D9%84%20%D8%A7%D9%84%D9%81%D8%B1%D9%8A%D9%82/main.kt#L3-L5",
            CommentText.permalink(remote, other),
        )
    }

    @Test
    fun reviewCommentOnThePullRequestOfTheBranch() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val c = comment(head, LineRange(3, 4), branch = "feature", type = CommentType.SUGGESTION, body = "أوضح", suggestion = "بديل")
        val sent = sender().send(c, now = 42)
        assertEquals(CommentTarget.REVIEW, sent.target)
        assertEquals(7, sent.number)
        assertEquals(42L, sent.at)
        assertTrue(sent.url, sent.url.contains("/team/handbook/pull/7#discussion_r"))

        val made = fake.created.single()
        assertEquals("review", made.kind)
        assertEquals(head, made.string("commit_id"))
        assertEquals("docs/guide.md", made.string("path"))
        assertEquals(3, made.int("start_line"))
        assertEquals(4, made.int("line"))
        assertEquals("RIGHT", made.string("side"))
        assertEquals("RIGHT", made.string("start_side"))
        assertEquals(CommentText.review(c), made.string("body"))

        // سطر واحد: بلا start_line. وسطر من سياق المقطع (لم يتغيّر هو نفسه) مقبول
        fake.created.clear()
        assertEquals(CommentTarget.REVIEW, sender().send(comment(head, LineRange(6, 6), branch = "feature")).target)
        assertNull(fake.created.single().int("start_line"))
        assertEquals(6, fake.created.single().int("line"))

        // تعليق كُتب على commit أقدم من الفرع نفسه: يُرسَل بسطوره هو
        fake.created.clear()
        assertEquals(CommentTarget.REVIEW, sender().send(comment(changed, LineRange(3, 3), branch = "feature")).target)
        assertEquals(changed, fake.created.single().string("commit_id"))
    }

    @Test
    fun linesOutsideThePullRequestBecomeAnIssue() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val c = comment(head, LineRange(18, 19), branch = "feature")
        val sent = sender().send(c)
        assertEquals(CommentTarget.ISSUE, sent.target)
        assertEquals(1, sent.number)
        assertTrue(sent.url.endsWith("/team/handbook/issues/1"))
        val made = fake.created.single()
        assertEquals("issue", made.kind)
        assertEquals("هل هذا صحيح؟", made.string("title"))
        assertEquals(CommentText.issueBody(c, CommentText.permalink(remote, c)), made.string("body"))
        assertTrue(made.string("body")!!.contains("/blob/$head/docs/guide.md?plain=1#L18-L19"))
    }

    @Test
    fun aBranchWithoutPullRequestBecomesAnIssue() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        assertEquals(CommentTarget.ISSUE, sender().send(comment(base, LineRange(3, 3), branch = "main")).target)
        assertEquals("only the branch's pull request is asked for", "head=team%3Amain", fake.requests.first().query?.substringAfterLast('&'))
    }

    @Test
    fun commentOnWhatACommitChanged() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val c = comment(changed, LineRange(3, 4), type = CommentType.ERROR, body = "الرقم خاطئ")
        val sent = sender().send(c)
        assertEquals(CommentTarget.COMMIT, sent.target)
        assertNull(sent.number)
        assertTrue(sent.url, sent.url.contains("/team/handbook/commit/$changed#commitcomment-"))
        val made = fake.created.single()
        assertEquals("commit", made.kind)
        assertEquals("docs/guide.md", made.string("path"))
        // المقطع: سطران من السياق، ثم محذوفان، ثم المضافان: آخر السطرين موضعه 6
        assertEquals(6, made.int("position"))
        assertEquals("**error:** الرقم خاطئ", made.string("body"))

        // سطور لم يغيّرها ذلك الـ commit، أو ملف لم يمسّه: Issue
        fake.created.clear()
        assertEquals(CommentTarget.ISSUE, sender().send(comment(changed, LineRange(18, 18))).target)
        assertEquals(CommentTarget.ISSUE, sender().send(comment(head, LineRange(3, 4))).target)
        assertEquals(listOf("issue", "issue"), fake.created.map { it.kind })
    }

    @Test
    fun theUserCanAskForAnIssue() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        assertEquals(CommentTarget.ISSUE, sender().send(comment(head, LineRange(3, 4), branch = "feature", asIssue = true)).target)
        assertEquals("nothing else is asked", listOf("POST /api/repos/team/handbook/issues"), fake.requests.map { "${it.method} ${it.path}" })
    }

    @Test
    fun refusalsSayWhatIsMissing() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val onBranch = comment(head, LineRange(3, 4), branch = "feature")

        // رمز دقيق بلا صلاحية Pull requests: الرفض يسمّي الصلاحية، ولا يتحوّل التعليق إلى Issue من نفسه
        fake.missing[token] = setOf("pull_requests")
        val e = failure { sender().send(onBranch) }
        assertEquals(GitHubErrorKind.FORBIDDEN, e.kind)
        assertEquals("pull_requests=read", e.requiredPermission)
        assertTrue(fake.created.isEmpty())
        // وبطلب المستخدم يُرسَل Issue
        assertEquals(CommentTarget.ISSUE, sender().send(onBranch.copy(asIssue = true)).target)

        fake.missing[token] = setOf("issues")
        assertEquals("issues=write", failure { sender().send(onBranch.copy(asIssue = true)) }.requiredPermission)
        fake.missing.clear()

        // الـ Issues مطفأة في المستودع
        fake.issuesDisabled += "team/handbook"
        val off = failure { sender().send(onBranch.copy(asIssue = true)) }
        assertEquals(410, off.status)
        assertEquals(GitHubErrorKind.NOT_FOUND, off.kind)
        fake.issuesDisabled.clear()

        // مستودع لم يُمنح للرمز
        fake.denied[token] = setOf("team/handbook")
        assertEquals(GitHubErrorKind.NOT_FOUND, failure { sender().send(onBranch) }.kind)
        fake.denied.clear()

        // رمز منتهٍ
        fake.users.clear()
        assertEquals(GitHubErrorKind.UNAUTHORIZED, failure { sender().send(onBranch) }.kind)
    }

    @Test
    fun sendStateIsKeptWithTheComment() {
        val store = CommentStore(File(tmp, "comments.json"))
        val sent = Sent(CommentTarget.REVIEW, "https://github.com/team/handbook/pull/7#discussion_r1", 5, 7, 1001)
        val failed = SendFailure(GitHubErrorKind.FORBIDDEN, "Resource not accessible", 403, "issues=write")
        val list = listOf(
            comment(head, LineRange(3, 4), branch = "feature").copy(sent = sent),
            comment(head, LineRange(5, 5)).copy(id = "c2", queued = true, asIssue = true, failure = failed),
        )
        store.save(list)
        assertEquals(list, store.load())
        assertTrue(store.load()[0].isSent)

        // ملف كتبته نسخة سابقة، بلا حقول الإرسال
        File(tmp, "comments.json").writeText(
            """[{"id":"old","repoId":"r","path":"a.md","commit":"abc","line":1,"lineEnd":1,"type":"NOTE","body":"x","quote":"q","createdAt":1}]""",
        )
        val old = store.load().single()
        assertNull(old.branch)
        assertFalse(old.queued)
        assertNull(old.sent)
    }

    @Test
    fun aGroupOfReviewCommentsGoesAsOneReview() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val a = comment(changed, LineRange(3, 3), branch = "feature", body = "الأول").copy(id = "a")
        val b = comment(changed, LineRange(4, 4), branch = "feature", body = "الثاني").copy(id = "b")
        val c = comment(changed, LineRange(3, 4), branch = "feature", body = "الثالث").copy(id = "c")
        val sent = sender().sendReviewGroup(listOf(a, b, c), now = 5)!!

        // طلب واحد: مراجعة واحدة بثلاثة تعليقات، لا ثلاثة تعليقات منفصلة
        assertEquals(listOf("review-group"), fake.created.map { it.kind })
        val comments = fake.created.single().body["comments"] as JsonArray
        assertEquals(3, comments.size)
        assertEquals(listOf("**question:** الأول", "**question:** الثاني", "**question:** الثالث"), comments.map { (it as JsonObject)["body"]!!.jsonPrimitive.content })
        assertEquals("COMMENT", fake.created.single().string("event"))
        assertEquals(changed, fake.created.single().string("commit_id"))

        // لكل تعليق محلي معرّف تعليقه ورابطه على GitHub، فلا يتكرر حين يُقرأ منه
        assertEquals(setOf("a", "b", "c"), sent.keys)
        assertTrue(sent.values.all { it.target == CommentTarget.REVIEW && it.number == 7 && it.remoteId != null && it.url.contains("discussion_r") })
        assertEquals(3, sent.values.map { it.remoteId }.toSet().size)
        val read = CommentFetcher(GitHubApi(token, fake.endpoints()), remote).review("feature")
        assertEquals(sent.values.map { it.remoteId }.toSet(), read.map { it.id }.toSet())
    }

    @Test
    fun aGroupWithALineOutsideTheDiffIsRefusedWhole() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val good = comment(changed, LineRange(3, 3), branch = "feature").copy(id = "a")
        val outside = comment(changed, LineRange(15, 15), branch = "feature").copy(id = "b")
        // GitHub يرفض المراجعة كلها: لا يُنشأ شيء، والمستدعي يرسل كل تعليق وحده فيأخذ شكله
        assertNull(sender().sendReviewGroup(listOf(good, outside)))
        assertTrue(fake.created.isEmpty())
        // ما لا يصلح للمجموعة (ردّ، Issue، تعليق على commit، تعليق واحد، فرع بلا Pull Request) يُرفض قبل أي طلب
        assertNull(sender().sendReviewGroup(listOf(good)))
        assertNull(sender().sendReviewGroup(listOf(good, comment(changed, LineRange(4, 4), branch = "feature", asIssue = true))))
        assertNull(sender().sendReviewGroup(listOf(good, comment(changed, LineRange(4, 4), branch = null))))
        assertNull(sender().sendReviewGroup(listOf(comment(changed, LineRange(3, 3), branch = "main"), comment(changed, LineRange(4, 4), branch = "main"))))
        assertTrue(fake.created.isEmpty())
    }

    @Test
    fun severalElementsAndASentenceInOneComment() {
        val c = comment(changed, LineRange(3, 3), branch = "feature", body = "هذان متناقضان").copy(
            quote = "سطر 3",
            more = listOf(Part(4, 4, "سطر 4"), Part(10, 12, "سطر 10\nسطر 11\nسطر 12")),
            sentence = "جملة محددة",
        )
        val review = CommentText.review(c, remote)
        assertEquals(
            "**question:** هذان متناقضان\n\n> جملة محددة\n\nAlso on:\n" +
                "- https://github.com/team/handbook/blob/$changed/docs/guide.md?plain=1#L4\n" +
                "- https://github.com/team/handbook/blob/$changed/docs/guide.md?plain=1#L10-L12",
            review,
        )
        // بلا مستودع (لا رابط ممكن) تبقى الجملة وحدها
        assertEquals("**question:** هذان متناقضان\n\n> جملة محددة", CommentText.review(c))
        val issue = CommentText.issueBody(c, "https://x/p1", remote)
        assertTrue(issue.startsWith("**question:** هذان متناقضان\n\n> جملة محددة\n\n[docs/guide.md, line 3](https://x/p1):"))
        assertTrue(issue.contains("[docs/guide.md, lines 10-12]("))
        assertTrue(issue.contains("```\nسطر 10\nسطر 11\nسطر 12\n```"))
        // تعليق بلا عناصر إضافية ولا جملة يبقى كما كان
        assertEquals("**question:** هل هذا صحيح؟", CommentText.review(comment(changed, LineRange(3, 3))))
    }
}
