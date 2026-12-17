package io.github.ehabshweiki.repolens.desktop

import io.github.ehabshweiki.repolens.core.ViewSettings
import java.awt.event.KeyEvent

/** فعل يُطلب من لوحة المفاتيح، والتركيز في واجهة التطبيق أو في العارض. اسمه كما في قائمة الاختصارات (F1). */
enum class Shortcut(private val ar: String, private val en: String) {
    HELP("قائمة الاختصارات", "Keyboard shortcuts"),
    UPDATE("تحديث المستودع المختار", "Update the selected repository"),
    FOCUS_LINK("خانة رابط المستودع", "Repository link field"),
    SEARCH_NAMES("البحث بالاسم في المجلد المفتوح", "Search by name in the open folder"),
    SEARCH_TEXT("البحث في نص الملفات", "Search in file contents"),
    FIND("البحث في الملف المعروض", "Find in the displayed file"),
    NEXT_CHANGE("التغيير التالي في المقارنة", "Next change in the comparison"),
    PREV_CHANGE("التغيير السابق في المقارنة", "Previous change in the comparison"),
    BACK("رجوع", "Back"),
    FORWARD("تقدّم", "Forward"),
    UP("المجلد الأعلى", "Parent folder"),
    NEW_TAB("المعروض في تبويب جديد", "Open the current view in a new tab"),
    CLOSE_TAB("إغلاق التبويب", "Close tab"),
    NEXT_TAB("التبويب التالي", "Next tab"),
    PREV_TAB("التبويب السابق", "Previous tab"),
    HISTORY("سجلّ الملف", "File history"),
    TREE("شجرة الملفات أو قائمة المجلد", "File tree or folder list"),
    COMMENT("وضع التعليق", "Comment mode"),
    NOTE("ملاحظة على العبارة المحدَّدة", "Note on the selected text"),
    EXPORT("تصدير صفحة HTML", "Export as HTML page"),
    GITHUB("المعروض على موقع المستودع (GitHub أو GitLab أو غيرهما): الملف أو المجلد أو المقارنة", "Open on the repository's website (GitHub, GitLab, etc.): the file, folder or comparison"),
    SETTINGS("الإعدادات", "Settings"),
    ZOOM_IN("تكبير الخط", "Increase font size"),
    ZOOM_OUT("تصغير الخط", "Decrease font size"),
    ZOOM_RESET("حجم الخط الافتراضي", "Default font size");

    /** اسم الفعل بلغة الواجهة ([tr]). */
    val label: String get() = tr(ar, en)
}

/** مفتاح ([key] برمز AWT) ومعه Ctrl وShift وAlt. */
data class Chord(val key: Int, val ctrl: Boolean = false, val shift: Boolean = false, val alt: Boolean = false) {
    /** كما يُكتب في قائمة الاختصارات: ‎Ctrl+Shift+F. */
    val text: String
        get() = buildList {
            if (ctrl) add("Ctrl")
            if (alt) add("Alt")
            if (shift) add("Shift")
            add(Shortcuts.keyName(key))
        }.joinToString("+")
}

/** ربط مفتاح بفعل؛ [shown]: يُذكر في قائمة الاختصارات (البدائل المتكررة لا تُذكر). */
data class Binding(val chord: Chord, val action: Shortcut, val shown: Boolean = true)

/**
 * اختصارات التطبيق، جدولاً واحداً يقرؤه معالج مفاتيح Compose ومعالج مفاتيح Chromium معاً: فيعمل الاختصار
 * والتركيز في العارض كما يعمل في القوائم. Ctrl+Alt لا يُستعمل: هو AltGr في ويندوز، تُكتب به حروف.
 */
object Shortcuts {
    private fun ctrl(key: Int, shift: Boolean = false) = Chord(key, ctrl = true, shift = shift)
    private fun alt(key: Int) = Chord(key, alt = true)

