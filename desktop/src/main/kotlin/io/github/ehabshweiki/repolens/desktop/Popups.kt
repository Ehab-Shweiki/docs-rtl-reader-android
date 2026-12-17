package io.github.ehabshweiki.repolens.desktop

import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ContextMenuRepresentation
import androidx.compose.foundation.ContextMenuState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties
import java.awt.Component
import java.awt.Rectangle
import java.awt.Robot
import java.awt.image.BufferedImage

/**
 * القوائم والنوافذ المفتوحة الآن (P5.10). تُرسم في لوحة النافذة نفسها، والعارض نافذة أصلية تعلوها في ويندوز،
 * فما دام شيء منها مفتوحاً يُخفى العارض وتُعرض صورته مكانه ([rememberFrozenViewer]).
 *
 * كانت المنبثقات نوافذ مستقلة (`compose.layers.type=WINDOW`)، لكن Compose يجعل كل منبثقة نافذة شفافة بحجم
 * النافذة كلها: إن لم تُرسم شفافيتها غطّت الواجهة إلا القائمة، كما رآه المالك في ويندوز، وظهرت سوداء في فحص لينكس.
 */
object OpenPopups {
    var count by mutableStateOf(0)
        private set

    fun opened() { count++ }
    fun closed() { count = (count - 1).coerceAtLeast(0) }
}

/** يُعدّ منبثقةً مفتوحة ما دام في التركيب. */
@Composable
fun PopupIsOpen() {
    DisposableEffect(Unit) {
        OpenPopups.opened()
        onDispose { OpenPopups.closed() }
    }
}

/** قائمة Material منسدلة تُعدّ في [OpenPopups] ما دامت مفتوحة. */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    properties: PopupProperties = PopupProperties(focusable = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (expanded) PopupIsOpen()
    DropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest, modifier = modifier, offset = offset, properties = properties, content = content)
}

/** نافذة حوار Material تُعدّ في [OpenPopups]. */
@Composable
fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    PopupIsOpen()
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        properties = properties,
    )
}

/** قائمة النقر الأيمن كما يرسمها [inner]، تُعدّ في [OpenPopups] ما دامت مفتوحة. */
class CountedContextMenus(private val inner: ContextMenuRepresentation) : ContextMenuRepresentation {
    @Composable
    override fun Representation(state: ContextMenuState, items: () -> List<ContextMenuItem>) {
        if (state.status is ContextMenuState.Status.Open) PopupIsOpen()
        inner.Representation(state, items)
    }
}

/** موضع العارض ما دام مجمّداً: خارج النافذة كلها، بحجمه نفسه. */
val OUT_OF_SIGHT = IntOffset(-100_000, -100_000)

/**
 * صورة العارض ما دام [freeze]: تُلتقط من الشاشة كما هو، ثم يُخفى ويُزاح إلى [OUT_OF_SIGHT]، فتُرسم الصورة مكانه وما
 * فوقها من قوائم. ويعود العارض نفسه حين يُغلق آخرها. null: العارض ظاهر.
 */
@Composable
fun rememberFrozenViewer(component: Component, freeze: Boolean): ImageBitmap? {
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(freeze) {
        // الحاوية التي وضعها SwingPanel فيها تُخفى معه: حاوية ظاهرة تقصّ مكانها من لوحة Compose (خلط المكوّنات
        // الأصلية وغيرها في AWT) فلا تظهر الصورة ولا ما فوقها
        val holder = component.parent?.takeIf { it.componentCount == 1 }
        if (freeze) {
            image = snapshot(component)?.toComposeImageBitmap()
            component.isVisible = false
            holder?.isVisible = false
        } else {
            holder?.isVisible = true
            component.isVisible = true
            image = null
        }
        // الإخفاء يُبطل تخطيط الحاوية فلا يعيد AWT حساب القصّ حتى يُتحقّق منها؛ يُتحقّق منها الآن
        (holder?.parent ?: component.parent)?.let {
            it.validate()
            it.repaint()
        }
    }
    return image
}

/** ما يُرى من [c] على الشاشة، بدقة الشاشة نفسها؛ null إن لم يكن ظاهراً. */
private fun snapshot(c: Component): BufferedImage? = runCatching {
    if (!c.isShowing || c.width <= 0 || c.height <= 0) return null
    val shot = Robot().createMultiResolutionScreenCapture(Rectangle(c.locationOnScreen, c.size))
    val best = shot.resolutionVariants.maxByOrNull { it.getWidth(null) } ?: return null
    best as? BufferedImage ?: BufferedImage(best.getWidth(null), best.getHeight(null), BufferedImage.TYPE_INT_ARGB).also { b ->
        b.createGraphics().run {
            drawImage(best, 0, 0, null)
            dispose()
        }
    }
}.getOrNull()

