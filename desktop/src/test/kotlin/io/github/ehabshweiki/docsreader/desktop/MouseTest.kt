package io.github.ehabshweiki.docsreader.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.ehabshweiki.docsreader.core.Location
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** النقر الأيمن وسحب حدود اللوحات (P5.5): أفعال قائمة الرابط، ومقاسات اللوحات وحفظها، واتجاه السحب. */
class MouseTest {
    private val tmp: File = Files.createTempDirectory("desktop-mouse").toFile()

    @After
    fun tearDown() {
        tmp.deleteRecursively()
    }

    @Test
    fun aLinkMenuOffersWhatFitsWhereItLeads() {
        val file = Location.File("r", "docs/guide.md")
        assertEquals(
            listOf(LinkAction.OPEN, LinkAction.NEW_TAB, LinkAction.COMPARE, LinkAction.COPY_PATH),
            LinkAction.of(file, url = null, fileShown = true),
        )
        // المعروض مقارنة أو Issue: لا يقارَن به
        assertEquals(listOf(LinkAction.OPEN, LinkAction.NEW_TAB, LinkAction.COPY_PATH), LinkAction.of(file, url = null, fileShown = false))
        assertEquals(listOf(LinkAction.OPEN, LinkAction.COPY_PATH), LinkAction.of(Location.Dir("r", "docs"), url = null, fileShown = true))
        // صفحة خارجية، وIssue في المستودع نفسه (يُفتح في التطبيق وفي المتصفح)
        assertEquals(listOf(LinkAction.BROWSER, LinkAction.COPY_LINK), LinkAction.of(null, "https://example.com/a", fileShown = true))
        assertEquals(
            listOf(LinkAction.OPEN, LinkAction.NEW_TAB, LinkAction.BROWSER, LinkAction.COPY_LINK),
            LinkAction.of(Location.Issue("r", 7), "https://github.com/o/r/issues/7", fileShown = true),
        )
    }

    @Test
    fun panelWidthsStayInTheirBoundsAndFollowTheDragInRightToLeft() {
        val l = DesktopLayout()
        assertEquals(320f, l.width(Panel.SIDEBAR))
        assertEquals(340f, l.width(Panel.HISTORY))
        // في العربية الشريط الجانبي على اليمين: سحب حدّه إلى اليسار (نحو العارض) يوسّعه
        assertEquals(370f, l.dragged(Panel.SIDEBAR, dx = -50f, rtl = true).width(Panel.SIDEBAR))
        // ولوحة السجلّ على اليسار: سحب حدّها إلى اليمين (نحو العارض) يوسّعها
        assertEquals(390f, l.dragged(Panel.HISTORY, dx = 50f, rtl = true).width(Panel.HISTORY))
        // ومن اليسار إلى اليمين بالعكس
        assertEquals(370f, l.dragged(Panel.SIDEBAR, dx = 50f, rtl = false).width(Panel.SIDEBAR))
        // لا تحت أقلّها ولا فوق أكثرها
        assertEquals(Panel.SIDEBAR.min, l.dragged(Panel.SIDEBAR, dx = 1000f, rtl = true).width(Panel.SIDEBAR))
        assertEquals(Panel.HISTORY.max, l.dragged(Panel.HISTORY, dx = 5000f, rtl = true).width(Panel.HISTORY))
    }

    @Test
    fun aNarrowWindowShrinksTheSidePanelFirstAndKeepsRoomForTheViewer() {
        // يتّسع الجميع: كما حُفظ
        assertEquals(320f to 340f, DesktopLayout.fit(320f, 220f, 340f, 260f, 1400f))
        // 320 + 340 + 360 = 1020 > 960: اللوحة الجانبية تضيق أولاً
        assertEquals(320f to 280f, DesktopLayout.fit(320f, 220f, 340f, 260f, 960f))
        // ثم الشريط الجانبي، ولا تحت أقلّهما
        assertEquals(240f to 260f, DesktopLayout.fit(320f, 220f, 340f, 260f, 860f))
        assertEquals(220f to 260f, DesktopLayout.fit(320f, 220f, 340f, 260f, 600f))
        // بلا لوحة جانبية
        assertEquals(320f to 0f, DesktopLayout.fit(320f, 220f, 0f, 0f, 900f))
    }

    @Test
    fun sizesAreKeptInTheirOwnFileAndABrokenFileIsIgnored() {
        val file = File(tmp, "layout.json")
        val store = DesktopLayoutStore(file)
        assertEquals(DesktopLayout(), store.load())
        val l = DesktopLayout().withWidth(Panel.SIDEBAR, 410f).withWidth(Panel.NOTES, 500f).withWindow(1500f, 900f, maximized = false)
        store.save(l)
        assertEquals(l, store.load())
        // مكبَّرة: يبقى حجمها قبل التكبير، فتعود إليه
        val max = l.withWindow(2560f, 1400f, maximized = true)
        assertEquals(1500f, max.windowWidth)
        assertTrue(max.maximized)
        file.writeText("{not json")
        assertEquals(DesktopLayout(), store.load())
        // عرض خارج الحدود في الملف يُردّ إلى حدوده
        file.writeText("""{"widths":{"sidebar":5000},"windowWidth":100}""")
        assertEquals(Panel.SIDEBAR.max, store.load().width(Panel.SIDEBAR))
        assertEquals(null, store.load().windowWidth)
    }

    /** سحب حقيقي بالفأرة على حدّ الشريط الجانبي في واجهة من اليمين إلى اليسار، كما ترسمه النافذة. */
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun draggingTheSidebarEdgeTowardTheViewerWidensItAndKeepsTheWidth() {
        val model = DesktopModel(tmp)
        val scene = ImageComposeScene(900, 300) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.width(model.layout.width(Panel.SIDEBAR).dp).fillMaxHeight())
                    PaneHandle(model, Panel.SIDEBAR)
                    Box(Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
        try {
            scene.render()
            // الشريط من 580 إلى 900 (يمين النافذة)، وحدّه عرضه 7 قبله: 573 إلى 580
            val y = 150f
            val down = PointerButtons(isPrimaryPressed = true)
            var x = 576f
            var t = 0L
            scene.sendPointerEvent(PointerEventType.Enter, Offset(x, y), timeMillis = t)
            scene.sendPointerEvent(PointerEventType.Press, Offset(x, y), timeMillis = t, buttons = down, button = PointerButton.Primary)
            repeat(12) {
                x -= 10f
                t += 16
                scene.sendPointerEvent(PointerEventType.Move, Offset(x, y), timeMillis = t, buttons = down)
                scene.render(t * 1_000_000)
            }
            scene.sendPointerEvent(PointerEventType.Release, Offset(x, y), timeMillis = t + 16, buttons = PointerButtons(), button = PointerButton.Primary)
            scene.render((t + 32) * 1_000_000)
        } finally {
            scene.close()
        }
        val width = model.layout.width(Panel.SIDEBAR)
        // سُحب 120 إلى اليسار: يتّسع (بعد مسافة بدء السحب)، لا يضيق
        assertTrue("width $width", width > 320f + 60f && width <= 440f)
        // وحُفظ حين تُرك الحدّ
        assertEquals(width, DesktopLayoutStore(File(tmp, "layout.json")).load().width(Panel.SIDEBAR))
        assertFalse(File(tmp, "layout.json.tmp").exists())
    }
}
