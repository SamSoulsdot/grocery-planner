package it.groceryplanner.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import it.groceryplanner.app.R

/** DM Sans per tutto quello che si legge e si tocca. Nessun corsivo e nessun peso sotto il normale. */
private val sans = FontFamily(
    Font(R.font.dm_sans_regular, FontWeight.Normal),
    Font(R.font.dm_sans_medium, FontWeight.Medium),
    Font(R.font.dm_sans_semibold, FontWeight.SemiBold),
    Font(R.font.dm_sans_bold, FontWeight.Bold),
)
private val serif = FontFamily(Font(R.font.cormorant_garamond_bold, FontWeight.Bold))

private fun text(size: Double, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Double = 0.0) =
    TextStyle(fontFamily = sans, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.em)

internal val typography = Typography(
    // Importi in evidenza.
    displayLarge = text(48.0, 54, FontWeight.SemiBold, -0.02), displayMedium = text(40.0, 46, FontWeight.SemiBold, -0.02),
    displaySmall = text(34.0, 40, FontWeight.SemiBold, -0.02),
    // Titoli di schermate, fogli e finestre.
    headlineLarge = text(27.0, 33, FontWeight.Bold, -0.015), headlineMedium = text(24.0, 30, FontWeight.Bold, -0.015),
    headlineSmall = text(20.0, 26, FontWeight.SemiBold, -0.01),
    // Titoli di sezioni e righe.
    titleLarge = text(18.0, 24, FontWeight.SemiBold, -0.005), titleMedium = text(16.0, 22, FontWeight.Medium), titleSmall = text(15.5, 21, FontWeight.SemiBold),
    bodyLarge = text(16.0, 23), bodyMedium = text(14.5, 20), bodySmall = text(13.0, 18),
    labelLarge = text(15.0, 20, FontWeight.SemiBold), labelMedium = text(13.0, 18, FontWeight.Medium), labelSmall = text(12.0, 16, FontWeight.Medium),
)

/** I nomi dei piatti in evidenza, come su un menu: è l'unico posto del carattere con le grazie. */
val dishTitle = TextStyle(fontFamily = serif, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 36.sp, fontFeatureSettings = "lnum")
