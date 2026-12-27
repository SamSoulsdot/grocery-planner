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

/** I colori della maiolica: smalto bianco, cobalto, limone, foglia e pomodoro. */
@Immutable
data class Glaze(
    /** Fondo del pannello in evidenza e testo che ci sta sopra. */
    val panel: Color,
    val onPanel: Color,
    val onPanelSoft: Color,
    /** Oggi, prezzi verificati, scelta principale. */
    val lemon: Color,
    val onLemon: Color,
    /** Fatto, risparmiato. */
    val leaf: Color,
    val over: Color,
    /** Fondo appena azzurrato di campi e mattonelle vuote. */
    val wash: Color,
    /** Disegno delle piastrelle. */
    val tileWhite: Color,
    val tileBlue: Color,
    val tileSky: Color,
    val tileLeaf: Color,
)

private val lightGlaze = Glaze(
    panel = Color(0xFF1D3F8F), onPanel = Color.White, onPanelSoft = Color(0xFFCBD8F2),
    lemon = Color(0xFFF6C944), onLemon = Color(0xFF17223B), leaf = Color(0xFF3F6E2C), over = Color(0xFFBF3320), wash = Color(0xFFEDF2F9),
    tileWhite = Color(0xFFFBFCFF), tileBlue = Color(0xFF1D3F8F), tileSky = Color(0xFF8FB0E0), tileLeaf = Color(0xFF5C8A45),
)
private val darkGlaze = Glaze(
    panel = Color(0xFF284B9E), onPanel = Color.White, onPanelSoft = Color(0xFFCFDBF5),
    lemon = Color(0xFFF2C84B), onLemon = Color(0xFF17223B), leaf = Color(0xFF9CCB82), over = Color(0xFFFF9E8C), wash = Color(0xFF1C2A50),
    tileWhite = Color(0xFFD9E3F5), tileBlue = Color(0xFF1B3879), tileSky = Color(0xFF7698D0), tileLeaf = Color(0xFF517C3D),
)

val LocalGlaze = staticCompositionLocalOf { lightGlaze }

private val light = lightColorScheme(
    primary = Color(0xFF1D3F8F), onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E4F8), onPrimaryContainer = Color(0xFF122A63),
    secondary = Color(0xFF3F6E2C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3EBF7), onSecondaryContainer = Color(0xFF17223B),
    tertiary = Color(0xFF7A5A00), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFCEDBF), onTertiaryContainer = Color(0xFF3A2B00),
    error = Color(0xFFBF3320), onError = Color.White,
    errorContainer = Color(0xFFFBE1DB), onErrorContainer = Color(0xFF611408),
    background = Color.White, onBackground = Color(0xFF17223B),
    surface = Color.White, onSurface = Color(0xFF17223B),
    surfaceVariant = Color(0xFFE1E9F4), onSurfaceVariant = Color(0xFF536079),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFE1E9F4),
    outline = Color(0xFF7886A0), outlineVariant = Color(0xFFD3DDEB),
    inverseSurface = Color(0xFF17223B), inverseOnSurface = Color.White, inversePrimary = Color(0xFFF6C944),
)
private val dark = darkColorScheme(
    primary = Color(0xFFAFC6F5), onPrimary = Color(0xFF10234F),
    primaryContainer = Color(0xFF2B4586), onPrimaryContainer = Color(0xFFDCE6FC),
    secondary = Color(0xFF9CCB82), onSecondary = Color(0xFF17310B),
    secondaryContainer = Color(0xFF24356A), onSecondaryContainer = Color(0xFFE6ECFA),
    tertiary = Color(0xFFF2C84B), onTertiary = Color(0xFF3A2B00),
    tertiaryContainer = Color(0xFF4F4014), onTertiaryContainer = Color(0xFFFFEDBB),
    error = Color(0xFFFF9E8C), onError = Color(0xFF5D1206),
    errorContainer = Color(0xFF702417), onErrorContainer = Color(0xFFFFDCD5),
    background = Color(0xFF111C3A), onBackground = Color(0xFFE8EDF8),
    surface = Color(0xFF111C3A), onSurface = Color(0xFFE8EDF8),
    surfaceVariant = Color(0xFF2A3A68), onSurfaceVariant = Color(0xFFB4C1DE),
    surfaceContainerLowest = Color(0xFF111C3A), surfaceContainerLow = Color(0xFF192650),
    surfaceContainer = Color(0xFF192650), surfaceContainerHigh = Color(0xFF1F2E5C), surfaceContainerHighest = Color(0xFF2A3A68),
    outline = Color(0xFF8596BE), outlineVariant = Color(0xFF33447A),
    inverseSurface = Color(0xFFE8EDF8), inverseOnSurface = Color(0xFF17223B), inversePrimary = Color(0xFF1D3F8F),
)

private val alegreya = FontFamily(
    Font(R.font.alegreya_sans_regular, FontWeight.Normal),
    Font(R.font.alegreya_sans_medium, FontWeight.Medium),
    Font(R.font.alegreya_sans_bold, FontWeight.Bold),
    Font(R.font.alegreya_sans_extrabold, FontWeight.ExtraBold),
)

/** Cifre allineate alle maiuscole: i prezzi e le date si leggono meglio che con quelle minuscole del carattere. */
private const val LINING = "lnum"

private fun text(size: Double, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = alegreya, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, fontFeatureSettings = LINING)

private val typography = Typography(
    displayLarge = text(48.0, 50, FontWeight.ExtraBold), displayMedium = text(42.0, 44, FontWeight.ExtraBold), displaySmall = text(36.0, 40, FontWeight.ExtraBold),
    headlineLarge = text(32.0, 35, FontWeight.ExtraBold), headlineMedium = text(28.0, 31, FontWeight.ExtraBold), headlineSmall = text(25.0, 28, FontWeight.ExtraBold),
    titleLarge = text(21.0, 26, FontWeight.ExtraBold), titleMedium = text(18.5, 23, FontWeight.Bold), titleSmall = text(17.0, 22, FontWeight.Bold),
    bodyLarge = text(18.0, 25), bodyMedium = text(16.5, 22), bodySmall = text(15.0, 20),
    labelLarge = text(17.0, 21, FontWeight.Bold), labelMedium = text(15.0, 19, FontWeight.Medium), labelSmall = text(13.5, 17, FontWeight.Medium),
)

/** Angoli appena smussati, come il bordo di una piastrella. */
private val shapes = Shapes(
    extraSmall = RoundedCornerShape(5.dp), small = RoundedCornerShape(7.dp), medium = RoundedCornerShape(9.dp),
    large = RoundedCornerShape(12.dp), extraLarge = RoundedCornerShape(14.dp),
)

@Composable
fun GroceryTheme(choice: ThemeChoice = ThemeChoice.SYSTEM, content: @Composable () -> Unit) {
    val useDark = when (choice) {
        ThemeChoice.SYSTEM -> isSystemInDarkTheme()
        ThemeChoice.LIGHT -> false
        ThemeChoice.DARK -> true
    }
    CompositionLocalProvider(LocalGlaze provides if (useDark) darkGlaze else lightGlaze) {
        MaterialTheme(colorScheme = if (useDark) dark else light, typography = typography, shapes = shapes, content = content)
    }
}
