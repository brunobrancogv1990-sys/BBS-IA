package com.bbs.ai.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Navy = Color(0xFF0B1F3A)
private val NavyLight = Color(0xFF122B4D)
private val Green = Color(0xFF15803D)

private val LightColors = lightColorScheme(
    primary = Navy,
    onPrimary = Color.White,
    secondary = Green,
    background = Color(0xFFF4F6F8),
    surface = Color.White,
    surfaceVariant = Color(0xFFEEF2F6)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7FA8D9),
    onPrimary = Navy,
    secondary = Color(0xFF4ADE80),
    background = Color(0xFF0A121E),
    surface = Color(0xFF111E30),
    surfaceVariant = Color(0xFF1A2A42)
)

@Composable
fun BbsAiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
