package io.github.ehabshweiki.docsreader.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.ehabshweiki.docsreader.core.ThemeMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Light = lightColorScheme(primary = Color(0xFF0B6BCB), secondary = Color(0xFF1B81A8))
private val Dark = darkColorScheme(primary = Color(0xFF6CB6FF), secondary = Color(0xFF58A6C8), background = Color(0xFF0D1117), surface = Color(0xFF0D1117))

val AddedColor = Color(0xFF2EA043)
val RemovedColor = Color(0xFFF85149)
val ModifiedColor = Color(0xFF1B81A8)

/** هل السمة المعمول بها داكنة (بعد حسم اختيار المستخدم أو سمة النظام)؟ يحتاجها العارض لأنه صفحة ويب. */
val LocalDarkTheme = staticCompositionLocalOf { false }

@Composable
fun DocsTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialTheme(colorScheme = scheme, typography = ContentDirectionTypography, content = content)
    }
}

/**
 * اتجاه كل نص يُحدَّد من أول حرف قوي فيه لا من اتجاه الواجهة، فيظهر «.vscode» أو «README.md»
 * صحيحاً في الواجهة العربية، ويظهر اسم ملف عربي صحيحاً في الواجهة الإنجليزية.
 */
private val ContentDirectionTypography: Typography = Typography().run {
    fun TextStyle.c() = copy(textDirection = TextDirection.Content)
    Typography(
        displayLarge = displayLarge.c(), displayMedium = displayMedium.c(), displaySmall = displaySmall.c(),
        headlineLarge = headlineLarge.c(), headlineMedium = headlineMedium.c(), headlineSmall = headlineSmall.c(),
        titleLarge = titleLarge.c(), titleMedium = titleMedium.c(), titleSmall = titleSmall.c(),
        bodyLarge = bodyLarge.c(), bodyMedium = bodyMedium.c(), bodySmall = bodySmall.c(),
        labelLarge = labelLarge.c(), labelMedium = labelMedium.c(), labelSmall = labelSmall.c(),
    )
}
