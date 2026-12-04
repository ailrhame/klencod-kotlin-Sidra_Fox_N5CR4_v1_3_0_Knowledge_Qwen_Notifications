package com.sidra.fox.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

@Composable
fun SidraTheme(themeName: String, content: @Composable () -> Unit) {
    val p = palettes[themeName] ?: palettes.getValue("night")
    val colors = if (themeName == "day" || themeName == "sakura" || themeName == "silver") {
        lightColorScheme(
            primary = p.primary, secondary = p.secondary, background = p.background,
            surface = p.surface, onPrimary = p.background, onBackground = p.text,
            onSurface = p.text, error = p.danger
        )
    } else {
        darkColorScheme(
            primary = p.primary, secondary = p.secondary, background = p.background,
            surface = p.surface, onPrimary = p.background, onBackground = p.text,
            onSurface = p.text, error = p.danger
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}
