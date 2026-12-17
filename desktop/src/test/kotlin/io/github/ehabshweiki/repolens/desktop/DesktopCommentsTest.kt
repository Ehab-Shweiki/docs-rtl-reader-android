package io.github.ehabshweiki.repolens.desktop

import io.github.ehabshweiki.repolens.core.CommentTarget
import io.github.ehabshweiki.repolens.core.CommentType
import io.github.ehabshweiki.repolens.core.GitHubErrorKind
import io.github.ehabshweiki.repolens.core.GitRepo
import io.github.ehabshweiki.repolens.core.LineRange
import io.github.ehabshweiki.repolens.core.Location
import io.github.ehabshweiki.repolens.core.Part
import io.github.ehabshweiki.repolens.core.SendFailure
import io.github.ehabshweiki.repolens.core.Sent
import kotlinx.coroutines.runBlocking
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.PersonIdent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneOffset

/**
 * التعليقات في سطح المكتب دون نافذة ولا Chromium: كتابتها على ما يُعرض، وتعديلها، وإضافة عنصر والتراجع
 * عنه، وحذفها والتراجع عنه، وبقاؤها بعد إعادة الفتح، ومواضعها في النسخة المعروضة. الإرسال نفسه في النواة
 * (CommentQueueTest).
 */
class DesktopCommentsTest {
    private lateinit var tmp: File
    private lateinit var source: Git
    private lateinit var base: File
    private var time = 1_700_000_000L
    private val commits = mutableListOf<String>()

    @Before
    fun setUp() {
        GitRepo.Companion
        tmp = Files.createTempDirectory("desktop-comments").toFile()
        source = Git.init().setDirectory(File(tmp, "src")).setInitialBranch("main").call()
        write("README.md", "# أهلاً\n\nسطر أول.\n")
        commit("one")
        write("README.md", "# أهلاً\n\nسطر أول معدّل.\n\nفقرة ثانية.\n")
        commit("two")
        base = File(tmp, "data")
    }

    @After
    fun tearDown() {
        source.close()
        tmp.deleteRecursively()
    }

    private fun write(path: String, text: String) {
        File(tmp, "src/$path").apply { parentFile.mkdirs() }.writeText(text)
    }

    private fun commit(message: String) {
        source.add().addFilepattern(".").call()
        val who = PersonIdent("T", "t@example.com", Instant.ofEpochSecond(time++), ZoneOffset.UTC)
        commits += source.commit().setMessage(message).setAuthor(who).setCommitter(who).call().name
    }

    private fun added(): DesktopModel = DesktopModel(base).also { m ->
        val path = File(tmp, "src").absoluteFile.invariantSeparatorsPath
        runBlocking { m.add("file://" + if (path.startsWith("/")) path else "/$path") }
        shown(m)
    }

    private fun shown(m: DesktopModel) = m.shown(DesktopRequests.build(m.state, m.selected!!, m.repoForId(m.selectedId!!)!!, m.location!!)!!)

