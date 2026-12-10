package io.github.ehabshweiki.docsreader.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PathPartsTest {
    @Test
    fun theCopiedPathStopsAtThePressedPartAndDropsWhatFollows() {
        val path = "docs/adr/0001-native-shell.md"
        assertEquals("docs", PathParts.copyText("repo", path, 0))
        assertEquals("docs/adr", PathParts.copyText("repo", path, 1))
        assertEquals(path, PathParts.copyText("repo", path, 2))
    }

    @Test
    fun theRootCopiesTheRepositoryNameShownOnItsButton() {
        assertEquals("docs-rtl-reader", PathParts.copyText("docs-rtl-reader", "docs/adr", -1))
        assertEquals("docs-rtl-reader", PathParts.copyText("docs-rtl-reader", "", -1))
    }

    @Test
    fun anIndexPastTheEndGivesTheWholePathAndTheRootPathIsEmpty() {
        assertEquals("docs/adr", PathParts.copyText("repo", "docs/adr", 9))
        assertEquals("", PathParts.copyText("repo", "", 0))
        assertEquals(emptyList<String>(), PathParts.split(""))
        assertEquals(listOf("a", "b"), PathParts.split("a/b"))
    }

    @Test
    fun arabicAndSpacedNamesAreKeptAsTheyAre() {
        assertEquals("دليل/ملفات المستخدم", PathParts.copyText("repo", "دليل/ملفات المستخدم/شرح.md", 1))
    }
}
