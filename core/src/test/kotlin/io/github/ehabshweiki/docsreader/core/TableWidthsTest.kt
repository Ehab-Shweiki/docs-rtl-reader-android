package io.github.ehabshweiki.docsreader.core

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TableWidthsTest {

    @Test
    fun aWidthIsKeptPerFileAndTableAndComesBack() {
        var s = TableWidths.set(AppState(), "r1", "docs/a.md", "v0", listOf(null, 12f, null), now = 1)
        s = TableWidths.set(s, "r1", "docs/a.md", "d0", listOf(8f), now = 2)
        assertEquals(mapOf("v0" to listOf(null, 12f, null), "d0" to listOf(8f)), TableWidths.of(s, "r1", "docs/a.md"))
        assertEquals(emptyMap<String, List<Float?>>(), TableWidths.of(s, "r1", "docs/b.md"))
        assertEquals(2L, s.tableWidths.values.single().at)
    }

    @Test
    fun anEmptyRowClearsTheTableAndAFileWithNoTableIsDropped() {
        var s = TableWidths.set(AppState(), "r1", "a.md", "v0", listOf(10f), now = 1)
        s = TableWidths.set(s, "r1", "a.md", "v0", listOf(null, null), now = 2)
        assertTrue(s.tableWidths.isEmpty())
        s = TableWidths.set(s, "r1", "a.md", "v1", emptyList(), now = 3)
        assertTrue(s.tableWidths.isEmpty())
    }

    @Test
    fun whatTheViewerSendsIsCheckedAndBounded() {
        assertNull("unknown key", TableWidths.clean("x0", listOf(10f)))
        assertNull("too many columns", TableWidths.clean("v0", List(65) { 1f }))
        assertEquals(listOf(0.5f, 200f, null), TableWidths.clean("v12", listOf(0.1f, 5000f, Float.NaN)))
        val s = TableWidths.set(AppState(), "r1", "a.md", "../v0", listOf(10f), now = 1)
        assertTrue(s.tableWidths.isEmpty())
    }

    @Test
    fun theOldestFilesAreDroppedOverTheLimit() {
        var s = AppState()
        for (i in 0..TableWidths.MAX_FILES) s = TableWidths.set(s, "r1", "f$i.md", "v0", listOf(10f), now = i.toLong())
        assertEquals(TableWidths.MAX_FILES, s.tableWidths.size)
        assertEquals("the oldest went", emptyMap<String, List<Float?>>(), TableWidths.of(s, "r1", "f0.md"))
        assertEquals(mapOf("v0" to listOf<Float?>(10f)), TableWidths.of(s, "r1", "f${TableWidths.MAX_FILES}.md"))
    }

    @Test
    fun anOldStateFileLoadsWithTheDefaultsAndTheNewFieldsRoundTrip() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
        val old = json.decodeFromString(AppState.serializer(), """{"settings":{"fontSize":18}}""")
        assertEquals(TableFit.SCREEN, old.settings.tableFit)
        assertEquals(DiffLayout.AUTO, old.settings.diffLayout)
        assertEquals(SearchOptions(), old.settings.searchOptions)
        assertEquals(1.5f, old.settings.tableFactor, 0f)
        assertTrue(old.tableWidths.isEmpty())
        val s = TableWidths.set(old.copy(settings = old.settings.copy(tableFit = TableFit.FACTOR, tableFactor = 2f, searchOptions = SearchOptions(regex = true, matchCase = true))), "r1", "a.md", "v0", listOf(null, 9.5f), now = 5)
        val back = json.decodeFromString(AppState.serializer(), json.encodeToString(AppState.serializer(), s))
        assertEquals(s, back)
    }
}