    @Test
    fun aCommentIsWrittenOnTheShownFileKeptAndUndone() {
        val m = added()
        val id = m.selectedId!!
        val cm = m.comments
        val commit = m.shownCommit!!
        assertEquals(commits.last(), commit)
        // السطور المختارة كما ستُحفظ: بلا السطر الفارغ قبلها
        assertEquals(LineRange(3, 3) to "سطر أول معدّل.", cm.quote(id, "README.md", commit, LineRange(2, 3)))
        assertNull(cm.quote(id, "README.md", commit, LineRange(2, 2)))

        val draft = CommentDraft(null).apply {
            type = CommentType.QUESTION
            body = "  هل هذا صحيح؟ "
        }
        val c = cm.create(LineRange(3, 3), "سطر أول معدّل.", draft, listOf(Part(5, 5, "فقرة ثانية.")))!!
        // على آخر نسخة من الفرع: يحمل اسم الفرع
        assertEquals("main", c.branch)
        assertEquals("هل هذا صحيح؟", c.body)
        assertEquals(commit, c.commit)
        assertEquals("README.md", c.path)
        // المستودع ليس على GitHub: يبقى على الجهاز، ولا زر «إرسال»
        assertFalse(cm.canSend(id))
        assertEquals("حُفظ التعليق على هذا الجهاز.", m.message)
        assertNull(m.messageAction)
        assertEquals("يبقى على هذا الجهاز", DesktopComments.status(c, sending = false, sendable = false))

        // يبقى بعد إعادة فتح التطبيق، في comments.json كما في أندرويد
        assertEquals(listOf(c), DesktopModel(base).comments.all)

        // يُرسم على سطره، وعنصره الآخر على سطره
        assertEquals(listOf(LineRange(3, 3)), cm.place(id, "README.md", commit, cm.all).map { it.range })

        // عنصر يُضاف ثم يُتراجع عنه من زر الرسالة
        cm.addElement(c.id, Part(1, 1, "# أهلاً"))
        assertEquals(2, cm.all.single().more.size)
        assertEquals("تراجع", m.messageAction?.label)
        m.messageAction!!.run()
        assertEquals(1, cm.all.single().more.size)

        // تعديل: نص مقترح لم يتغيّر عن السطور لا يُحفظ اقتراحاً
        val edit = CommentDraft(cm.all.single()).apply {
            type = CommentType.SUGGESTION
            suggestion = "سطر أول معدّل."
            body = "صياغة أخرى"
        }
        val edited = cm.saveEdit(cm.all.single(), edit)
        assertNull(edited.suggestion)
        assertEquals(CommentType.SUGGESTION, edited.type)
        assertEquals("عُدّل التعليق.", m.message)

        // الحذف يُتراجع عنه
        cm.delete(c.id)
        assertTrue(cm.all.isEmpty())
        assertEquals("حُذف التعليق.", m.message)
        m.messageAction!!.run()
        assertEquals(listOf(c.id), cm.all.map { it.id })

        // الإرسال ولا حساب GitHub للمستودع: يُقال ذلك بزر يختار له حساباً، والتعليق باقٍ لم يدخل الطابور
        assertNull(cm.send(listOf(c.id)))
        assertTrue(m.message!!.contains("لا حساب GitHub"))
        m.messageAction!!.run()
        assertEquals(id, m.accountFor)
        assertFalse(cm.all.single().queued)

        // حذف المستودع يحذف تعليقاته معه
        m.remove(id)
        assertTrue(cm.all.isEmpty())
        assertTrue(DesktopModel(base).comments.all.isEmpty())
    }

    @Test
    fun aCommentOnAnOlderVersionIsNotForTheBranch() {
        val m = added()
        val id = m.selectedId!!
        m.navigate(Location.File(id, "README.md", commits.first()))
        shown(m)
        assertEquals(commits.first(), m.shownCommit)
        val c = m.comments.create(LineRange(3, 3), "سطر أول.", CommentDraft(null).apply { body = "قديم" }, emptyList())!!
        // نسخة سابقة: يُرسَل على الـ commit أو Issue، لا مراجعةً على Pull Request الفرع
        assertNull(c.branch)
        assertEquals(commits.first(), c.commit)
        // سطره تغيّر بعدها: يُفتح على النسخة التي كُتب عليها
        runBlocking { m.comments.open(c) }
        assertEquals(Location.File(id, "README.md", commits.first(), line = 3, lineEnd = 3), m.location)
        // العنوان لم يتغيّر: تعليقه يُفتح على الفرع
        val title = m.comments.create(LineRange(1, 1), "# أهلاً", CommentDraft(null).apply { body = "العنوان" }, emptyList())!!
        runBlocking { m.comments.open(title) }
        assertEquals(Location.File(id, "README.md", null, line = 1, lineEnd = 1), m.location)
    }

    @Test
    fun messagesSayWhereACommentWentAndWhy() {
        assertEquals("السطر ⁦6⁩", DesktopComments.linesLabel(LineRange(6, 6)))
        assertEquals("السطور ⁦3-4⁩", DesktopComments.linesLabel(LineRange(3, 4)))
        assertEquals("تعليق مراجعة على Pull Request رقم 7", DesktopComments.sentLabel(Sent(CommentTarget.REVIEW, "u", 1, 7, 9)))
        assertEquals("Issue رقم 20", DesktopComments.sentLabel(Sent(CommentTarget.ISSUE, "u", 1, 20, 9)))
        assertTrue(DesktopComments.failureText(SendFailure(GitHubErrorKind.FORBIDDEN, "no", 410)).contains("مطفأة"))
        assertTrue(DesktopComments.failureText(SendFailure(GitHubErrorKind.FORBIDDEN, "no", 403, "pull_requests=read")).contains("كـ Issue"))
        assertTrue(DesktopComments.failureText(SendFailure(GitHubErrorKind.NOT_FOUND, "no", 404), reply = true).contains("النقاش"))

        // زر الرسالة يسقط مع أي رسالة بعدها
        val m = DesktopModel(base)
        var ran = false
        m.say("حُذف التعليق.", "تراجع") { ran = true }
        assertNotNull(m.messageAction)
        m.message = "رسالة أخرى"
        assertNull(m.messageAction)
        assertFalse(ran)
    }
}
