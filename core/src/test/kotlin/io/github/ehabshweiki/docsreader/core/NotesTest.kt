package io.github.ehabshweiki.docsreader.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class NotesTest {
    // النسختان نفسهما في فحص العارض (tools/viewer-check.mjs، docs/notes.md)
    private val old = listOf(
        "# ملاحظات", //                                                   1
        "", //                                                            2
        "فقرة ثابتة فيها كلمة مهمة وكلمة مهمة أخرى.", //                  3
        "", //                                                            4
        "فقرة ستتغيّر: النص القديم هنا، والعبارة الباقية فيها.", //        5
        "", //                                                            6
        "فقرة ستُحذف كلها مع عبارتها الخاصة.", //                         7
        "", //                                                            8
        "فقرة أخيرة.", //                                                 9
    ).joinToString("\n") + "\n"
    private val new = listOf(
        "# ملاحظات", //                                                   1
        "", //                                                            2
        "سطر جديد في الأعلى.", //                                         3
        "", //                                                            4
        "فقرة ثابتة فيها كلمة مهمة وكلمة مهمة أخرى.", //                  5
        "", //                                                            6
        "فقرة تغيّرت: النص الجديد هنا، والعبارة الباقية فيها.", //         7
        "", //                                                            8
        "فقرة أخيرة.", //                                                 9
    ).joinToString("\n") + "\n"

    private val oldCommit = "a".repeat(40)
    private val newCommit = "b".repeat(40)

    private fun note(id: String, line: Int, phrase: String, occurrence: Int = 0, commit: String = oldCommit) = Note(
        id = id, repoId = "r1", path = "docs/notes.md", commit = commit, line = line, lineEnd = line,
        phrase = phrase, occurrence = occurrence, context = old.lines()[line - 1], body = "ملاحظة $id", createdAt = 1_700_000_000_000,
    )

    @Test
    fun anElementThatDidNotChangeIsFollowedWhereverItMoved() {
        assertEquals(NoteFollow.Same(LineRange(5, 5)), NoteTracking.follow(old, new, LineRange(3, 3)))
        assertEquals(NoteFollow.Same(LineRange(9, 9)), NoteTracking.follow(old, new, LineRange(9, 9)))
        assertEquals(NoteFollow.Same(LineRange(3, 3)), NoteTracking.follow(old, old, LineRange(3, 3)))
    }

    @Test
    fun aChangedElementGivesTheLinesThatTookItsPlace() {
        // السطر 5 القديم صار السطر 7: من 6 إلى 7 بترقيم يبدأ من 0 ونهاية خارجة
        assertEquals(NoteFollow.Changed(6, 7), NoteTracking.follow(old, new, LineRange(5, 5)))
    }

    @Test
    fun aDeletedElementGivesThePlaceBetweenTwoLines() {
        // يُقرأ تغييراً واحداً مع الفقرة التي قبلها: مداه الفقرة التي تغيّرت، ولا يبلغ الفقرة الأخيرة.
        // العارض لا يجد العبارة فيها، فيضع علامة صغيرة
        assertEquals(NoteFollow.Changed(6, 7), NoteTracking.follow(old, new, LineRange(7, 7)))
        // وحده: موضعه بين سطرين
        assertEquals(NoteFollow.Changed(2, 2), NoteTracking.follow("أ\n\nيُحذف\n\nب\n", "أ\n\nب\n", LineRange(3, 3)))
    }

    @Test
    fun linesAddedBesideTheNotedLinesKeepThemAndALineInsideChangesThem() {
        val a = "أ\n\nفقرة\n\nب\n"
        // الفقرة صار لها سطر ثانٍ، أو سطر قبلها: سطر العبارة كما هو (والعارض يرى أن نص العنصر تغيّر)
        assertEquals(NoteFollow.Same(LineRange(3, 3)), NoteTracking.follow(a, "أ\n\nفقرة\nوتكملتها\n\nب\n", LineRange(3, 3)))
        assertEquals(NoteFollow.Same(LineRange(4, 4)), NoteTracking.follow(a, "أ\n\nمقدّمة\nفقرة\n\nب\n", LineRange(3, 3)))
        // سطر أُدرج داخل عنصر من سطرين: يُبحث في السطور الثلاثة
        assertEquals(NoteFollow.Changed(2, 5), NoteTracking.follow("أ\n\nس1\nس2\n\nب\n", "أ\n\nس1\nجديد\nس2\n\nب\n", LineRange(3, 4)))
    }

    @Test
    fun linesOutsideTheOldFileAreNotFollowed() {
        assertNull(NoteTracking.follow(old, new, LineRange(20, 21)))
    }

    @Test
    fun placementReadsEachVersionOnceAndKeepsNotesOfTheShownOne() {
        val reads = mutableListOf<String>()
        val notes = listOf(
            note("n1", 3, "كلمة مهمة", occurrence = 1),
            note("n2", 5, "والعبارة الباقية فيها"),
            note("n3", 7, "عبارتها الخاصة"),
            note("n4", 7, "سطر جديد", commit = newCommit).copy(line = 3, lineEnd = 3),
            note("n5", 3, "مفقود", commit = "c".repeat(40)),
        )
        val placed = NotePlacement.place(notes, newCommit) { c ->
            reads += c
            when (c) {
                oldCommit -> old
                newCommit -> new
                else -> null
            }
        }
        assertEquals(notes, placed.map { it.note })
        assertEquals(NoteFollow.Same(LineRange(5, 5)), placed[0].follow)
        assertEquals(NoteFollow.Changed(6, 7), placed[1].follow)
        assertEquals(NoteFollow.Changed(6, 7), placed[2].follow)
        // المكتوبة على النسخة المعروضة لا تُقارَن
        assertEquals(NoteFollow.Same(LineRange(3, 3)), placed[3].follow)
        // نسختها غير موجودة: لا يُعرف موضعها
        assertNull(placed[4].follow)
        assertEquals(listOf(oldCommit, newCommit, "c".repeat(40)), reads)
    }

    @Test
    fun aNoteOnSeveralPhrasesPlacesEachFromItsOwnVersion() {
        // عبارتان على النسخة القديمة، وثالثة أُضيفت وهي معروضة على الجديدة
        val base = note("n1", 3, "كلمة مهمة")
        val n = base.withParts(
            listOf(
                base.parts[0],
                NotePart(5, 5, "والعبارة الباقية فيها", context = old.lines()[4], commit = oldCommit),
                NotePart(3, 3, "سطر جديد", context = new.lines()[2], commit = newCommit),
            ),
        )
        assertEquals(oldCommit, n.commit)
        // نسخة العبارة الثانية هي نسخة الملاحظة فلا تُكتب مرتين، والثالثة نسختها معها
        assertEquals(listOf(null, newCommit), n.more.map { it.commit })
        assertEquals(listOf(oldCommit, oldCommit, newCommit), n.parts.map { it.commit })
        val placed = NotePlacement.place(listOf(n), newCommit) { c -> if (c == oldCommit) old else if (c == newCommit) new else null }.single()
        assertEquals(
            listOf(NoteFollow.Same(LineRange(5, 5)), NoteFollow.Changed(6, 7), NoteFollow.Same(LineRange(3, 3))),
            placed.follows,
        )
        assertEquals(placed.follows[0], placed.follow)
    }

    @Test
    fun removingTheFirstPhraseMovesTheNoteToTheNextOne() {
        val base = note("n1", 3, "كلمة مهمة")
        val n = base.withParts(listOf(base.parts[0], NotePart(3, 3, "سطر جديد", context = "سطر جديد في الأعلى.", commit = newCommit)))
        val rest = n.withParts(n.parts.drop(1))
        assertEquals(newCommit, rest.commit)
        assertEquals("سطر جديد", rest.phrase)
        assertEquals(emptyList<NotePart>(), rest.more)
        assertEquals(n.createdAt, rest.createdAt)
    }

    @Test
    fun aNewNoteTakesItsPhrasesInOrderUnderOneDate() {
        val first = NoteSelection(3, 3, "كلمة مهمة", 1, old.lines()[2]).toPart(oldCommit)
        val second = NoteSelection(9, 9, "فقرة أخيرة", 0, "فقرة أخيرة.").toPart(newCommit)
        val n = Note.create("n9", "r1", "docs/notes.md", listOf(first, second), "  نصها  ", 42L)
        assertEquals(oldCommit, n.commit)
        assertEquals("نصها", n.body)
        assertEquals(42L, n.createdAt)
        assertEquals(42L, n.updatedAt)
        assertEquals(listOf(first, second), n.parts)
        // الثانية من نسخة أخرى: تبقى نسختها معها
        assertEquals(newCommit, n.more.single().commit)
    }

    @Test
    fun aSelectionIsReadFromTheViewersMessageOrIsNothing() {
        val msg = buildJsonObject {
            put("type", "noteSelect"); put("line", 5); put("lineEnd", 6); put("phrase", "العبارة الباقية")
            put("occurrence", 2); put("context", "فقرة")
        }
        val sel = NoteSelection.of(msg)!!
        assertEquals(NoteSelection(5, 6, "العبارة الباقية", 2, "فقرة"), sel)
        assertTrue(sel.sameAs(sel.toPart(oldCommit)))
        assertFalse(sel.sameAs(sel.toPart(oldCommit).copy(occurrence = 0)))
        // زال التحديد: الرسالة بلا عبارة
        assertNull(NoteSelection.of(buildJsonObject { put("type", "noteSelect") }))
        assertNull(NoteSelection.of(buildJsonObject { put("line", 3); put("lineEnd", 2); put("phrase", "س") }))
        assertNull(NoteSelection.of(buildJsonObject { put("line", 3); put("lineEnd", 3); put("phrase", "  ") }))
    }

    @Test
    fun theViewerGetsEachPhraseWithItsPlaceOrWhatReplacedIt() {
        val two = note("n2", 3, "كلمة مهمة").let { it.withParts(it.parts + NotePart(5, 5, "النص القديم هنا", context = old.lines()[4])) }
        val placed = NotePlacement.place(listOf(two, note("n3", 7, "عبارتها الخاصة", commit = "c".repeat(40))), newCommit) { c ->
            when (c) {
                oldCommit -> old
                newCommit -> new
                else -> null
            }
        }
        val list = NotePlacement.viewerList(placed).map { it.jsonObject }
        assertEquals(3, list.size)
        fun int(o: JsonObject, k: String) = o[k]?.jsonPrimitive?.intOrNull
        // الأولى بقيت كما هي وتحرّكت سطرين
        assertEquals("n2", list[0]["id"]?.jsonPrimitive?.content)
        assertEquals(listOf(0, 2, 5, 5), listOf(int(list[0], "part"), int(list[0], "parts"), int(list[0], "line"), int(list[0], "lineEnd")))
        // الثانية تغيّر عنصرها: يبحث العارض فيما حلّ محله
        assertEquals(listOf(1, 2), listOf(int(list[1], "part"), int(list[1], "parts")))
        assertEquals(listOf(6, 7), listOf(int(list[1], "from"), int(list[1], "to")))
        assertNull(list[1]["line"])
        // نسختها غير موجودة: لا سطور ولا مدى
        assertEquals("عبارتها الخاصة", list[2]["phrase"]?.jsonPrimitive?.content)
        assertNull(list[2]["line"])
        assertNull(list[2]["from"])
    }

    @Test
    fun storeKeepsNotesAcrossInstancesAndABrokenFileIsKeptAside() {
        val dir = Files.createTempDirectory("notes").toFile()
        try {
            val file = File(dir, "notes.json")
            assertEquals(emptyList<Note>(), NoteStore(file).load())
            val two = note("n2", 5, "والعبارة الباقية فيها").let { it.withParts(it.parts + NotePart(9, 9, "فقرة أخيرة", context = "فقرة أخيرة.")) }
            val list = listOf(note("n1", 3, "كلمة مهمة", occurrence = 1), two)
            NoteStore(file).save(list)
            assertEquals(list, NoteStore(file).load())
            // ملف كُتب قبل العبارات المتعددة يُقرأ كما هو: عبارة واحدة
            file.writeText(file.readText().replace(Regex(""","more":\[[^\]]*\]"""), ""))
            assertEquals(listOf(list[0], two.copy(more = emptyList())), NoteStore(file).load())
            file.writeText("{ليس JSON")
            assertEquals(emptyList<Note>(), NoteStore(file).load())
            assertEquals("{ليس JSON", File(dir, "notes.json.broken").readText())
        } finally {
            dir.deleteRecursively()
        }
    }
}
