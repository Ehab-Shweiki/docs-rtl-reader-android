package io.github.ehabshweiki.docsreader.core

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RepoFoldersTest {
    private fun repo(id: String, added: Long, opened: Long? = null, folder: String? = null, unseen: Boolean = false) = RepoEntry(
        id, id, "https://github.com/o/$id", "main", id, addedAt = added, lastOpenedAt = opened, folder = folder,
        lastUpdate = if (unseen) UpdateRecord("main", "a", "b", 1, 2, unseen = true) else null,
    )

    private fun names(list: HomeList) = list.folders.map { "[${it.folder.name}]" } + list.repos.map { it.name }

    @Test
    fun aFolderIsCreatedOnceByNameAndAnEmptyNameCreatesNothing() {
        var s = AppState(repos = listOf(repo("a", 1)))
        val (one, id) = RepoFolders.create(s, "f1", "  عمل   يومي ", 10)
        s = one
        assertEquals("f1", id)
        assertEquals("عمل يومي", s.folders.single().name)
        // الاسم نفسه (بمسافات أخرى) يعيد المجلد الموجود
        val (same, again) = RepoFolders.create(s, "f2", "عمل يومي", 11)
        assertEquals("f1", again)
        assertEquals(s, same)
        val (none, nid) = RepoFolders.create(s, "f3", "   ", 12)
        assertNull(nid)
        assertEquals(s, none)
        // حالة الأحرف لا تفرق بين اسمين
        s = RepoFolders.create(s, "f4", "Docs", 13).first
        assertEquals("f4", RepoFolders.create(s, "f5", "docs", 14).second)
    }

    @Test
    fun renameIgnoresAnEmptyNameAndANameAnotherFolderHas() {
        var s = AppState()
        s = RepoFolders.create(s, "f1", "أ", 1).first
        s = RepoFolders.create(s, "f2", "ب", 2).first
        assertEquals(s, RepoFolders.rename(s, "f1", " "))
        assertEquals(s, RepoFolders.rename(s, "f1", "ب"))
        s = RepoFolders.rename(s, "f1", "ج")
        assertEquals(listOf("ج", "ب"), s.folders.map { it.name })
        // اسمه نفسه بحالة أحرف أخرى مسموح
        s = RepoFolders.create(s, "f3", "docs", 3).first
        assertEquals("Docs", RepoFolders.rename(s, "f3", "Docs").folders.last().name)
    }

    @Test
    fun movingAndRemovingAFolderNeverRemovesARepository() {
        var s = AppState(repos = listOf(repo("a", 1), repo("b", 2)))
        s = RepoFolders.create(s, "f1", "مجلد", 5).first
        s = RepoFolders.move(s, "a", "f1")
        assertEquals("f1", s.repo("a")?.folder)
        // لا نقل إلى مجلد غير موجود
        assertEquals(s, RepoFolders.move(s, "b", "nope"))
        s = RepoFolders.delete(s, "f1")
        assertTrue(s.folders.isEmpty())
        assertEquals(listOf("a", "b"), s.repos.map { it.id })
        assertNull(s.repo("a")?.folder)
        s = RepoFolders.create(s, "f2", "آخر", 6).first
        s = RepoFolders.move(s, "b", "f2")
        assertEquals(null, RepoFolders.move(s, "b", null).repo("b")?.folder)
    }

    @Test
    fun theTopLevelShowsFoldersThenTheRepositoriesOutsideThem() {
        var s = AppState(
            repos = listOf(
                repo("a", 1, opened = 50, folder = "f1"),
                repo("b", 2, folder = "f1", unseen = true),
                repo("c", 3, opened = 40),
                repo("d", 4, folder = "lost"),
            ),
            folders = listOf(RepoFolder("f1", "Zeta", 20), RepoFolder("f2", "alpha", 10)),
        )
        // مستودع في مجلد لم يعد موجوداً يظهر في المستوى الأعلى
        assertEquals(listOf("[alpha]", "[Zeta]", "c", "d"), names(RepoFolders.list(s, null, RepoSort.ADDED, true)))
        assertEquals(listOf("[alpha]", "[Zeta]", "c", "d"), names(RepoFolders.list(s, null, RepoSort.NAME, true)))
        assertEquals(listOf("[Zeta]", "[alpha]", "d", "c"), names(RepoFolders.list(s, null, RepoSort.NAME, false)))
        // آخر فتح للمجلد هو أحدث مستودع فُتح فيه؛ مجلد فارغ يُعدّ بوقت إنشائه
        assertEquals(listOf("[Zeta]", "[alpha]", "c", "d"), names(RepoFolders.list(s, null, RepoSort.OPENED, false)))
        val zeta = RepoFolders.list(s, null, RepoSort.ADDED, true).folders.last()
        assertEquals(2, zeta.repos)
        assertEquals(1, zeta.unseen)
        assertEquals(50L, zeta.lastOpenedAt)
        // داخل مجلد: مستودعاته وحدها، بالترتيب المختار، بلا مجلدات
        assertEquals(listOf("b", "a"), names(RepoFolders.list(s, "f1", RepoSort.ADDED, false)))
        assertEquals(emptyList<String>(), names(RepoFolders.list(s, "f2", RepoSort.ADDED, true)))
        // مجلد غير معروف يعرض المستوى الأعلى
        s = RepoFolders.delete(s, "f1")
        assertEquals(listOf("[alpha]", "a", "b", "c", "d"), names(RepoFolders.list(s, "f1", RepoSort.ADDED, true)))
    }

    @Test
    fun foldersSurviveSavingAndAnOldStateLoadsWithNone() {
        val dir = Files.createTempDirectory("folders").toFile()
        try {
            val store = StateStore(File(dir, "state.json"))
            val state = AppState(
                repos = listOf(repo("a", 1, folder = "f1")),
                folders = listOf(RepoFolder("f1", "مجلد", 3)),
                workspace = Workspace().open(Tab.new("t", Location.Home).push(Location.Folder("f1"))),
            )
            store.save(state)
            assertEquals(state, store.load())
            File(dir, "state.json").writeText(
                """{"repos":[{"id":"r","name":"old","url":"https://github.com/o/old","branch":"main","dirName":"r","addedAt":7}]}""",
            )
            val old = store.load()
            assertTrue(old.folders.isEmpty())
            assertNull(old.repos.single().folder)
            val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
            assertEquals(
                """{"type":"folder","folderId":"f1"}""",
                json.encodeToString(Location.serializer(), Location.Folder("f1")),
            )
        } finally {
            dir.deleteRecursively()
        }
    }
}
