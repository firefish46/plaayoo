package com.plaayoo.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** plaayoo lime, from the logo. */
val Accent = Color(0xFFB4D567)
val AccentSoft = Color(0xFFCDE69A)
val AccentDeep = Color(0xFF7FA834)
val OnAccent = Color(0xFF1B2108)

/** Progress fill: deep lime into the logo lime into a pale highlight. */
val AccentGradientColors = listOf(Color(0xFF86B23A), Accent, Color(0xFFDDEFA2))
fun accentGradient(endX: Float = Float.POSITIVE_INFINITY) =
    androidx.compose.ui.graphics.Brush.horizontalGradient(AccentGradientColors, endX = endX)

private val Dark = darkColorScheme(
    primary = Accent,
    onPrimary = OnAccent,
    primaryContainer = Color(0xFF283214),
    onPrimaryContainer = AccentSoft,
    secondary = Color(0xFFDDEFA2),
    onSecondary = OnAccent,
    background = Color(0xFF0D0E11),
    onBackground = Color(0xFFECEDEF),
    surface = Color(0xFF0D0E11),
    onSurface = Color(0xFFECEDEF),
    surfaceVariant = Color(0xFF1A1C21),
    onSurfaceVariant = Color(0xFF9EA2AB),
    surfaceContainer = Color(0xFF16181C),
    surfaceContainerLow = Color(0xFF121317),
    surfaceContainerHigh = Color(0xFF1C1F24),
    surfaceContainerHighest = Color(0xFF24272D),
    outline = Color(0xFF3A3D44),
    outlineVariant = Color(0xFF26292F),
)

private val Light = lightColorScheme(
    // Pure logo lime is too pale for text on white, so light mode uses a deeper shade of it.
    primary = AccentDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE9F3CF),
    onPrimaryContainer = Color(0xFF2E3C0E),
    secondary = Color(0xFF5E7D22),
    background = Color(0xFFF7F7F9),
    surface = Color(0xFFF7F7F9),
    surfaceVariant = Color(0xFFEDEEF1),
    onSurfaceVariant = Color(0xFF5C606A),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFBFBFC),
    surfaceContainerHigh = Color(0xFFF0F1F4),
    surfaceContainerHighest = Color(0xFFE8E9ED),
    outlineVariant = Color(0xFFE2E3E7),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
)

@Composable
fun PlaayooTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = AppShapes, content = content)
}
