package io.github.ehabshweiki.docsreader.desktop

import androidx.compose.ui.text.style.TextDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class BidiTest {
    @Test
    fun latinNameWithLeadingDotIsLeftToRight() {
        assertEquals(false, firstStrongIsRtl(".github"))
        assertEquals(false, firstStrongIsRtl("_config.yml"))
        assertEquals(TextDirection.Ltr, directionOf(".gitignore"))
    }

    @Test
    fun arabicNameIsRightToLeft() {
        assertEquals(true, firstStrongIsRtl("ملاحظات.md"))
        assertEquals(true, firstStrongIsRtl("01 - دليل.md"))
        assertEquals(TextDirection.Rtl, directionOf("دليل"))
    }

    @Test
    fun noStrongCharacterFollowsTheInterface() {
        assertEquals(null, firstStrongIsRtl("2026-12-14 / 01"))
        assertEquals(TextDirection.Content, directionOf("..."))
    }
}
