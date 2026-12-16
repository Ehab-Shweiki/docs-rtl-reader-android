package io.github.ehabshweiki.docsreader.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PathPartsTest {
    @Test
    fun theCopiedPathStartsWithTheRepositoryAndStopsAtThePressedPart() {
        val path = "docs/adr/0001-native-shell.md"
        assertEquals("repo/docs", PathParts.copyText("repo", path, 0))
        assertEquals("repo/docs/adr", PathParts.copyText("repo", path, 1))
        assertEquals("repo/$path", PathParts.copyText("repo", path, 2))
    }

    @Test
    fun theRootCopiesTheRepositoryNameShownOnItsButton() {
        assertEquals("docs-rtl-reader", PathParts.copyText("docs-rtl-reader", "docs/adr", -1))
        assertEquals("docs-rtl-reader", PathParts.copyText("docs-rtl-reader", "", -1))
    }

    @Test
    fun anIndexPastTheEndGivesTheWholePathAndTheRootPathIsEmpty() {
        assertEquals("repo/docs/adr", PathParts.copyText("repo", "docs/adr", 9))
        assertEquals("repo", PathParts.copyText("repo", "", 0))
        assertEquals(emptyList<String>(), PathParts.split(""))
        assertEquals(listOf("a", "b"), PathParts.split("a/b"))
    }

    @Test
    fun arabicAndSpacedNamesAreKeptAsTheyAre() {
        assertEquals("repo/دليل/ملفات المستخدم", PathParts.copyText("repo", "دليل/ملفات المستخدم/شرح.md", 1))
    }

    @Test
    fun aCopiedPathStartsWithItsRepository() {
        assertEquals("handbook/docs/guide.md", PathParts.withRepo("handbook", "docs/guide.md"))
        assertEquals("handbook", PathParts.withRepo("handbook", ""))
    }
}