    val table: List<Binding> = listOf(
        Binding(Chord(KeyEvent.VK_F1), Shortcut.HELP),
        Binding(Chord(KeyEvent.VK_F5), Shortcut.UPDATE),
        Binding(ctrl(KeyEvent.VK_R), Shortcut.UPDATE),
        Binding(ctrl(KeyEvent.VK_L), Shortcut.FOCUS_LINK),
        Binding(ctrl(KeyEvent.VK_P), Shortcut.SEARCH_NAMES),
        Binding(ctrl(KeyEvent.VK_F, shift = true), Shortcut.SEARCH_TEXT),
        Binding(ctrl(KeyEvent.VK_F), Shortcut.FIND),
        Binding(Chord(KeyEvent.VK_F7), Shortcut.NEXT_CHANGE),
        Binding(Chord(KeyEvent.VK_F7, shift = true), Shortcut.PREV_CHANGE),
        Binding(alt(KeyEvent.VK_LEFT), Shortcut.BACK),
        Binding(alt(KeyEvent.VK_RIGHT), Shortcut.FORWARD),
        Binding(alt(KeyEvent.VK_UP), Shortcut.UP),
        Binding(ctrl(KeyEvent.VK_T), Shortcut.NEW_TAB),
        Binding(ctrl(KeyEvent.VK_W), Shortcut.CLOSE_TAB),
        Binding(ctrl(KeyEvent.VK_F4), Shortcut.CLOSE_TAB),
        Binding(ctrl(KeyEvent.VK_TAB), Shortcut.NEXT_TAB),
        Binding(ctrl(KeyEvent.VK_PAGE_DOWN), Shortcut.NEXT_TAB),
        Binding(ctrl(KeyEvent.VK_TAB, shift = true), Shortcut.PREV_TAB),
        Binding(ctrl(KeyEvent.VK_PAGE_UP), Shortcut.PREV_TAB),
        Binding(ctrl(KeyEvent.VK_H), Shortcut.HISTORY),
        Binding(ctrl(KeyEvent.VK_E, shift = true), Shortcut.TREE),
        Binding(ctrl(KeyEvent.VK_M, shift = true), Shortcut.COMMENT),
        Binding(ctrl(KeyEvent.VK_N, shift = true), Shortcut.NOTE),
        Binding(ctrl(KeyEvent.VK_S), Shortcut.EXPORT),
        Binding(ctrl(KeyEvent.VK_G, shift = true), Shortcut.GITHUB),
        Binding(ctrl(KeyEvent.VK_COMMA), Shortcut.SETTINGS),
        Binding(ctrl(KeyEvent.VK_EQUALS), Shortcut.ZOOM_IN),
        // Ctrl و«+» في لوحة إنجليزية: Shift مع مفتاح «=»
        Binding(ctrl(KeyEvent.VK_EQUALS, shift = true), Shortcut.ZOOM_IN, shown = false),
        Binding(ctrl(KeyEvent.VK_ADD), Shortcut.ZOOM_IN),
        Binding(ctrl(KeyEvent.VK_MINUS), Shortcut.ZOOM_OUT),
        Binding(ctrl(KeyEvent.VK_SUBTRACT), Shortcut.ZOOM_OUT, shown = false),
        Binding(ctrl(KeyEvent.VK_0), Shortcut.ZOOM_RESET),
        Binding(ctrl(KeyEvent.VK_NUMPAD0), Shortcut.ZOOM_RESET, shown = false),
    )

    private val byChord = table.associate { it.chord to it.action }

    /** الفعل المربوط بالمفتاح [key] (رمز AWT) وما معه، أو null. */
    fun of(key: Int, ctrl: Boolean, shift: Boolean, alt: Boolean): Shortcut? = byChord[Chord(key, ctrl, shift, alt)]

    /**
     * ما يعالجه العارض نفسه والتركيز فيه (Ctrl+F يفتح شريط البحث، وF7 ينتقل بين التغييرات): لا يعترضه
     * معالج Chromium، فيبقى كما كان.
     */
    val viewerOwn = setOf(Shortcut.FIND, Shortcut.NEXT_CHANGE, Shortcut.PREV_CHANGE)

    /**
     * رمز المفتاح كما يعطيه Chromium (رمز ويندوز الافتراضي، في كل الأنظمة) إلى رمز AWT. يتفقان في الحروف
     * والأرقام ومفاتيح F والأسهم ولوحة الأرقام، ويختلفان في مفاتيح الرموز (VK_OEM_*).
     */
    fun fromWindows(code: Int): Int = when (code) {
        0xBB -> KeyEvent.VK_EQUALS // VK_OEM_PLUS: المفتاح «=» و«+»
        0xBC -> KeyEvent.VK_COMMA // VK_OEM_COMMA
        0xBD -> KeyEvent.VK_MINUS // VK_OEM_MINUS
        0xBE -> KeyEvent.VK_PERIOD // VK_OEM_PERIOD
        else -> code
    }

    /** اسم المفتاح في قائمة الاختصارات، بلا ترجمة النظام (لا تختلف بلغة ويندوز). */
    fun keyName(key: Int): String = when (key) {
        in KeyEvent.VK_A..KeyEvent.VK_Z, in KeyEvent.VK_0..KeyEvent.VK_9 -> key.toChar().toString()
        in KeyEvent.VK_F1..KeyEvent.VK_F12 -> "F${key - KeyEvent.VK_F1 + 1}"
        in KeyEvent.VK_NUMPAD0..KeyEvent.VK_NUMPAD9 -> "Num${key - KeyEvent.VK_NUMPAD0}"
        KeyEvent.VK_LEFT -> "←"
        KeyEvent.VK_RIGHT -> "→"
        KeyEvent.VK_UP -> "↑"
        KeyEvent.VK_DOWN -> "↓"
        KeyEvent.VK_TAB -> "Tab"
        KeyEvent.VK_PAGE_UP -> "PgUp"
        KeyEvent.VK_PAGE_DOWN -> "PgDn"
        KeyEvent.VK_COMMA -> ","
        KeyEvent.VK_EQUALS -> "="
        KeyEvent.VK_MINUS -> "-"
        KeyEvent.VK_ADD -> "Num+"
        KeyEvent.VK_SUBTRACT -> "Num-"
        else -> "#$key"
    }

    /** قائمة الاختصارات للعرض: كل فعل بترتيبه، ومفاتيحه المذكورة. */
    fun help(): List<Pair<Shortcut, List<String>>> =
        Shortcut.entries.map { s -> s to table.filter { it.action == s && it.shown }.map { it.chord.text } }

    /** حجم الخط: أصغره وأكبره كما في الإعدادات، وافتراضيه. */
    const val FONT_MIN = 12
    const val FONT_MAX = 28
    val FONT_DEFAULT = ViewSettings().fontSize
}
