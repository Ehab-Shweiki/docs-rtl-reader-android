package io.github.ehabshweiki.docsreader.core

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

/** يبني مستودعاً «بعيداً» حقيقياً على القرص، ثم يستنسخه ويختبر القراءة والسجلّ والتحديث. */
class GitRepoTest {
    private lateinit var tmp: File
    private lateinit var upstreamDir: File
    private lateinit var upstream: Git
    private var time = 1_700_000_000L

    @Before
    fun setUp() {
        // يمنع قراءة ~/.gitconfig الخاص بالجهاز (كما في التطبيق)
        AndroidSafeSystemReader.install()
        tmp = Files.createTempDirectory("gitrepo-test").toFile()
        upstreamDir = File(tmp, "upstream")
        upstream = Git.init().setDirectory(upstreamDir).setInitialBranch("main").call()
    }

    @After
    fun tearDown() {
        upstream.close()
        tmp.deleteRecursively()
    }

    private fun write(path: String, text: String) {
        val f = File(upstreamDir, path)
        f.parentFile.mkdirs()
        f.writeText(text)
    }

    private fun commit(message: String): String {
        upstream.add().addFilepattern(".").call()
        upstream.add().addFilepattern(".").setUpdate(true).call()
        val who = PersonIdent("Tester", "t@example.com", java.time.Instant.ofEpochSecond(time++), java.time.ZoneOffset.UTC)
        return upstream.commit().setMessage(message).setAuthor(who).setCommitter(who).call().name
    }

    private fun cloneIt(depth: Int? = null): GitRepo =
        GitRepo.clone(upstreamDir.toURI().toString(), File(tmp, "clone-${System.nanoTime()}"), depth = depth)

    @Test
    fun cloneListReadAndUpdate() {
        write("README.md", "# مرحبا\n")
        write("docs/guide.md", "دليل\n")
        write("docs/img/a.png", "\u0000\u0001binary")
        write("src/App.kt", "fun main() {}\n")
        val c1 = commit("initial")

        cloneIt().use { repo ->
            assertEquals("main", repo.defaultBranch())
            assertEquals(listOf("main"), repo.branches())
            val root = repo.listDir("main", "")!!
            assertEquals(listOf("docs", "src", "README.md"), root.map { it.name })
            assertEquals(EntryKind.DIR, root[0].kind)
            assertEquals(listOf("docs/img", "docs/guide.md"), repo.listDir("main", "docs")!!.map { it.path })
            assertEquals("دليل\n", String(repo.readFile("main", "docs/guide.md")!!))
            assertNull(repo.readFile("main", "nope.md"))
            assertEquals(PathType.DIR, repo.pathType("main", "docs"))
            assertEquals(PathType.FILE, repo.pathType("main", "README.md"))
            assertEquals(PathType.NONE, repo.pathType("main", "x"))
            assertTrue(repo.isBinary("main", "docs/img/a.png"))
            assertFalse(repo.isBinary("main", "README.md"))
            assertEquals(c1, repo.resolveCommit(c1.take(8))!!.name)
            assertEquals(0, repo.repository.config.getInt("gc", "auto", -1))

            // تحديث في المستودع البعيد ثم fetch
            write("docs/guide.md", "دليل محدّث\n")
            write("docs/new.md", "جديد\n")
            val c2 = commit("update docs")
            val updates = repo.fetch()
            assertEquals(listOf(RefUpdate("main", c1, c2)), updates)
            assertEquals("دليل محدّث\n", String(repo.readFile("main", "docs/guide.md")!!))
            assertEquals("دليل\n", String(repo.readFile(c1, "docs/guide.md")!!))
            val changes = repo.changedFiles(c1, c2)
            assertEquals(
                listOf(FileChange(ChangeKind.MODIFIED, "docs/guide.md", "docs/guide.md"), FileChange(ChangeKind.ADDED, null, "docs/new.md")),
                changes,
            )
            assertEquals(emptyList<RefUpdate>(), repo.fetch())
            assertEquals(listOf("update docs", "initial"), repo.log("main").map { it.shortMessage })
        }
    }

