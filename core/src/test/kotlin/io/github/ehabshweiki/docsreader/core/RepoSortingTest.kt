package io.github.ehabshweiki.docsreader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RepoSortingTest {
    private fun repo(id: String, name: String, added: Long, opened: Long? = null) =
        RepoEntry(id, name, "https://github.com/o/$name", "main", id, addedAt = added, lastOpenedAt = opened)

    // أضيفت بالترتيب: docs (1) ثم Alpha (2) ثم beta (3) ثم Zed (4)
    private val docs = repo("d", "docs", 1, opened = 50)
    private val alpha = repo("a", "Alpha", 2, opened = 10)
    private val beta = repo("b", "beta", 3)
    private val zed = repo("z", "Zed", 4, opened = 90)
    private val all = listOf(zed, docs, beta, alpha)

    private fun names(sort: RepoSort, ascending: Boolean) = RepoSorting.sort(all, sort, ascending).map { it.name }

    @Test
    fun byDateAddedOldestFirstIsTheOrderTheListAlwaysHad() {
        assertEquals(listOf("docs", "Alpha", "beta", "Zed"), names(RepoSort.ADDED, ascending = true))
        assertEquals(listOf("Zed", "beta", "Alpha", "docs"), names(RepoSort.ADDED, ascending = false))
    }

    @Test
    fun byNameIgnoresCase() {
        // «Alpha» قبل «beta» رغم أن الحرف الكبير يسبق الصغير في الترتيب الحرفي
        assertEquals(listOf("Alpha", "beta", "docs", "Zed"), names(RepoSort.NAME, ascending = true))
        assertEquals(listOf("Zed", "docs", "beta", "Alpha"), names(RepoSort.NAME, ascending = false))
    }

    @Test
    fun byLastOpenedAMissingOpeningCountsAsTheTimeItWasAdded() {
        // beta لم تُفتح: تُعدّ مفتوحة وقت إضافتها (3)، فتقع بين Alpha (10) وبدايتها
        assertEquals(listOf("Zed", "docs", "Alpha", "beta"), names(RepoSort.OPENED, ascending = false))
        assertEquals(listOf("beta", "Alpha", "docs", "Zed"), names(RepoSort.OPENED, ascending = true))
    }

    @Test
    fun equalKeysKeepAStableOrder() {
        val a = repo("1", "same", 5)
        val b = repo("2", "same", 5)
        val c = repo("3", "Same", 4)
        assertEquals(listOf("3", "1", "2"), RepoSorting.sort(listOf(b, a, c), RepoSort.NAME, true).map { it.id })
        // التعادل يُفصل بالطريقة نفسها في الاتجاهين، فلا تقفز الأسماء المتساوية عند عكس الترتيب
        assertEquals(listOf("3", "1", "2"), RepoSorting.sort(listOf(b, a, c), RepoSort.NAME, false).map { it.id })
    }

    @Test
    fun eachSortStartsInItsOwnNaturalDirection() {
        assertTrue(RepoSorting.defaultAscending(RepoSort.ADDED))
        assertTrue(RepoSorting.defaultAscending(RepoSort.NAME))
        assertFalse(RepoSorting.defaultAscending(RepoSort.OPENED))
    }

    @Test
    fun theChoiceAndTheOpeningTimeSurviveSavingAndAnOldFileStillLoads() {
        val dir = Files.createTempDirectory("sort").toFile()
        try {
            val store = StateStore(File(dir, "state.json"))
            val state = AppState(
                repos = listOf(docs),
                settings = ViewSettings(repoSort = RepoSort.OPENED, repoSortAscending = false),
            )
            store.save(state)
            assertEquals(state, store.load())
            // ملف حالة كتبه إصدار قديم: لا lastOpenedAt ولا خيار ترتيب
            File(dir, "state.json").writeText(
                """{"repos":[{"id":"r","name":"old","url":"https://github.com/o/old","branch":"main","dirName":"r","addedAt":7}]}""",
            )
            val old = store.load()
            assertEquals(null, old.repos.single().lastOpenedAt)
            assertEquals(RepoSort.ADDED, old.settings.repoSort)
            assertTrue(old.settings.repoSortAscending)
        } finally {
            dir.deleteRecursively()
        }
    }
}
