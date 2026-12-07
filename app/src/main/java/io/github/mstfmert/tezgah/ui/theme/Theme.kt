package io.github.mstfmert.tezgah.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Ink and paper with one warm accent. Calm surfaces let the photos carry the color; the accent is
// kept for what matters: prices, the sell button and unread badges. Dynamic color stays off so the
// brand looks the same on every phone.

val Coral = Color(0xFFE8552D)
private val CoralLight = Color(0xFFFF8A66)

private val Light = lightColorScheme(
    primary = Color(0xFF16171B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFECEBE6),
    onPrimaryContainer = Color(0xFF16171B),
    secondary = Coral,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE3D9),
    onSecondaryContainer = Color(0xFF5A1A06),
    tertiary = Color(0xFF1F7A5C),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD6F2E6),
    onTertiaryContainer = Color(0xFF0B3A2A),
    error = Color(0xFFC62828),
    errorContainer = Color(0xFFFDE7E7),
    onErrorContainer = Color(0xFF5F0A0A),
    background = Color(0xFFFAF9F6),
    onBackground = Color(0xFF16171B),
    surface = Color(0xFFFAF9F6),
    onSurface = Color(0xFF16171B),
    surfaceVariant = Color(0xFFEFEEE9),
    onSurfaceVariant = Color(0xFF5E5F66),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF5F4F0),
    surfaceContainer = Color(0xFFF1F0EC),
    surfaceContainerHigh = Color(0xFFEBEAE5),
    surfaceContainerHighest = Color(0xFFE4E3DE),
    outline = Color(0xFFB9B9B4),
    outlineVariant = Color(0xFFE2E1DC),
    inverseSurface = Color(0xFF16171B),
    inverseOnSurface = Color(0xFFF4F3EF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFF4F3EF),
    onPrimary = Color(0xFF16171B),
    primaryContainer = Color(0xFF2A2B30),
    onPrimaryContainer = Color(0xFFF4F3EF),
    secondary = CoralLight,
    onSecondary = Color(0xFF3D1003),
    secondaryContainer = Color(0xFF5A2312),
    onSecondaryContainer = Color(0xFFFFDBCF),
    tertiary = Color(0xFF7FD6B2),
    onTertiary = Color(0xFF00382A),
    tertiaryContainer = Color(0xFF13503D),
    onTertiaryContainer = Color(0xFFC9F4E2),
    error = Color(0xFFFF8A80),
    errorContainer = Color(0xFF5F1A1A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0F1013),
    onBackground = Color(0xFFF4F3EF),
    surface = Color(0xFF0F1013),
    onSurface = Color(0xFFF4F3EF),
    surfaceVariant = Color(0xFF24252A),
    onSurfaceVariant = Color(0xFFA9AAB1),
    surfaceContainerLowest = Color(0xFF0A0B0D),
    surfaceContainerLow = Color(0xFF16171B),
    surfaceContainer = Color(0xFF1B1C20),
    surfaceContainerHigh = Color(0xFF232429),
    surfaceContainerHighest = Color(0xFF2C2D32),
    outline = Color(0xFF55565C),
    outlineVariant = Color(0xFF2E2F34),
    inverseSurface = Color(0xFFF4F3EF),
    inverseOnSurface = Color(0xFF16171B),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private val base = Typography()

// System font with tighter headings: modern and quick to load, no font downloads.
private val AppTypography = Typography(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = base.labelMedium.copy(fontWeight = FontWeight.Medium),
    labelSmall = base.labelSmall.copy(fontWeight = FontWeight.Medium),
)

/** Text styles the Material scale doesn't have. */
@Immutable
data class ExtraTypography(val price: TextStyle, val priceLarge: TextStyle, val overline: TextStyle)

private val Extra = ExtraTypography(
    price = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    priceLarge = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    overline = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp),
)

object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    /** Side padding of every screen. */
    val screen = 20.dp
}

@Composable
fun TezgahTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        shapes = AppShapes,
        typography = AppTypography,
        content = content,
    )
}

object TezgahType {
    val extra: ExtraTypography get() = Extra
}