    @Test
    fun fileHistoryFollowsRenames() {
        write("old/name.md", "line one\nline two\nline three\nline four\n")
        write("other.txt", "x\n")
        val c1 = commit("add")
        write("old/name.md", "line one\nline two changed\nline three\nline four\n")
        val c2 = commit("edit")
        write("other.txt", "y\n")
        commit("unrelated")
        File(upstreamDir, "old/name.md").renameTo(File(upstreamDir, "new-name.md").also { it.parentFile.mkdirs() })
        val c4 = commit("rename")
        write("new-name.md", "line one\nline two changed\nline three\nline four\nline five\n")
        val c5 = commit("edit after rename")

        cloneIt().use { repo ->
            val h = repo.fileHistory("main", "new-name.md")
            assertEquals(listOf(c5, c4, c2, c1), h.map { it.commit.id })
            assertEquals(listOf("new-name.md", "new-name.md", "old/name.md", "old/name.md"), h.map { it.path })
            val renamed = repo.changedFiles(c2, c4).single { it.kind == ChangeKind.RENAMED }
            assertEquals("old/name.md", renamed.oldPath)
            assertEquals("new-name.md", renamed.newPath)
            assertEquals(c4, repo.parentOf(c5))
            assertNotNull(repo.blobId(c1, "old/name.md"))
        }
    }

    @Test
    fun shallowCloneAndBranches() {
        write("a.md", "1\n")
        commit("one")
        write("a.md", "2\n")
        commit("two")
        upstream.branchCreate().setName("dev").call()
        write("a.md", "3\n")
        commit("three")

        cloneIt(depth = 1).use { repo ->
            assertTrue(repo.isShallow)
            assertEquals(listOf("dev", "main"), repo.branches())
            assertEquals(1, repo.log("main").size)
            assertEquals("3\n", String(repo.readFile("main", "a.md")!!))
            assertEquals("2\n", String(repo.readFile("dev", "a.md")!!))
            assertEquals(1, repo.fileHistory("main", "a.md").size)
        }
    }

    @Test
    fun singleBranchClone() {
        write("a.md", "1\n")
        commit("one")
        upstream.branchCreate().setName("dev").call()
        val dir = File(tmp, "single")
        GitRepo.clone(upstreamDir.toURI().toString(), dir, branch = "dev").use { repo ->
            assertEquals(listOf("dev"), repo.branches())
            assertEquals("dev", repo.defaultBranch())
        }
    }

    @Test
    fun changedFilesWithLineCounts() {
        write("docs/a.md", "one\ntwo\nthree\n")
        write("docs/gone.md", "x\ny\n")
        write("img.png", "\u0000\u0001binary")
        val first = commit("first")
        write("docs/a.md", "one\nTWO\nthree\nfour\n")   // سطر بُدّل (+1 -1) وسطر أُضيف (+1)
        write("docs/new.md", "n1\nn2\nn3\n")             // +3
        File(upstreamDir, "docs/gone.md").delete()          // -2
        write("img.png", "\u0000\u0002binary!")           // ثنائي: بلا أعداد
        val second = commit("second")

        cloneIt().use { repo ->
            val plain = repo.changedFiles(first, second)
            assertTrue("counts are not computed unless asked", plain.all { it.added == null })
            val byPath = repo.changedFiles(first, second, withStats = true).associateBy { it.path }
            assertEquals(2 to 1, byPath["docs/a.md"]!!.let { it.added to it.removed })
            assertEquals(3 to 0, byPath["docs/new.md"]!!.let { it.added to it.removed })
            assertEquals(0 to 2, byPath["docs/gone.md"]!!.let { it.added to it.removed })
            assertNull("a binary file has no line counts", byPath["img.png"]!!.added)
            // commit جذري: كل ما فيه مضاف
            assertEquals(3, repo.changedFiles(null, first, withStats = true).first { it.path == "docs/a.md" }.added)
        }
    }

