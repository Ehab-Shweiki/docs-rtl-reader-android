package io.github.ehabshweiki.docsreader.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File

/**
 * لوحة يُغيَّر عرضها بسحب حدّها: عرضها الافتراضي وأقله وأكثره (بوحدة dp). [atStart]: في أول الصف (الشريط
 * الجانبي، على اليمين في العربية)، فيكبر بسحب حدّه نحو آخر الصف؛ والبقية في آخره، فتكبر بسحبه نحو أوله.
 */
enum class Panel(val key: String, val default: Float, val min: Float, val max: Float, val atStart: Boolean = false) {
    SIDEBAR("sidebar", 320f, 220f, 640f, atStart = true),
    HISTORY("history", 340f, 260f, 720f),
    COMMENT("comment", 380f, 300f, 760f),
    NOTES("notes", 360f, 280f, 760f),
    REPLY("reply", 380f, 300f, 760f),
}

/**
 * مقاسات الواجهة على هذا الجهاز: عرض كل لوحة، وحجم النافذة وهل كانت مكبَّرة. تُحفظ في `layout.json` بجانب
 * `state.json`، لا فيه: ملف الحالة يشترك فيه أندرويد، والمقاسات تخصّ الشاشة.
 */
data class DesktopLayout(
    val widths: Map<String, Float> = emptyMap(),
    val windowWidth: Float? = null,
    val windowHeight: Float? = null,
    val maximized: Boolean = false,
) {
    /** عرض اللوحة: المحفوظ، أو الافتراضي، في حدودها. */
    fun width(panel: Panel): Float = (widths[panel.key] ?: panel.default).coerceIn(panel.min, panel.max)

    fun withWidth(panel: Panel, width: Float): DesktopLayout = copy(widths = widths + (panel.key to width.coerceIn(panel.min, panel.max)))

    /**
     * العرض بعد سحب الحدّ [dx] (بوحدة dp كما تحرّك المؤشر على الشاشة، موجباً إلى اليمين) و[rtl] اتجاه الصف.
     * اللوحة التي في أول الصف تكبر بالسحب نحو آخره، والتي في آخره تكبر بالسحب نحو أوله.
     */
    fun dragged(panel: Panel, dx: Float, rtl: Boolean): DesktopLayout {
        val towardEnd = if (rtl) -dx else dx
        return withWidth(panel, width(panel) + if (panel.atStart) towardEnd else -towardEnd)
    }

    fun withWindow(width: Float, height: Float, maximized: Boolean): DesktopLayout =
        // النافذة المكبَّرة تبقى بحجمها قبل التكبير، فتعود إليه
        if (maximized) copy(maximized = true) else copy(windowWidth = width, windowHeight = height, maximized = false)

    companion object {
        /** أقل عرض للعارض بين اللوحتين: لا تأكله لوحة كبرت ونافذة صغرت. */
        const val MIN_VIEWER = 360f
        const val WINDOW_WIDTH = 1280f
        const val WINDOW_HEIGHT = 840f
        private const val MIN_WINDOW = 480f

        /**
         * عرضا الشريط الجانبي واللوحة الجانبية ([side]، أو 0 إن لم تكن) كما يُرسمان في صف عرضه [total]:
         * المحفوظان، ثم يضيقان (اللوحة الجانبية أولاً) حتى يبقى للعارض [MIN_VIEWER]، ولا تحت أقلّهما.
         */
        fun fit(sidebar: Float, sidebarMin: Float, side: Float, sideMin: Float, total: Float): Pair<Float, Float> {
            var s = sidebar
            var p = side
            val over = s + p + MIN_VIEWER - total
            if (over > 0 && p > 0) p = (p - over).coerceAtLeast(sideMin)
            val over2 = s + p + MIN_VIEWER - total
            if (over2 > 0) s = (s - over2).coerceAtLeast(sidebarMin)
            return s to p
        }

        private val json = Json { ignoreUnknownKeys = true }

        fun decode(text: String): DesktopLayout {
            val o = json.parseToJsonElement(text).jsonObject
            val widths = (o["widths"] as? JsonObject).orEmpty().mapNotNull { (k, v) ->
                (v as? JsonPrimitive)?.floatOrNull?.takeIf { it.isFinite() }?.let { k to it }
            }.toMap()
            fun size(k: String) = (o[k] as? JsonPrimitive)?.floatOrNull?.takeIf { it.isFinite() && it >= MIN_WINDOW }
            return DesktopLayout(widths, size("windowWidth"), size("windowHeight"), (o["maximized"] as? JsonPrimitive)?.booleanOrNull == true)
        }

        fun encode(l: DesktopLayout): String = buildJsonObject {
            put("widths", JsonObject(l.widths.mapValues { JsonPrimitive(it.value) }))
            l.windowWidth?.let { put("windowWidth", it) }
            l.windowHeight?.let { put("windowHeight", it) }
            put("maximized", l.maximized)
        }.toString()
    }
}

/** `layout.json`: يُقرأ عند البدء ويُكتب كتابة ذرّية؛ ملف تالف يُتجاهل فتعود المقاسات الافتراضية. */
class DesktopLayoutStore(private val file: File) {
    fun load(): DesktopLayout = runCatching { if (file.exists()) DesktopLayout.decode(file.readText()) else null }.getOrNull() ?: DesktopLayout()

    @Synchronized
    fun save(layout: DesktopLayout) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(DesktopLayout.encode(layout))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
