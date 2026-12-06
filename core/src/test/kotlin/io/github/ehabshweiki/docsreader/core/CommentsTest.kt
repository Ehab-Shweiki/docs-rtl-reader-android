package io.github.ehabshweiki.docsreader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CommentsTest {
    private val doc = """
        # عنوان

        الفقرة الأولى
        تكملتها

        الفقرة الثانية

        - بند أ
        - بند ب
    """.trimIndent() + "\n"
    // السطور: 1 عنوان، 3-4 الفقرة الأولى، 6 الفقرة الثانية، 8-9 القائمة

    private fun comment(id: String, line: Int = 3, lineEnd: Int = 4) = Comment(
        id = id, repoId = "r1", path = "docs/دليل.md", commit = "a".repeat(40), line = line, lineEnd = lineEnd,
        type = CommentType.QUESTION, body = "ما المقصود هنا؟", quote = "الفقرة الأولى\nتكملتها", createdAt = 1_700_000_000_000,
    )

    @Test
    fun storeKeepsCommentsAcrossInstances() {
        val dir = Files.createTempDirectory("comments").toFile()
        try {
            val file = File(dir, "comments.json")
            assertEquals(emptyList<Comment>(), CommentStore(file).load())
            val list = listOf(comment("c1"), comment("c2", 8, 9).copy(type = CommentType.SUGGESTION, suggestion = "- بند أ\n- بند ج"))
            CommentStore(file).save(list)
            // كائن جديد: كما بعد إعادة تشغيل التطبيق
            assertEquals(list, CommentStore(file).load())
            assertEquals(LineRange(8, 9), CommentStore(file).load()[1].range)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aBrokenStoreFileIsKeptAside() {
        val dir = Files.createTempDirectory("comments").toFile()
        try {
            val file = File(dir, "comments.json")
            file.writeText("[{\"id\": ")
            assertEquals(emptyList<Comment>(), CommentStore(file).load())
            assertTrue(File(dir, "comments.json.broken").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun sourceLinesAndTrimming() {
        assertEquals("الفقرة الأولى\nتكملتها", CommentLines.source(doc, LineRange(3, 4)))
        assertEquals("# عنوان", CommentLines.source(doc, LineRange(1, 1)))
        assertNull(CommentLines.source(doc, LineRange(9, 40)))
        // نهايات أسطر Windows لا تدخل في النص
        assertEquals("a\nb", CommentLines.source("a\r\nb\r\nc\r\n", LineRange(1, 2)))

        // العارض قد يعطي سطراً فارغاً بعد الكتلة أو قبلها
        assertEquals(LineRange(3, 4), CommentLines.trim(doc, LineRange(3, 5)))
        assertEquals(LineRange(3, 4), CommentLines.trim(doc, LineRange(2, 5)))
        assertEquals(LineRange(8, 9), CommentLines.trim(doc, LineRange(8, 30)))
        assertNull(CommentLines.trim(doc, LineRange(2, 2)))
        assertEquals("3-4", LineRange(3, 4).toString())
        assertEquals("6", LineRange(6, 6).toString())
    }

    @Test
    fun linesMoveWithTheTextAroundThem() {
        val range = LineRange(6, 6) // الفقرة الثانية
        assertEquals(range, CommentLines.map(doc, doc, range))

        // سطران أُضيفا قبلها
        val added = doc.replace("# عنوان\n", "# عنوان\n\nمقدمة جديدة\n")
        assertEquals(LineRange(8, 8), CommentLines.map(doc, added, range))
        assertEquals("الفقرة الثانية", CommentLines.source(added, CommentLines.map(doc, added, range)!!))

        // الفقرة الأولى حُذفت
        val removed = doc.replace("الفقرة الأولى\nتكملتها\n\n", "")
        assertEquals(LineRange(3, 3), CommentLines.map(doc, removed, range))

        // تغيير بعدها لا يحرّكها
        val after = doc.replace("- بند ب", "- بند ب معدّل\n- بند ج")
        assertEquals(range, CommentLines.map(doc, after, range))

        // تغيير قبلها بعدد الأسطر نفسه
        val edited = doc.replace("تكملتها", "تكملة أخرى")
        assertEquals(range, CommentLines.map(doc, edited, range))
    }

    @Test
    fun changedLinesAreOutdated() {
        // السطر نفسه تغيّر
        assertNull(CommentLines.map(doc, doc.replace("الفقرة الثانية", "الفقرة الثانية معدّلة"), LineRange(6, 6)))
        // حُذف
        assertNull(CommentLines.map(doc, doc.replace("الفقرة الثانية\n\n", ""), LineRange(6, 6)))
        // سطر من مدى متعدد الأسطر تغيّر
        assertNull(CommentLines.map(doc, doc.replace("تكملتها", "تكملة أخرى"), LineRange(3, 4)))
        // سطر أُدخل وسط المدى
        assertNull(CommentLines.map(doc, doc.replace("الفقرة الأولى\n", "الفقرة الأولى\nسطر دخيل\n"), LineRange(3, 4)))
        // المدى خارج الملف القديم
        assertNull(CommentLines.map(doc, doc, LineRange(9, 12)))
        assertNull(CommentLines.map("a\n", "a\nb\n", LineRange(2, 3)))
    }

    @Test
    fun insertionsAtTheEdgesKeepTheRange() {
        val range = LineRange(3, 4)
        // إدراج قبل أول سطر في المدى مباشرة: يزيحه
        val before = doc.replace("الفقرة الأولى\n", "سطر قبلها\nالفقرة الأولى\n")
        assertEquals(LineRange(4, 5), CommentLines.map(doc, before, range))
        // إدراج بعد آخر سطر فيه مباشرة: لا يمسّه
        val afterEnd = doc.replace("تكملتها\n", "تكملتها\nسطر بعدها\n")
        assertEquals(range, CommentLines.map(doc, afterEnd, range))
    }

    @Test
    fun commentsArePlacedOnTheViewedVersion() {
        val a = "a".repeat(40)
        val b = "b".repeat(40)
        val gone = "c".repeat(40)
        val newer = doc.replace("# عنوان\n", "# عنوان\n\nمقدمة جديدة\n").replace("- بند ب", "- بند ب معدّل")
        val texts = mapOf(a to doc, b to newer)
        val reads = ArrayList<String>()
        val read = { commit: String -> reads.add(commit); texts[commit] }
        val list = listOf(
            comment("moved"), // السطور 3-4 على a
            comment("changed", 9, 9), // «بند ب» تغيّر في b
            comment("lost").copy(commit = gone), // نسخته لم تعد موجودة محلياً
            comment("native", 5, 6).copy(commit = b), // كُتب على b نفسها
        )

        val onB = CommentPlacement.place(list, b, read)
        assertEquals(listOf("moved" to LineRange(5, 6), "native" to LineRange(5, 6)), onB.map { it.comment.id to it.range })
        // كل نسخة تُقرأ مرة واحدة مهما كثرت التعليقات
        assertEquals(reads.size, reads.toSet().size)

        val onA = CommentPlacement.place(list, a, read)
        assertEquals(listOf("moved" to LineRange(3, 4), "changed" to LineRange(9, 9), "native" to LineRange(3, 4)), onA.map { it.comment.id to it.range })

        // قراءة تفشل (commit غير موجود في نسخة سطحية) لا تُسقط الباقي
        val failing = CommentPlacement.place(list, b) { c -> if (c == gone) error("missing object") else texts[c] }
        assertEquals(2, failing.size)
    }
}
