package io.github.ehabshweiki.docsreader.desktop

import org.cef.misc.EventFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.event.KeyEvent

/** جدول الاختصارات الواحد: ما يقرؤه معالج Compose، وما يصل من Chromium برموز ويندوز. */
class ShortcutsTest {

    @Test
    fun theKeysThePlanNamesDoWhatItSays() {
        // Ctrl+F وCtrl+L وAlt+← وAlt+→ وF5 وCtrl+W لتبويب، كما في سطر P5.5
        assertEquals(Shortcut.FIND, Shortcuts.of(KeyEvent.VK_F, ctrl = true, shift = false, alt = false))
        assertEquals(Shortcut.FOCUS_LINK, Shortcuts.of(KeyEvent.VK_L, ctrl = true, shift = false, alt = false))
        assertEquals(Shortcut.BACK, Shortcuts.of(KeyEvent.VK_LEFT, ctrl = false, shift = false, alt = true))
        assertEquals(Shortcut.FORWARD, Shortcuts.of(KeyEvent.VK_RIGHT, ctrl = false, shift = false, alt = true))
        assertEquals(Shortcut.UPDATE, Shortcuts.of(KeyEvent.VK_F5, ctrl = false, shift = false, alt = false))
        assertEquals(Shortcut.CLOSE_TAB, Shortcuts.of(KeyEvent.VK_W, ctrl = true, shift = false, alt = false))
        // Shift يغيّر الفعل: البحث في نص الملفات، والتغيير السابق، والتبويب السابق
        assertEquals(Shortcut.SEARCH_TEXT, Shortcuts.of(KeyEvent.VK_F, ctrl = true, shift = true, alt = false))
        assertEquals(Shortcut.PREV_CHANGE, Shortcuts.of(KeyEvent.VK_F7, ctrl = false, shift = true, alt = false))
        assertEquals(Shortcut.PREV_TAB, Shortcuts.of(KeyEvent.VK_TAB, ctrl = true, shift = true, alt = false))
        // المعروض على GitHub (P4.28)
        assertEquals(Shortcut.GITHUB, Shortcuts.of(KeyEvent.VK_G, ctrl = true, shift = true, alt = false))
        // حرف بلا Ctrl يُكتب ولا يُعترض
        assertNull(Shortcuts.of(KeyEvent.VK_L, ctrl = false, shift = false, alt = false))
    }

    @Test
    fun everyKeyHasOneActionAndCtrlAltIsLeftForTyping() {
        val chords = Shortcuts.table.map { it.chord }
        assertEquals(chords.size, chords.toSet().size)
        // Ctrl+Alt هو AltGr في ويندوز: تُكتب به حروف في لوحات كثيرة
        assertTrue(chords.none { it.ctrl && it.alt })
        // كل فعل له مفتاح يُذكر في قائمة الاختصارات
        Shortcuts.help().forEach { (s, keys) -> assertTrue("$s has no shown key", keys.isNotEmpty()) }
    }

    @Test
    fun keysFromChromiumMapTheSameWayExceptWhatTheViewerHandles() {
        val ctrl = EventFlags.EVENTFLAG_CONTROL_DOWN
        // F5 وCtrl+L برمز ويندوز نفسه
        assertEquals(Shortcut.UPDATE, ChromiumViewer.shortcutOf(0x74, 0))
        assertEquals(Shortcut.FOCUS_LINK, ChromiumViewer.shortcutOf('L'.code, ctrl))
        assertEquals(Shortcut.BACK, ChromiumViewer.shortcutOf(0x25, EventFlags.EVENTFLAG_ALT_DOWN))
        // مفاتيح الرموز تختلف رموزها: VK_OEM_PLUS وVK_OEM_MINUS وVK_OEM_COMMA
        assertEquals(Shortcut.ZOOM_IN, ChromiumViewer.shortcutOf(0xBB, ctrl))
        assertEquals(Shortcut.ZOOM_IN, ChromiumViewer.shortcutOf(0xBB, ctrl or EventFlags.EVENTFLAG_SHIFT_DOWN))
        assertEquals(Shortcut.ZOOM_OUT, ChromiumViewer.shortcutOf(0xBD, ctrl))
        assertEquals(Shortcut.SETTINGS, ChromiumViewer.shortcutOf(0xBC, ctrl))
        // Ctrl+F وF7 يعالجهما العارض نفسه، فلا يُعترضان
        assertNull(ChromiumViewer.shortcutOf('F'.code, ctrl))
        assertNull(ChromiumViewer.shortcutOf(0x76, 0))
        assertNull(ChromiumViewer.shortcutOf('A'.code, 0))
    }

    @Test
    fun theHelpListWritesKeysTheSameWayOnEveryWindowsLanguage() {
        val help = Shortcuts.help().toMap()
        assertEquals(listOf("Ctrl+Shift+F"), help[Shortcut.SEARCH_TEXT])
        assertEquals(listOf("Alt+←"), help[Shortcut.BACK])
        assertEquals(listOf("F5", "Ctrl+R"), help[Shortcut.UPDATE])
        // البدائل المكررة لا تُذكر (Ctrl+Shift+= لـ «+»)
        assertFalse(help.getValue(Shortcut.ZOOM_IN).contains("Ctrl+Shift+="))
        assertEquals("Ctrl+,", Chord(KeyEvent.VK_COMMA, ctrl = true).text)
    }
}
