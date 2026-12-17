package io.github.ehabshweiki.repolens.desktop

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay
import java.awt.ComponentOrientation
import java.awt.Font
import java.awt.GraphicsEnvironment
import java.awt.Image
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JDialog
import javax.swing.JMenuItem
import javax.swing.JPopupMenu
import javax.swing.SwingUtilities
import javax.swing.event.PopupMenuEvent
import javax.swing.event.PopupMenuListener

/** عنصر في قائمة أيقونة منطقة الإشعارات؛ [separatorBefore]: خط فاصل قبله. */
class TrayItem(val label: String, val enabled: Boolean = true, val separatorBefore: Boolean = false, val onClick: () -> Unit)

/**
 * أيقونة التطبيق في منطقة الإشعارات (P5.10) بقائمة Swing بدل قائمة AWT. قائمة AWT في ويندوز يرسمها النظام
 * بترميزه، فظهر نصّها العربي رموزاً بلا معنى؛ Swing يرسم النص بنفسه، ومن اليمين إلى اليسار بالعربية.
 * [onAction]: نقرة مزدوجة على الأيقونة.
 */
@Composable
fun AppTray(icon: Painter, tooltip: String, items: List<TrayItem>, onAction: () -> Unit) {
    val density = LocalDensity.current
    val latestItems = rememberUpdatedState(items)
    val latestAction = rememberUpdatedState(onAction)
    DisposableEffect(icon, tooltip) {
        val tray = SystemTray.getSystemTray()
        val side = tray.trayIconSize.let { maxOf(it.width, it.height) } * density.density
        val image = icon.toAwtImage(density, LayoutDirection.Ltr, Size(side, side))
        val menu = TrayMenu(image, tooltip, { latestItems.value }, { latestAction.value() })
        runCatching { tray.add(menu.icon) }
        onDispose {
            menu.close()
            tray.remove(menu.icon)
        }
    }
}

/** الأيقونة وقائمتها: تُبنى القائمة عند كل نقرة يمنى بعناصرها الحالية ولغة الواجهة. */
private class TrayMenu(image: Image, tooltip: String, private val items: () -> List<TrayItem>, onAction: () -> Unit) {
    val icon = TrayIcon(image, tooltip).apply { isImageAutoSize = true }

    /** مالك القائمة: نافذة بلا إطار بحجم نقطة عند المؤشر. القائمة تُغلق حين تفقد التركيز (نقرة خارجها). */
    private val owner = JDialog().apply {
        isUndecorated = true
        setSize(1, 1)
        type = java.awt.Window.Type.UTILITY
    }
    private var shown: JPopupMenu? = null

    init {
        icon.addActionListener { onAction() }
        icon.addMouseListener(object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) = maybeShow(e)
            override fun mouseReleased(e: MouseEvent) = maybeShow(e)
        })
    }

    private fun maybeShow(e: MouseEvent) {
        if (!e.isPopupTrigger) return
        SwingUtilities.invokeLater { show(e.xOnScreen, e.yOnScreen) }
    }

    private fun show(x: Int, y: Int) {
        shown?.isVisible = false
        val menu = JPopupMenu()
        val font = Font(Font.DIALOG, Font.PLAIN, 13)
        for (item in items()) {
            if (item.separatorBefore) menu.addSeparator()
            menu.add(JMenuItem(item.label).apply {
                this.font = font
                isEnabled = item.enabled
                addActionListener { item.onClick() }
            })
        }
        menu.applyComponentOrientation(if (Lang.english) ComponentOrientation.LEFT_TO_RIGHT else ComponentOrientation.RIGHT_TO_LEFT)
        menu.addPopupMenuListener(object : PopupMenuListener {
            override fun popupMenuWillBecomeVisible(e: PopupMenuEvent) = Unit
            override fun popupMenuWillBecomeInvisible(e: PopupMenuEvent) { owner.isVisible = false }
            override fun popupMenuCanceled(e: PopupMenuEvent) { owner.isVisible = false }
        })
        // فوق المؤشر وإلى جهة الشاشة: الأيقونة عادةً في زاوية الشاشة السفلية
        val size = menu.preferredSize
        owner.setLocation(x, y)
        owner.isVisible = true
        owner.toFront()
        menu.show(owner, -size.width, -size.height)
        shown = menu
    }

    fun close() {
        shown?.isVisible = false
        owner.dispose()
    }
}

/** إشعار من التطبيق: عنوانه ونصّه، وما يُفعل بالنقر عليه. */
class AppNotice(val title: String, val text: String, val onClick: (() -> Unit)? = null)

/** مدة بقاء إشعار التطبيق ظاهراً. */
const val NOTICE_MS = 8_000L

/**
 * إشعار التطبيق في نافذة صغيرة فوق منطقة الإشعارات (P5.10)، بدل فقاعة النظام: فقاعة ويندوز تحاذي النص
 * إلى اليسار ولو كان عربياً. هنا يُحاذى بلغة الواجهة، وبسمتها، ويُغلق وحده بعد [NOTICE_MS] أو بزرّه، والنقر
 * عليه يفعل ما يفعله النقر على الإشعار.
 */
@Composable
fun NoticeWindow(notice: AppNotice, dark: Boolean, onDismiss: () -> Unit) {
    val width = 380.dp
    val height = 120.dp
    val bounds = remember { GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }
    val state = rememberWindowState(
        position = WindowPosition((bounds.x + bounds.width).dp - width - 12.dp, (bounds.y + bounds.height).dp - height - 12.dp),
        size = DpSize(width, height),
    )
    val dismiss = rememberUpdatedState(onDismiss)
    LaunchedEffect(notice) {
        delay(NOTICE_MS)
        dismiss.value()
    }
    Window(
        onCloseRequest = onDismiss,
        state = state,
        title = notice.title,
        undecorated = true,
        resizable = false,
        alwaysOnTop = true,
        focusable = false,
    ) {
        DesktopTheme(dark) {
            Row(
                Modifier.fillMaxSize()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    .clickable { notice.onClick?.invoke(); onDismiss() }
                    .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                androidx.compose.foundation.Image(rememberAppIcon(), null, Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(notice.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    Text(notice.text, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, tr("إغلاق", "Close"), Modifier.size(18.dp)) }
            }
        }
    }
}
