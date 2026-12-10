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
 * قراءة الـ Issues التي ربطت سطراً في ملف، وتعليقات المحادثة العامة لـ Pull Request، والردّ عليها.
 * أمام الخادم الوهمي ومستودع git حقيقي.
 */
class IssueCommentsTest {
    private lateinit var tmp: File
    private lateinit var fake: FakeGitHub
    private lateinit var work: File
    private lateinit var git: Git

    private val token = "ghp_" + UUID.randomUUID().toString().replace("-", "")
    private val other = "ghp_" + UUID.randomUUID().toString().replace("-", "")
    private val remote = RemoteIdentity("github.com", "team", "handbook")
    private val repo = "team/handbook"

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
        tmp = Files.createTempDirectory("issue-test").toFile()
        work = File(tmp, "team/handbook.git")
        git = Git.init().setDirectory(work).setInitialBranch("main").call()
        commit("docs/guide.md", guide())
        git.checkout().setCreateBranch(true).setName("feature").call()
        changed = commit("docs/guide.md", guide(3 to "سطر ثالث جديد", 4 to "سطر رابع جديد"))
        // يُضاف سطران في أول الملف: ما كُتب على النسخة السابقة يُتبَّع إلى موضعه الجديد
        head = commit("docs/guide.md", "مقدمة\nمقدمة ثانية\n" + guide(3 to "سطر ثالث جديد", 4 to "سطر رابع جديد"))
        fake = FakeGitHub(tmp)
        fake.users[token] = FakeGitHub.User("octo")
        fake.users[other] = FakeGitHub.User("reviewer")
        fake.pulls += FakeGitHub.Pull(repo, 7, "feature", "main", body = "انظر https://github.com/team/handbook/blob/$head/docs/guide.md#L2")
    }

    @After
    fun tearDown() {
        fake.close()
        git.close()
        tmp.deleteRecursively()
    }

    private fun api(t: String = token) = GitHubApi(t, fake.endpoints())
    private fun fetcher() = CommentFetcher(api(), remote)

    private fun link(sha: String, lines: String = "L5", path: String = "docs/guide.md", query: String = "?plain=1") =
        "https://github.com/team/handbook/blob/$sha/$path$query#$lines"

    private fun read(path: String): (String) -> String? = { sha ->
        val out = ProcessBuilder("git", "-C", work.absolutePath, "show", "$sha:$path").redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val text = out.inputStream.readBytes().toString(Charsets.UTF_8)
        if (out.waitFor() == 0) text else null
    }

    private fun mine(body: String = "هل هذا صحيح؟", replyTo: ReplyTo? = null) = Comment(
        id = "c1", repoId = "r1", path = "docs/guide.md", commit = head, line = 5, lineEnd = 6,
        type = CommentType.QUESTION, body = body, quote = "سطر 3\nسطر 4", createdAt = 1, branch = "feature", asIssue = true, replyTo = replyTo,
    )

    @Test
    fun anIssueThatLinksALineIsReadWithItsComments() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        // الأول أرسله التطبيق نفسه، والثاني كتبه زميل بيده برابط منسوخ من GitHub
        val sent = CommentSender(api(), remote).send(mine())
        assertEquals(CommentTarget.ISSUE, sent.target)
        val handmade = fake.addIssue(repo, 20, "فقرة ناقصة", "ينقصها مثال: ${link(changed, "L3-L4", query = "")}", login = "reviewer", at = "2026-01-05T00:00:00Z")
        fake.addIssueComment(repo, 20, "سأضيفه", login = "octo", at = "2026-01-06T00:00:00Z")
        fake.addIssueComment(repo, 20, "شكراً", login = "reviewer", at = "2026-01-07T00:00:00Z")

        val list = fetcher().issues()
        val ours = list.first { it.id == sent.remoteId }
        assertEquals("the issue's global id is the root id, so what the app sent is found again", sent.remoteId, ours.id)
        assertEquals(CommentTarget.ISSUE, ours.target)
        assertEquals(sent.number, ours.issue)
        assertEquals("هل هذا صحيح؟", ours.title)
        assertEquals("docs/guide.md", ours.path)
        assertEquals(Anchor(head, 5, 6), ours.anchor)
        assertEquals("octo", ours.author)
        assertEquals(sent.url, ours.url)
        assertNull(ours.replyTo)

        val theirs = list.first { it.id == handmade }
        assertEquals(Anchor(changed, 3, 4), theirs.anchor)
        assertEquals("فقرة ناقصة", theirs.title)
        assertEquals(20, theirs.issue)
        assertFalse(theirs.closed)

        // التعليقان ردّان في نقاش الـ Issue، في موضعه، بالأقدم أولاً
        val thread = RemoteThread.of(list).first { it.id == handmade }
        assertEquals(listOf("reviewer", "octo", "reviewer"), thread.comments.map { it.author })
        assertEquals(listOf(null, handmade, handmade), thread.comments.map { it.replyTo })
        assertTrue(thread.comments.all { it.anchor == theirs.anchor && it.path == "docs/guide.md" && it.issue == 20 })
        // تعليقات الـ Issue الذي بلا ردود لا تُطلب
        assertEquals(1, fake.requests.count { it.path.endsWith("/issues/20/comments") })
        assertEquals(0, fake.requests.count { it.path.endsWith("/issues/${sent.number}/comments") })
    }

    @Test
    fun anIssueIsPlacedWhereItsLinesAreOnTheShownVersion() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val id = fake.addIssue(repo, 20, "فقرة ناقصة", link(changed, "L3-L4", query = ""))
        val marks = RemotePlacement.place(RemoteThread.of(fetcher().issues()), head, read("docs/guide.md"))
        // كُتب على نسخة قبل إضافة سطرين في أول الملف: يُتبَّع إلى السطرين 5-6
        assertEquals(listOf(id), marks.map { it.thread.id })
        assertEquals(LineRange(5, 6), marks.single().range)
        assertEquals(Anchor(changed, 3, 4), marks.single().anchor)
    }

    @Test
    fun onlyIssuesThatLinkALineOfThisRepositoryAreRead() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        fake.addIssue(repo, 1, "بلا رابط", "الصياغة غامضة")
        fake.addIssue(repo, 2, "رابط بلا سطر", "انظر https://github.com/team/handbook/blob/main/docs/guide.md")
        fake.addIssue(repo, 3, "مستودع آخر", "انظر https://github.com/other/place/blob/$head/docs/guide.md#L5")
        fake.addIssue(repo, 4, "رابط إلى commit", "انظر https://github.com/team/handbook/commit/$head")
        val good = fake.addIssue(repo, 5, "رابط جيد", "انظر ${link(head, "L9")}")
        // الـ Pull Request يظهر في قائمة الـ Issues عند GitHub ونصه يحمل رابطاً: ليس Issue
        val list = fetcher().issues()
        assertEquals(listOf(good), list.map { it.id })
        assertEquals(5, list.single().issue)
    }

    @Test
    fun aClosedIssueIsMarkedAndItsRepliesToo() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val id = fake.addIssue(repo, 9, "أُغلق", link(head, "L2"), closed = true)
        fake.addIssueComment(repo, 9, "تم")
        val list = fetcher().issues()
        assertEquals(listOf(id, null), list.map { it.takeIf { c -> c.replyTo == null }?.id })
        assertTrue(list.all { it.closed })
    }

    @Test
    fun theConversationOfAPullRequestIsReadBesideItsReview() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        api(other).createReviewComment(remote, 7, head, "docs/guide.md", LineRange(5, 6), "تعليق على السطور")
        val plain = fake.addIssueComment(repo, 7, "أوافق على الدمج", login = "reviewer", at = "2026-01-03T00:00:00Z")
        val anchored = fake.addIssueComment(repo, 7, "انظر ${link(head, "L5-L6")} لأن الصياغة تغيّرت", login = "octo", at = "2026-01-04T00:00:00Z")

        val read = fetcher().readReview("feature")
        assertEquals(7, read.pull)
        assertEquals("the review comment on lines stays what it was", listOf(CommentTarget.REVIEW), read.comments.map { it.target })
        val conversation = read.conversation!!
        assertEquals(listOf(plain, anchored), conversation.map { it.id })
        assertTrue(conversation.all { it.target == CommentTarget.ISSUE && it.pull == 7 && it.issue == null && it.replyTo == null })

        // بلا رابط إلى سطر: يُعرض في القائمة ويُفتح على GitHub، لا في ملف
        val first = conversation[0]
        assertEquals("", first.path)
        assertEquals(0, first.anchor.line)
        assertEquals("reviewer", first.author)
        assertEquals("http://fake/$repo/pull/7#issuecomment-$plain", first.url)
        // برابط إلى سطر: يُرسم فيه
        val second = conversation[1]
        assertEquals("docs/guide.md", second.path)
        assertEquals(Anchor(head, 5, 6), second.anchor)
        val marks = RemotePlacement.place(RemoteThread.of(conversation), head, read("docs/guide.md"))
        assertEquals(listOf(anchored), marks.map { it.thread.id })
        assertEquals(LineRange(5, 6), marks.single().range)

        // كل تعليق نقاش بذاته: لا يجمع GitHub المحادثة
        assertEquals(2, RemoteThread.of(conversation).size)
    }

    @Test
    fun theBodyOfThePullRequestItselfIsNotAComment() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        // وصف الـ Pull Request فيه رابط إلى سطر، وليس تعليقاً ولا Issue
        assertTrue(fetcher().readReview("feature").conversation!!.isEmpty())
        assertTrue(fetcher().issues().isEmpty())
    }

    @Test
    fun aBranchWithoutAPullRequestHasNoConversation() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val read = fetcher().readReview("main")
        assertNull(read.pull)
        assertTrue(read.conversation!!.isEmpty())
        assertEquals("only the pull request lookup is asked", 1, fake.requests.size)
    }

    @Test
    fun aConversationThatCannotBeReadDoesNotDropTheReview() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        api(other).createReviewComment(remote, 7, head, "docs/guide.md", LineRange(5, 6), "تعليق على السطور")
        val real = UrlConnectionTransport()
        val flaky = GitHubApi(token, fake.endpoints(), HttpTransport { req ->
            if ("/issues/7/comments" in req.url) HttpResponse(502, emptyMap(), """{"message":"Bad Gateway"}""") else real.execute(req)
        })
        val read = CommentFetcher(flaky, remote).readReview("feature")
        assertEquals(1, read.comments.size)
        assertNull("null means not read, so what was saved is kept", read.conversation)

        // رمز مرفوض لا يُخفى
        fake.users.remove(token)
        try {
            fetcher().readReview("feature")
            org.junit.Assert.fail("expected a refusal")
        } catch (e: GitHubException) {
            assertEquals(GitHubErrorKind.UNAUTHORIZED, e.kind)
        }
    }

    @Test
    fun issuesTurnedOffInTheRepositoryAreAnErrorTheCallerCanSkip() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        fake.issuesDisabled += repo
        try {
            fetcher().issues()
            org.junit.Assert.fail("expected a refusal")
        } catch (e: GitHubException) {
            assertEquals(GitHubErrorKind.NOT_FOUND, e.kind)
        }
        // محادثة الـ Pull Request لا تتأثر
        fake.addIssueComment(repo, 7, "ما زالت تُقرأ")
        assertEquals(1, fetcher().readReview("feature").conversation!!.size)
    }

    @Test
    fun aReplyToAnIssueIsACommentOnTheIssue() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val id = fake.addIssue(repo, 20, "فقرة ناقصة", link(changed, "L3-L4", query = ""), login = "reviewer")
        val reply = mine("سأضيفه", ReplyTo(id = id, issue = 20, author = "reviewer"))
        val sent = CommentSender(api(), remote).send(reply)
        assertEquals(CommentTarget.ISSUE, sent.target)
        assertEquals(20, sent.number)
        val made = fake.created.single()
        assertEquals("issue-comment", made.kind)
        assertEquals("سأضيفه", made.string("body"))

        val thread = RemoteThread.of(fetcher().issues()).single()
        assertEquals(listOf("reviewer", "octo"), thread.comments.map { it.author })
        assertEquals("the sent comment is found again by its id", sent.remoteId, thread.comments[1].id)
        assertEquals(id, thread.comments[1].replyTo)
    }

    @Test
    fun aReplyInThePullRequestConversationIsANewConversationComment() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val id = fake.addIssueComment(repo, 7, "هل نؤجل الدمج؟", login = "reviewer")
        val sent = CommentSender(api(), remote).send(mine("نعم", ReplyTo(id = id, issue = 7, author = "reviewer")))
        assertEquals(CommentTarget.ISSUE, sent.target)
        assertEquals(7, sent.number)
        assertEquals("conversation", fake.created.single().kind)
        val conversation = fetcher().readReview("feature").conversation!!
        assertEquals(listOf("reviewer", "octo"), conversation.map { it.author })
        assertEquals(sent.remoteId, conversation[1].id)
        assertEquals(2, RemoteThread.of(conversation).size)
    }

    @Test
    fun aReplyToAnIssueThatIsGoneIsARefusalNotANewIssue() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        try {
            CommentSender(api(), remote).send(mine("؟", ReplyTo(id = 1, issue = 99)))
            org.junit.Assert.fail("expected a refusal")
        } catch (e: GitHubException) {
            assertEquals(GitHubErrorKind.NOT_FOUND, e.kind)
        }
        assertTrue(fake.created.isEmpty())
    }

    @Test
    fun commentingNeedsThePermissionOfTheKind() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        val id = fake.addIssue(repo, 20, "فقرة", link(head))
        fake.missing[token] = setOf("issues")
        try {
            CommentSender(api(), remote).send(mine("؟", ReplyTo(id = id, issue = 20)))
            org.junit.Assert.fail("expected a refusal")
        } catch (e: GitHubException) {
            assertEquals(GitHubErrorKind.FORBIDDEN, e.kind)
            assertEquals("issues=write", e.requiredPermission)
        }
    }

    @Test
    fun manyIssuesComeInPages() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        repeat(120) { i -> fake.addIssue(repo, 100 + i, "عنوان $i", link(head, "L${i % 15 + 1}")) }
        assertEquals(120, fetcher().issues().size)
        assertEquals(listOf("page=1", "page=2"), fake.requests.filter { it.path.endsWith("/issues") }.map { it.query!!.substringAfterLast('&') })
    }

    @Test
    fun threadsOfDifferentKindsWithTheSameNumberAreNotMerged() {
        fun c(target: CommentTarget, id: Long) = RemoteComment(
            id = id, target = target, path = "a.md", anchor = Anchor("a".repeat(40), 1, 1), author = "x", body = "b", createdAt = id, url = "u",
        )
        val threads = RemoteThread.of(listOf(c(CommentTarget.REVIEW, 5), c(CommentTarget.ISSUE, 5), c(CommentTarget.COMMIT, 5)))
        assertEquals(3, threads.size)
    }

    @Test
    fun whatAThreadNeedsToBeAnsweredDependsOnItsKind() {
        fun c(target: CommentTarget, id: Long, pull: Int? = null, issue: Int? = null, replyTo: Long? = null, author: String = "x") = RemoteComment(
            id = id, target = target, path = "a.md", anchor = Anchor("a".repeat(40), 1, 1), author = author, body = "b", createdAt = id,
            url = "u", pull = pull, issue = issue, replyTo = replyTo,
        )
        assertEquals(ReplyTo(5, pull = 7, author = "x"), RemoteThread(listOf(c(CommentTarget.REVIEW, 5, pull = 7))).replyTo())
        assertEquals(ReplyTo(5, author = "x"), RemoteThread(listOf(c(CommentTarget.COMMIT, 5))).replyTo())
        // Issue: الردّ تعليق على رقمه، والمؤلف آخر من كتب في النقاش
        val issue = RemoteThread(listOf(c(CommentTarget.ISSUE, 5, issue = 20), c(CommentTarget.ISSUE, 6, issue = 20, replyTo = 5, author = "y")))
        assertEquals(ReplyTo(5, issue = 20, author = "y"), issue.replyTo())
        // محادثة Pull Request: تعليق على رقمه، لا ردّ في مراجعة مع أن للتعليق pull
        assertEquals(ReplyTo(5, issue = 7, author = "x"), RemoteThread(listOf(c(CommentTarget.ISSUE, 5, pull = 7))).replyTo())
    }

    @Test
    fun whatTheAppSentIsRecognisedWhenItIsReadBack() {
        assumeTrue("needs git", FakeGitHub.gitAvailable())
        // مسألة أرسلها التطبيق، وأخرى كتبها المستخدم نفسه على github.com بالحساب نفسه
        val asIssue = mine("سؤالي")
        val sent = CommentSender(api(), remote).send(asIssue)
        val onSite = fake.addIssue(repo, 30, "كتبتُها هناك", link(head, "L7"), login = "octo")
        // ورددتُ أنا من التطبيق على نقاش زميل، وردّ الزميل من بعدي
        val theirs = fake.addIssue(repo, 31, "من الزميل", link(head, "L8"), login = "reviewer")
        val answer = CommentSender(api(), remote).send(mine("ردّي", ReplyTo(id = theirs, issue = 31, author = "reviewer")).copy(id = "c2"))
        fake.addIssueComment(repo, 31, "وهذا ردّ الزميل", login = "reviewer", at = "2026-02-01T00:00:00Z")

        val sentMine = asIssue.copy(sent = sent)
        val answerMine = mine("ردّي", ReplyTo(id = theirs, issue = 31)).copy(id = "c2", sent = answer)
        val unsent = mine("لم يُرسل بعد").copy(id = "c3")
        val index = SentIndex(listOf(sentMine, answerMine, unsent))
        val list = fetcher().issues()

        assertEquals("what the app sent keeps the app's form", "c1", index.of(list.first { it.id == sent.remoteId })?.id)
        assertEquals("a reply sent from the app too", "c2", index.of(list.first { it.id == answer.remoteId })?.id)
        // ما كُتب على github.com بالحساب نفسه أو كتبه غيره: بهيئة GitHub، فيُعرف من أين جاء
        assertNull(index.of(list.first { it.id == onSite }))
        assertNull(index.of(list.first { it.id == theirs }))
        assertNull(index.of(list.first { it.author == "reviewer" && it.replyTo == theirs }))
        // المعرّف نفسه لنوع آخر ليس هو (تسلسلات المعرّفات مختلفة عند GitHub)
        assertNull(index.of(list.first { it.id == sent.remoteId }.copy(target = CommentTarget.REVIEW)))
        // وما لم يُرسل لا يُطابق شيئاً
        assertNull(SentIndex(listOf(unsent)).of(list.first()))
    }

    @Test
    fun aCommentWithoutLinesHasNoPlaceInAFile() {
        val whole = RemoteComment(id = 1, target = CommentTarget.COMMIT, path = "", anchor = Anchor("a".repeat(40), 0, 0), author = "x", body = "b", createdAt = 1, url = "u")
        assertFalse(whole.onFile)
        assertTrue(whole.anchors.isEmpty())
        assertFalse(whole.copy(path = "a.md").onFile)
        assertTrue(whole.copy(path = "a.md", anchor = Anchor("a".repeat(40), 2, 3)).onFile)
        // وتجاوز التطبيق لهذا الفحص كان يسقط شاشة التعليقات: النطاق 0-0 مرفوض
        try {
            whole.anchor.range
            org.junit.Assert.fail("expected a refusal")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun issueFieldsSurviveTheSavedFile() {
        val store = RemoteCommentStore(File(tmp, "remote-comments.json"))
        val c = RemoteComment(
            id = 12, target = CommentTarget.ISSUE, path = "docs/guide.md", anchor = Anchor("a".repeat(40), 3, 4),
            author = "reviewer", body = "نص", createdAt = 5, url = "u", issue = 20, title = "فقرة ناقصة", closed = true,
        )
        val old = RemoteComment(id = 1, target = CommentTarget.REVIEW, path = "p", anchor = Anchor("b".repeat(40), 1, 1), author = "a", body = "b", createdAt = 1, url = "u", pull = 7)
        store.save(mapOf("r1" to listOf(c, c.copy(id = 13, replyTo = 12, title = null), old)))
        val back = store.load().getValue("r1")
        assertEquals(c, back[0])
        assertEquals(12L, back[1].replyTo)
        assertEquals("a file saved before this step reads as before", false to null, old.closed to old.issue)
        assertEquals(old, back[2])
        // ردّ مكتوب في هذه الخطوة يحفظ رقم الـ Issue، وما قبله يُقرأ كما كان
        val mineStore = CommentStore(File(tmp, "comments.json"))
        val reply = mine("سأضيفه", ReplyTo(id = 12, issue = 20, author = "reviewer"))
        mineStore.save(listOf(reply))
        assertEquals(reply, mineStore.load().single())
        assertEquals(ReplyTo(id = 3, pull = 7, author = "x"), ReplyTo(id = 3, pull = 7, author = "x", issue = null))
    }

    @Test
    fun linksToLinesAreRecognisedInTheFormsPeopleWriteThem() {
        val sha = "a".repeat(40)
        fun find(text: String) = FileLinks.find(remote, text)
        // ما يكتبه التطبيق: رابط ماركداون بين قوسين
        assertEquals(FileLink(sha, "docs/guide.md", LineRange(3, 4)), find("[docs/guide.md, lines 3-4](https://github.com/team/handbook/blob/$sha/docs/guide.md?plain=1#L3-L4):"))
        // ما ينسخه المستخدم من GitHub: بلا plain، سطر واحد، في وسط جملة
        assertEquals(FileLink(sha, "a/b.kt", LineRange(7, 7)), find("انظر https://github.com/team/handbook/blob/$sha/a/b.kt#L7 رجاءً"))
        // الأعمدة تُهمل، والمدى المعكوس يُرتَّب، والحالة لا تهم في اسم المستودع
        assertEquals(FileLink(sha, "x.md", LineRange(2, 9)), find("https://GitHub.com/Team/Handbook/blob/$sha/x.md#L9C3-L2C8"))
        // مسار عربي مشفَّر
        assertEquals(FileLink(sha, "docs/دليل.md", LineRange(1, 1)), find("https://github.com/team/handbook/blob/$sha/docs/%D8%AF%D9%84%D9%8A%D9%84.md#L1"))
        // مسار فيه مسافة وعلامة +
        assertEquals(FileLink(sha, "my docs/a+b.md", LineRange(4, 4)), find("https://github.com/team/handbook/blob/$sha/my%20docs/a%2Bb.md#L4"))
        // فرع بدل commit، وcommit قصير
        assertEquals(FileLink("main", "README.md", LineRange(1, 2)), find("https://github.com/team/handbook/blob/main/README.md#L1-L2"))
        assertEquals(FileLink("abc1234", "README.md", LineRange(1, 1)), find("https://github.com/team/handbook/blob/abc1234/README.md#L1"))
        // الأول من عدة روابط
        assertEquals(FileLink(sha, "one.md", LineRange(1, 1)), find("https://github.com/team/handbook/blob/$sha/one.md#L1\nhttps://github.com/team/handbook/blob/$sha/two.md#L2"))
        // رابط بلا سطر ثم رابط بسطر: الثاني
        assertEquals(FileLink(sha, "two.md", LineRange(2, 2)), find("https://github.com/team/handbook/blob/$sha/one.md ثم https://github.com/team/handbook/blob/$sha/two.md#L2"))

        // ما ليس رابط سطر في هذا المستودع
        assertNull(find("https://github.com/team/handbook/blob/$sha/x.md"))
        assertNull(find("https://github.com/team/handbook/blob/$sha/x.md#L0"))
        assertNull(find("https://github.com/team/handbook/tree/$sha/docs#L3"))
        assertNull(find("https://github.com/team/handbook-two/blob/$sha/x.md#L3"))
        assertNull(find("https://github.com/other/handbook/blob/$sha/x.md#L3"))
        assertNull(find("https://gitlab.com/team/handbook/blob/$sha/x.md#L3"))
        assertNull(find("بلا رابط"))
        assertNull(find(""))
    }
}
