package io.github.ehabshweiki.docsreader.desktop

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter

/**
 * أيقونة التطبيق للنافذة وشريط المهام ومنطقة الإشعارات: كتاب مفتوح أبيض على مربع أزرق مستدير الحواف،
 * يُرى على الشريط الفاتح والداكن. تُرسم بالحجم الذي يطلبه النظام، فلا ملف صورة.
 */
@Composable
fun rememberAppIcon(): Painter {
    val book = rememberVectorPainter(Icons.Filled.AutoStories)
    return remember(book) { AppIconPainter(book) }
}

private class AppIconPainter(private val glyph: VectorPainter) : Painter() {
    override val intrinsicSize: Size = Size(64f, 64f)

    override fun DrawScope.onDraw() {
        val side = size.minDimension
        drawRoundRect(Color(0xFF0B57D0), cornerRadius = CornerRadius(side * 0.22f))
        val inset = side * 0.17f
        val inner = Size(size.width - 2 * inset, size.height - 2 * inset)
        translate(inset, inset) {
            with(glyph) { draw(inner, colorFilter = ColorFilter.tint(Color.White)) }
        }
    }
}
