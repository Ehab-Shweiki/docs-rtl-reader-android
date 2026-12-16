package io.github.ehabshweiki.docsreader.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.ehabshweiki.docsreader.core.ButtonsSpot
import kotlin.math.roundToInt

/**
 * أزرار تطفو فوق العارض وتُسحب بالإصبع إلى أي موضع فيه (P4.35). موضعها [spot] نسبة من المساحة الحرة
 * حولها، باليسار واليمين الفعليين؛ يُحفظ حين يُرفع الإصبع ([onMoved]). اللمسة القصيرة تبقى للزر نفسه،
 * والسحب يبدأ بعد أن يتحرك الإصبع قليلاً فيُلغي ضغطة الزر. الأزرار تصطف إلى جهة الحافة الأقرب.
 */
@Composable
fun BoxWithConstraintsScope.MovableButtons(
    spot: ButtonsSpot,
    onMoved: (ButtonsSpot) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val margin = with(LocalDensity.current) { 16.dp.toPx() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    // الموضع المعروض: المحفوظ، وأثناء السحب موضع الإصبع بالبكسل
    var at by remember { mutableStateOf(spot.clamped()) }
    LaunchedEffect(spot) { at = spot.clamped() }
    var drag by remember { mutableStateOf<Offset?>(null) }
    val freeW = (constraints.maxWidth - size.width - 2 * margin).coerceAtLeast(0f)
    val freeH = (constraints.maxHeight - size.height - 2 * margin).coerceAtLeast(0f)
    val pos = drag ?: Offset(margin + at.x * freeW, margin + at.y * freeH)
    // السحب يُقرأ بقيمه الحالية: لا يُعاد بدء الإيماءة كلما تغيّر الحجم
    val now by rememberUpdatedState(Triple(pos, freeW, freeH))
    val moved by rememberUpdatedState(onMoved)
    fun finish(p: Offset) {
        val (_, w, h) = now
        val next = ButtonsSpot(if (w > 0f) (p.x - margin) / w else 0f, if (h > 0f) (p.y - margin) / h else 1f).clamped()
        at = next
        drag = null
        moved(next)
    }
    Column(
        Modifier
            .align(AbsoluteAlignment.TopLeft)
            .absoluteOffset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                // موضع الإصبع يُتابَع هنا: الحركات أسرع من إعادة الرسم
                var p = Offset.Zero
                detectDragGestures(
                    onDragStart = { p = now.first; drag = p },
                    onDragEnd = { finish(p) },
                    onDragCancel = { finish(p) },
                ) { change, amount ->
                    change.consume()
                    val (_, w, h) = now
                    p = Offset((p.x + amount.x).coerceIn(margin, margin + w), (p.y + amount.y).coerceIn(margin, margin + h))
                    drag = p
                }
            },
        horizontalAlignment = if (at.x <= 0.5f) AbsoluteAlignment.Left else AbsoluteAlignment.Right,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}
