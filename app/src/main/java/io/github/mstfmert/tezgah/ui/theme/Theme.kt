package io.github.mstfmert.tezgah.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// A warm market palette. Dynamic color is off on purpose so the brand looks the same everywhere.
private val Light = lightColorScheme(
    primary = Color(0xFFC2410C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBCC),
    onPrimaryContainer = Color(0xFF3A0B00),
    secondary = Color(0xFF7A5848),
    secondaryContainer = Color(0xFFFFDBCC),
    onSecondaryContainer = Color(0xFF2D160B),
    tertiary = Color(0xFF65601F),
    background = Color(0xFFFFFBF8),
    surface = Color(0xFFFFFBF8),
    surfaceVariant = Color(0xFFF5DED5),
    surfaceContainer = Color(0xFFFBEEE8),
    surfaceContainerHigh = Color(0xFFF5E6DF),
    onSurfaceVariant = Color(0xFF53433D),
    outlineVariant = Color(0xFFD8C2B9),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFFB596),
    onPrimary = Color(0xFF5C1A00),
    primaryContainer = Color(0xFF8A2F0B),
    onPrimaryContainer = Color(0xFFFFDBCC),
    secondary = Color(0xFFE7BEAC),
    secondaryContainer = Color(0xFF5E4033),
    onSecondaryContainer = Color(0xFFFFDBCC),
    background = Color(0xFF1A110E),
    surface = Color(0xFF1A110E),
    surfaceVariant = Color(0xFF53433D),
    surfaceContainer = Color(0xFF271D19),
    surfaceContainerHigh = Color(0xFF322823),
    onSurfaceVariant = Color(0xFFD8C2B9),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun TezgahTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = AppShapes, content = content)
}
