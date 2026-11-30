package com.bairwamatrimony.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Maroon = Color(0xFF7A1F2B)
private val Saffron = Color(0xFFE8A33D)
private val Cream = Color(0xFFFFFBF7)

private val LightColors = lightColorScheme(
    primary = Maroon,
    onPrimary = Color.White,
    secondary = Saffron,
    onSecondary = Color(0xFF2B1B00),
    background = Cream,
    surface = Cream,
    onBackground = Color(0xFF241A1B),
    onSurface = Color(0xFF241A1B),
    onSurfaceVariant = Color(0xFF5E5253)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB3B9),
    onPrimary = Color(0xFF4A0A15),
    secondary = Saffron,
    background = Color(0xFF1C1415),
    surface = Color(0xFF1C1415),
    onBackground = Color(0xFFF1DFE0),
    onSurface = Color(0xFFF1DFE0),
    onSurfaceVariant = Color(0xFFD6C2C3)
)

@Composable
fun MatrimonyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content
    )
}