    @Test
    fun lineCountsOfACommitAndOfOneFileInIt() {
        write("docs/a.md", "one\ntwo\nthree\n")
        write("img.png", "\u0000\u0001binary")
        val first = commit("first")
        write("docs/a.md", "one\nTWO\nthree\nfour\n")   // +2 -1
        write("docs/new.md", "n1\nn2\nn3\n")             // +3
        write("img.png", "\u0000\u0002binary!")           // ثنائي: لا يُعدّ
        val second = commit("second")

        cloneIt().use { repo ->
            val c2 = repo.commit(second)!!
            assertEquals("all text files of the commit", 5 to 1, repo.commitLineCounts(c2))
            assertEquals("one file", 2 to 1, repo.commitLineCounts(c2, "docs/a.md"))
            assertEquals(3 to 0, repo.commitLineCounts(c2, "docs/new.md"))
            assertNull("a binary file has no counts", repo.commitLineCounts(c2, "img.png"))
            assertNull("a file the commit did not touch", repo.commitLineCounts(c2, "nothing.md"))
            // commit جذري: كل ما فيه مضاف
            assertEquals(3 to 0, repo.commitLineCounts(repo.commit(first)!!, "docs/a.md"))
        }
    }

    @Test
    fun commitsBetweenCumulativeCountsAndBranchNumbers() {
        write("a.md", "one\ntwo\nthree\n")
        val c1 = commit("c1")
        write("a.md", "one\nTWO\nthree\n")     // +1 -1
        val c2 = commit("c2")
        write("a.md", "one\nTWO!\nthree\n")    // +1 -1 على السطر نفسه
        val c3 = commit("c3")
        write("b.md", "x\ny\n")                // +2
        val c4 = commit("c4")

        cloneIt().use { repo ->
            assertEquals("two commits lie between c1 and c4", 2, repo.commitsBetween(c1, c4))
            assertEquals("the order does not matter", 2, repo.commitsBetween(c4, c1))
            assertEquals("neighbours have none between", 0, repo.commitsBetween(c3, c4))
            assertEquals("the same commit", 0, repo.commitsBetween(c2, c2))
            assertNull("an unknown commit", repo.commitsBetween(c1, "0".repeat(40)))

            // تراكمي: السطر الذي عُدّل مرتين يُعدّ مرة، فليس هو مجموع ما في كل commit
            assertEquals(1 to 1, repo.lineCountsBetween(c1, c3))
            assertEquals(3 to 1, repo.lineCountsBetween(c1, c4))
            assertEquals("a file only", 1 to 1, repo.lineCountsBetween(c1, c4, "a.md"))
            assertEquals("the sum of the commits' own counts would be 2 -2",
                2 to 2, listOf(c2, c3).map { repo.commitLineCounts(repo.commit(it)!!, "a.md")!! }.let { l -> l.sumOf { it.first } to l.sumOf { it.second } })

            // رقم الـ commit على الفرع: الأقدم 1
            assertEquals(1 to 4, repo.commitNumber("main", c1))
            assertEquals(4 to 4, repo.commitNumber("main", c4))
            assertEquals(3 to 4, repo.commitNumber(c4, c3))
            assertNull("a commit that is not on that branch", repo.commitNumber(c2, c4))
        }
    }

