package it.groceryplanner.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** I ruoli che lo schema di Material non prevede. Ogni coppia testo e fondo è verificata in `ThemeTest`. */
@Immutable
data class Tones(
    /** Titoli delle schermate e delle sezioni. */
    val heading: Color,
    /** Pannello del budget: l'unica superficie verde piena. */
    val panel: Color,
    val onPanel: Color,
    val onPanelSoft: Color,
    val panelTrack: Color,
    val panelBar: Color,
    /** Budget superato, sul pannello. */
    val panelOver: Color,
    /** Rame: segni grafici. Per le parole c'è [copperInk], più scuro. */
    val copper: Color,
    val copperInk: Color,
    val copperWash: Color,
    /** Salvia: fatto, risparmiato, verificato. */
    val sage: Color,
    val sageWash: Color,
    val onSageWash: Color,
    /** Contorno di campi, caselle e pulsanti: si deve vedere, a differenza dei separatori. */
    val control: Color,
    /** Ombra dei pannelli in evidenza; trasparente quando basta il colore. */
    val shadow: Color,
)

internal val lightTones = Tones(
    heading = Color(0xFF183C32),
    panel = Color(0xFF183C32), onPanel = Color(0xFFFBFAF5), onPanelSoft = Color(0xFFC3D2C8),
    panelTrack = Color(0xFF365649), panelBar = Color(0xFFA9C7B3), panelOver = Color(0xFFF3BFA3),
    copper = Color(0xFFB77C56), copperInk = Color(0xFF8A5433), copperWash = Color(0xFFF6EDE4),
    sage = Color(0xFF426B59), sageWash = Color(0xFFE6EEE7), onSageWash = Color(0xFF2C5043),
    control = Color(0xFF85887E), shadow = Color(0x40183C32),
)
internal val darkTones = Tones(
    heading = Color(0xFFF0F1EA),
    panel = Color(0xFF213F35), onPanel = Color(0xFFF0F1EA), onPanelSoft = Color(0xFFBCCCC1),
    panelTrack = Color(0xFF3E5D51), panelBar = Color(0xFFA2B9A5), panelOver = Color(0xFFF0B79A),
    copper = Color(0xFFC18C6B), copperInk = Color(0xFFDDAE90), copperWash = Color(0xFF3A2D25),
    sage = Color(0xFFA2B9A5), sageWash = Color(0xFF2B3A31), onSageWash = Color(0xFFCBDCCF),
    control = Color(0xFF7F8880), shadow = Color.Transparent,
)

val LocalTones = staticCompositionLocalOf { lightTones }

/** Verde profondo su avorio. Il testo secondario è un po' più scuro del riferimento #777A73, che sull'avorio si legge male. */
internal val lightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF183C32), onPrimary = Color(0xFFFBFAF5),
    primaryContainer = Color(0xFFE6EEE7), onPrimaryContainer = Color(0xFF183C32),
    secondary = Color(0xFF426B59), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6EEE7), onSecondaryContainer = Color(0xFF24443A),
    tertiary = Color(0xFF8A5433), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF6EDE4), onTertiaryContainer = Color(0xFF5E3620),
    error = Color(0xFFA13B2A), onError = Color.White,
    errorContainer = Color(0xFFF9E7E2), onErrorContainer = Color(0xFF6E2417),
    background = Color(0xFFF7F5EF), onBackground = Color(0xFF242824),
    surface = Color(0xFFF7F5EF), onSurface = Color(0xFF242824),
    surfaceVariant = Color(0xFFEFECE3), onSurfaceVariant = Color(0xFF62665E),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF7F5EF),
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFFFFFFF), surfaceContainerHighest = Color(0xFFEFECE3),
    outline = Color(0xFF85887E), outlineVariant = Color(0xFFE8E6DF),
    inverseSurface = Color(0xFF183C32), inverseOnSurface = Color(0xFFFBFAF5), inversePrimary = Color(0xFFE3B392),
    scrim = Color(0xFF101512),
)

/** Tema scuro con le sue superfici: fondo quasi nero e verde, pannelli più chiari del fondo, verde e rame schiariti. */
internal val darkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF789C85), onPrimary = Color(0xFF10201A),
    primaryContainer = Color(0xFF2B3A31), onPrimaryContainer = Color(0xFFCBDCCF),
    secondary = Color(0xFFA2B9A5), onSecondary = Color(0xFF16201A),
    secondaryContainer = Color(0xFF2B3A31), onSecondaryContainer = Color(0xFFD5E2D8),
    tertiary = Color(0xFFDDAE90), onTertiary = Color(0xFF38200F),
    tertiaryContainer = Color(0xFF3A2D25), onTertiaryContainer = Color(0xFFF0D3C0),
    error = Color(0xFFF0A593), onError = Color(0xFF4A150B),
    errorContainer = Color(0xFF4A2A23), onErrorContainer = Color(0xFFFFDCD3),
    background = Color(0xFF151916), onBackground = Color(0xFFF0F1EA),
    surface = Color(0xFF151916), onSurface = Color(0xFFF0F1EA),
    surfaceVariant = Color(0xFF2A322D), onSurfaceVariant = Color(0xFFA8AEA6),
    surfaceContainerLowest = Color(0xFF202722), surfaceContainerLow = Color(0xFF1A1F1C),
    surfaceContainer = Color(0xFF202722), surfaceContainerHigh = Color(0xFF242C27), surfaceContainerHighest = Color(0xFF2A322D),
    outline = Color(0xFF7F8880), outlineVariant = Color(0xFF343C36),
    inverseSurface = Color(0xFFE6E8E0), inverseOnSurface = Color(0xFF1D221F), inversePrimary = Color(0xFF8A5433),
    scrim = Color(0xFF000000),
)
