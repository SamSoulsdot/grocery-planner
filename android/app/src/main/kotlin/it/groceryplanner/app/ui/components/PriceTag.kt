package it.groceryplanner.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import it.groceryplanner.app.ui.theme.LocalLabelColors
import it.groceryplanner.core.model.Format
import kotlin.math.abs

/**
 * Il cartellino da scaffale. Il riempimento porta informazione: pieno se il prezzo è stato
 * osservato, chiaro e tratteggiato se è una stima.
 */
@Composable
private fun Modifier.label(verified: Boolean): Modifier {
    val colors = LocalLabelColors.current
    val base = background(if (verified) colors.verified else colors.estimated, RoundedCornerShape(3.dp))
    if (verified) return base
    val ink = colors.estimatedInk.copy(alpha = 0.55f)
    return base.drawBehind {
        val stroke = 1.dp.toPx()
        drawRoundRect(
            color = ink, cornerRadius = CornerRadius(3.dp.toPx()),
            style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
        )
    }
}

/** Cartellino grande: euro in evidenza e centesimi in alto, come in negozio. */
@Composable
fun BigPriceTag(cents: Long, verified: Boolean, caption: String, modifier: Modifier = Modifier) {
    val colors = LocalLabelColors.current
    val ink = if (verified) colors.ink else colors.estimatedInk
    val spoken = "$caption: ${if (verified) "" else "circa "}${Format.euro(cents)}"
    Column(modifier.label(verified).padding(start = 16.dp, end = 20.dp, top = 12.dp, bottom = 12.dp).clearAndSetSemantics { contentDescription = spoken }) {
        Text(caption, style = MaterialTheme.typography.labelLarge, color = ink)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text((if (cents < 0) "−" else "") + abs(cents / 100), style = MaterialTheme.typography.displayLarge, color = ink)
            Column(Modifier.padding(top = 5.dp)) {
                Text("," + "%02d".format(abs(cents % 100)), style = MaterialTheme.typography.headlineSmall, color = ink)
                Text("euro", style = MaterialTheme.typography.labelMedium, color = ink)
            }
        }
    }
}

@Composable
fun PriceTag(cents: Long, verified: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalLabelColors.current
    Text(
        Format.euro(cents), modifier.label(verified).padding(horizontal = 7.dp, vertical = 2.dp)
            .clearAndSetSemantics { contentDescription = (if (verified) "" else "circa ") + Format.euro(cents) },
        style = MaterialTheme.typography.titleLarge.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize),
        color = if (verified) colors.ink else colors.estimatedInk, maxLines = 1,
    )
}

/** Quanto del budget è impegnato. Oltre il limite la barra è piena e cambia colore. */
@Composable
fun BudgetBar(spendCents: Long, budgetCents: Long, modifier: Modifier = Modifier) {
    val share = if (budgetCents <= 0) 1f else (spendCents.toFloat() / budgetCents).coerceIn(0f, 1f)
    val shown by animateFloatAsState(share, label = "budget")
    val color = if (spendCents > budgetCents) LocalLabelColors.current.over else MaterialTheme.colorScheme.primary
    Box(modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        Box(Modifier.fillMaxWidth(shown).fillMaxHeight().background(color))
    }
}
