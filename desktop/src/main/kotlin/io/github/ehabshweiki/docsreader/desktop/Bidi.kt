package io.github.ehabshweiki.docsreader.desktop

import androidx.compose.ui.text.style.TextDirection

/**
 * اتجاه نص من أول حرف قوي فيه (كقاعدة الفقرة في Unicode): true من اليمين، false من اليسار، null إن لم يوجد.
 * واجهة سطح المكتب عربية، فالنص بلا اتجاه صريح يُرسم من اليمين، وتنقلب علامات اسم لاتيني:
 * `.github` تظهر `github.`.
 */
fun firstStrongIsRtl(text: String): Boolean? {
    for (ch in text) {
        when (Character.getDirectionality(ch)) {
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
            Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
        }
    }
    return null
}

/** اتجاه Compose لاسم ملف أو مستودع أو فرع: من محتواه، ومن الواجهة إن لم يكن فيه حرف قوي. */
fun directionOf(text: String): TextDirection = when (firstStrongIsRtl(text)) {
    true -> TextDirection.Rtl
    false -> TextDirection.Ltr
    null -> TextDirection.Content
}
