package io.github.ehabshweiki.docsreader.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Light = lightColorScheme(primary = Color(0xFF0B6BCB), secondary = Color(0xFF1B81A8))
private val Dark = darkColorScheme(primary = Color(0xFF6CB6FF), secondary = Color(0xFF58A6C8), background = Color(0xFF0D1117), surface = Color(0xFF0D1117))

val AddedColor = Color(0xFF2EA043)
val RemovedColor = Color(0xFFF85149)
val ModifiedColor = Color(0xFF1B81A8)

@Composable
fun DocsTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
