package it.groceryplanner.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import it.groceryplanner.app.data.ThemeChoice

/** Distanze: tutte multiple di quattro. */
object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp

    /** Margine laterale di ogni schermata. */
    val margin = 20.dp
}

/** Un angolo per ogni famiglia: segni piccoli, controlli, pannelli, finestre. */
object Corner {
    val mark = 6.dp
    val control = 12.dp
    val panel = 16.dp
    val window = 22.dp
}

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(Corner.mark), small = RoundedCornerShape(Corner.control), medium = RoundedCornerShape(Corner.control),
    large = RoundedCornerShape(Corner.panel), extraLarge = RoundedCornerShape(Corner.window),
)

@Composable
fun ThemeChoice.isDark(): Boolean = when (this) {
    ThemeChoice.LIGHT -> false
    ThemeChoice.DARK -> true
    ThemeChoice.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun GroceryTheme(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalTones provides if (dark) darkTones else lightTones) {
        MaterialTheme(colorScheme = if (dark) darkScheme else lightScheme, typography = typography, shapes = shapes, content = content)
    }
}