    @Test
    fun allFilesOfACommitIncludingFolders() {
        write("README.md", "r\n")
        write("docs/a.md", "a\n")
        write("docs/deep/b.txt", "b\n")
        write("src/App.kt", "k\n")
        val c = commit("one")
        cloneIt().use { repo ->
            assertEquals(listOf("README.md", "docs/a.md", "docs/deep/b.txt", "src/App.kt"), repo.allFiles(c))
            assertTrue(repo.allFiles("nope").isEmpty())
        }
    }
    @Test
    fun searchByNameAtAnOldCommitAndWhileComparing() {
        write("README.md", "r\n")
        write("docs/guide.md", "g\n")
        write("docs/old/gone.md", "x\n")
        val c1 = commit("one")
        File(upstreamDir, "docs/old/gone.md").delete()
        File(upstreamDir, "docs/old").delete()
        write("docs/guide.md", "g2\n")
        write("docs/new.md", "n\n")
        val c2 = commit("two")
        cloneIt().use { repo ->
            // عند commit قديم: الملف المحذوف لاحقاً موجود
            assertEquals(listOf("docs/old/gone.md"), PathSearch.find(repo.allFiles(c1), emptyList(), "docs", "gone").hits.map { it.path })
            // عند الحديث بلا مقارنة: لا أثر له
            assertEquals(0, PathSearch.find(repo.allFiles(c2), emptyList(), "docs", "gone").total)
            // أثناء المقارنة: يُعثر على المحذوف شبحاً وعلى مجلده، وعلى المضاف، ولا يُعثر على غيرهما
            val changes = repo.changedFiles(c1, c2)
            val deleted = changes.filter { it.kind == ChangeKind.DELETED }.map { it.path }
            val hits = PathSearch.find(repo.allFiles(c2), deleted, "docs", "o")
            assertEquals(
                listOf(PathHit("docs/old", isDir = true, deleted = true), PathHit("docs/old/gone.md", isDir = false, deleted = true)),
                hits.hits.filter { it.deleted },
            )
            assertEquals(listOf("docs/new.md"), PathSearch.find(repo.allFiles(c2), deleted, "docs", "new").hits.map { it.path })
            // المسار المفتوح يحدّ البحث: من الجذر يُعثر على README، ومن docs لا
            assertEquals(listOf("README.md"), PathSearch.find(repo.allFiles(c2), deleted, "", "readme").hits.map { it.path })
            assertEquals(0, PathSearch.find(repo.allFiles(c2), deleted, "docs", "readme").total)
        }
    }
    @Test
    fun searchTextInTheFilesOfAPathAtACommit() {
        write("README.md", "# Title\nthe native shell is here\n")
        write("docs/a.md", "first\r\nNative Shell again\nthird\n")
        write("docs/deep/b.txt", "nothing\n")
        write("docs/pic.png", "\u0000\u0001native shell inside a binary")
        write("src/App.kt", "// native shell\n")
        val c1 = commit("one")
        write("docs/a.md", "first\nchanged\n")
        val c2 = commit("two")
        cloneIt().use { repo ->
            val m = TextMatcher("native shell")
            // كل المستودع: ملفات نصية فقط، بأرقام الأسطر، ويُزال \r
            val all = repo.searchText(c1, "", m)
            assertEquals(
                listOf("README.md:2", "docs/a.md:2", "src/App.kt:1"),
                all.hits.map { "${it.path}:${it.line}" },
            )
            assertEquals(3, all.files)
            assertEquals("Native Shell again", all.hits[1].text)
            assertEquals("Native Shell", all.hits[1].text.substring(all.hits[1].start, all.hits[1].end))
            assertEquals(false, all.truncated)
            // المسار المفتوح يحدّ البحث، ومجلد يشبه اسمه آخر لا يدخل
            assertEquals(listOf("docs/a.md"), repo.searchText(c1, "docs", m).hits.map { it.path })
            // عند الحديث لم يعد النص في docs/a.md
            assertTrue(repo.searchText(c2, "docs", m).hits.isEmpty())
            // التصفية: Markdown فقط
            assertEquals(listOf("README.md", "docs/a.md"), repo.searchText(c1, "", m, include = FileKinds::isMarkdown).hits.map { it.path })
            // بحث عن نسخة غير موجودة، أو بلا نص
            assertTrue(repo.searchText("nope", "", m).hits.isEmpty())
            assertTrue(repo.searchText(c1, "", TextMatcher("  ")).hits.isEmpty())
        }
    }

