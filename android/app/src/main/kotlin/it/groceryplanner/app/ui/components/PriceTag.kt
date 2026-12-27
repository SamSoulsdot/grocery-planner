package it.groceryplanner.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import it.groceryplanner.app.ui.theme.LocalGlaze
import it.groceryplanner.core.model.Format

/** Prezzo. Quello osservato davvero è evidenziato in giallo, la stima è testo semplice. */
@Composable
fun Price(cents: Long, verified: Boolean, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.titleSmall) {
    val glaze = LocalGlaze.current
    val spoken = (if (verified) "prezzo verificato " else "circa ") + Format.euro(cents)
    Text(
        Format.euro(cents),
        modifier.then(if (verified) Modifier.background(glaze.lemon, MaterialTheme.shapes.extraSmall).padding(horizontal = 6.dp, vertical = 1.dp) else Modifier)
            .clearAndSetSemantics { contentDescription = spoken },
        style = style.copy(fontFeatureSettings = "lnum, tnum"), maxLines = 1, softWrap = false,
        color = if (verified) glaze.onLemon else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private const val BAR_TILES = 20

/** Il budget come una fila di piastrelle: ognuna vale un ventesimo, quelle colorate sono già impegnate. */
@Composable
fun BudgetBar(spendCents: Long, budgetCents: Long, modifier: Modifier = Modifier) {
    val share = if (budgetCents <= 0) 1f else (spendCents.toFloat() / budgetCents).coerceIn(0f, 1f)
    val color = if (spendCents > budgetCents) LocalGlaze.current.over else MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier.fillMaxWidth().height(14.dp)) {
        val gap = 2.5.dp.toPx()
        val width = (size.width - gap * (BAR_TILES - 1)) / BAR_TILES
        val radius = CornerRadius(2.5.dp.toPx())
        fun row(tint: Color) {
            for (i in 0 until BAR_TILES) drawRoundRect(tint, Offset(i * (width + gap), 0f), Size(width, size.height), radius)
        }
        row(empty)
        clipRect(right = size.width * share) { row(color) }
    }
}
