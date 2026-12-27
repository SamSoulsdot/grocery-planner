package it.groceryplanner.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.groceryplanner.app.R
import it.groceryplanner.app.data.ThemeChoice

/** Colori del cartellino prezzo e del budget, che Material non prevede. */
@Immutable
data class LabelColors(
    /** Cartellino pieno: prezzo osservato davvero. */
    val verified: Color,
    /** Cartellino tratteggiato: stima. */
    val estimated: Color,
    val ink: Color,
    val estimatedInk: Color,
    val over: Color,
)

private val lightLabels = LabelColors(
    verified = Color(0xFFFFD84A), estimated = Color(0xFFFFF6D2),
    ink = Color(0xFF1C1A0A), estimatedInk = Color(0xFF3D3713), over = Color(0xFFB92B18),
)
private val darkLabels = LabelColors(
    verified = Color(0xFFF5CC3A), estimated = Color(0xFF332E17),
    ink = Color(0xFF1C1A0A), estimatedInk = Color(0xFFF4E7AE), over = Color(0xFFFF9C8B),
)

val LocalLabelColors = staticCompositionLocalOf { lightLabels }

private val light = lightColorScheme(
    primary = Color(0xFF1B5E3B), onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE8D6), onPrimaryContainer = Color(0xFF0C3A22),
    secondary = Color(0xFF3F6350), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6E6DB), onSecondaryContainer = Color(0xFF16351F),
    tertiary = Color(0xFF6B5A00), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFF0B3), onTertiaryContainer = Color(0xFF2E2700),
    error = Color(0xFFB92B18), onError = Color.White,
    errorContainer = Color(0xFFFBDDD7), onErrorContainer = Color(0xFF5C1106),
    background = Color(0xFFF2F5F1), onBackground = Color(0xFF16241C),
    surface = Color(0xFFF2F5F1), onSurface = Color(0xFF16241C),
    surfaceVariant = Color(0xFFE1E9E2), onSurfaceVariant = Color(0xFF47574D),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFE9EFE9), surfaceContainerHigh = Color(0xFFFFFFFF), surfaceContainerHighest = Color(0xFFE1E9E2),
    outline = Color(0xFF6F8076), outlineVariant = Color(0xFFCBD6CE),
)
private val dark = darkColorScheme(
    primary = Color(0xFF8FD3A8), onPrimary = Color(0xFF06301B),
    primaryContainer = Color(0xFF1F4A32), onPrimaryContainer = Color(0xFFC9EBD5),
    secondary = Color(0xFFAECDB9), onSecondary = Color(0xFF17352A),
    secondaryContainer = Color(0xFF2B4637), onSecondaryContainer = Color(0xFFD0E9D8),
    tertiary = Color(0xFFE8CD6B), onTertiary = Color(0xFF383000),
    tertiaryContainer = Color(0xFF4A3F0A), onTertiaryContainer = Color(0xFFFFEFAE),
    error = Color(0xFFFF9C8B), onError = Color(0xFF5A0F05),
    errorContainer = Color(0xFF6E2014), onErrorContainer = Color(0xFFFFDAD3),
    background = Color(0xFF0F1712), onBackground = Color(0xFFE4EBE5),
    surface = Color(0xFF0F1712), onSurface = Color(0xFFE4EBE5),
    surfaceVariant = Color(0xFF28352D), onSurfaceVariant = Color(0xFFB2C1B7),
    surfaceContainerLowest = Color(0xFF19231D), surfaceContainerLow = Color(0xFF19231D),
    surfaceContainer = Color(0xFF17211B), surfaceContainerHigh = Color(0xFF1F2B24), surfaceContainerHighest = Color(0xFF28352D),
    outline = Color(0xFF869689), outlineVariant = Color(0xFF38463D),
)

private val barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
)

/** Lo stretto dei cartellini da scaffale: titoli e prezzi. */
val Condensed = FontFamily(Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold))

private fun title(size: Int, line: Int) = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = size.sp, lineHeight = line.sp)

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = barlow, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

private val typography = Typography(
    displayLarge = title(64, 60), displayMedium = title(48, 48), displaySmall = title(36, 40),
    headlineLarge = title(34, 38), headlineMedium = title(30, 34), headlineSmall = title(26, 30),
    titleLarge = title(23, 28), titleMedium = text(17, 23, FontWeight.SemiBold), titleSmall = text(15, 20, FontWeight.SemiBold),
    bodyLarge = text(17, 25), bodyMedium = text(15, 22), bodySmall = text(13, 18),
    labelLarge = text(15, 20, FontWeight.SemiBold), labelMedium = text(13, 16, FontWeight.Medium), labelSmall = text(12, 16, FontWeight.Medium),
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(3.dp), small = RoundedCornerShape(6.dp), medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp), extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun GroceryTheme(choice: ThemeChoice = ThemeChoice.SYSTEM, content: @Composable () -> Unit) {
    val useDark = when (choice) {
        ThemeChoice.SYSTEM -> isSystemInDarkTheme()
        ThemeChoice.LIGHT -> false
        ThemeChoice.DARK -> true
    }
    CompositionLocalProvider(LocalLabelColors provides if (useDark) darkLabels else lightLabels) {
        MaterialTheme(colorScheme = if (useDark) dark else light, typography = typography, shapes = shapes, content = content)
    }
}