    @Test
    fun searchTextStopsAtItsLimitsAndSaysSo() {
        write("a.txt", (1..30).joinToString("\n") { "hit $it" } + "\n")
        write("b.txt", "hit once\n")
        write("big.txt", "hit " + "x".repeat(5000) + "\n")
        val c = commit("one")
        cloneIt().use { repo ->
            val m = TextMatcher("hit")
            // حدّ الملف الواحد: 5 من a.txt، ثم b.txt، وbig.txt أكبر من الحد فلا يُقرأ
            val r = repo.searchText(c, "", m, perFile = 5, maxFileBytes = 1000)
            assertEquals(listOf("a.txt", "a.txt", "a.txt", "a.txt", "a.txt", "b.txt"), r.hits.map { it.path })
            assertTrue(r.truncated)
            assertEquals(1, r.tooLarge)
            assertEquals(2, r.files)
            // الحد الكلي
            val total = repo.searchText(c, "", m, maxHits = 3)
            assertEquals(3, total.hits.size)
            assertTrue(total.truncated)
            // الإلغاء بين الملفات
            var calls = 0
            val cancelled = repo.searchText(c, "", m, cancelled = { ++calls > 1 })
            assertEquals(listOf("a.txt"), cancelled.hits.map { it.path }.distinct())
        }
    }

    @Test
    fun aLongExpressionIsStoppedInsideALineWhenTheSearchIsCancelled() {
        write("a.txt", "ab\n")
        write("slow.txt", "a".repeat(40) + "\n")
        val c = commit("one")
        cloneIt().use { repo ->
            val m = TextMatcher("(a+)+b", SearchOptions(regex = true))
            // يُسأل أول مرة قبل كل ملف، ثم في أثناء التعبير على سطر slow.txt: يرجع ما وُجد ويقول إن هناك المزيد
            var calls = 0
            val slow = repo.searchText(c, "", m, cancelled = { ++calls > 2 })
            assertEquals(listOf("a.txt"), slow.hits.map { it.path })
            assertTrue(slow.truncated)
        }
    }

    @Test
    fun twoBackgroundChecksAddUpUntilTheRepositoryIsOpened() {
        write("a.md", "أ\n")
        val first = commit("first")
        cloneIt().use { repo ->
            write("a.md", "أ\nب\n")
            commit("second")
            // فحص أول في الخلفية: ملف واحد
            val one = repo.updateRecord(repo.fetch(), "main", null, 10L, unseen = true)!!
            assertEquals(first, one.fromRev)
            assertEquals(1, one.changedFiles)
            assertTrue(one.unseen)

            write("b.md", "ج\n")
            val third = commit("third")
            // فحص ثانٍ قبل أن يفتح المستخدم المستودع: يبدأ من حيث بدأ الأول، فيذكر الملفين
            val two = repo.updateRecord(repo.fetch(), "main", one, 20L, unseen = true)!!
            assertEquals(first, two.fromRev)
            assertEquals(third, two.toRev)
            assertEquals(2, two.changedFiles)
            assertEquals(2, two.added)

            // فُتح المستودع: الفحص التالي يبدأ من آخر ما رآه
            val seen = two.copy(unseen = false)
            write("c.md", "د\n")
            commit("fourth")
            val three = repo.updateRecord(repo.fetch(), "main", seen, 30L, unseen = true)!!
            assertEquals(third, three.fromRev)
            assertEquals(1, three.changedFiles)

            // لا جديد: لا سجلّ
            assertNull(repo.updateRecord(repo.fetch(), "main", three, 40L, unseen = true))
            // تحديث من الواجهة يضم ما لم يُرَ، ويراه المستخدم في الرسالة
            write("d.md", "هـ\n")
            commit("fifth")
            val manual = repo.updateRecord(repo.fetch(), "main", three, 50L, unseen = false)!!
            assertEquals(third, manual.fromRev)
            assertEquals(2, manual.changedFiles)
            assertFalse(manual.unseen)
        }
    }
}
