package it.groceryplanner.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import it.groceryplanner.app.R
import it.groceryplanner.app.ui.Dates
import it.groceryplanner.app.ui.theme.LocalTones
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.price.PriceRecord
import it.groceryplanner.core.price.PromoState
import java.time.LocalDate

/** Prezzo. Quello osservato davvero ha la spunta e il fondo salvia, la stima è testo semplice. */
@Composable
fun Price(cents: Long, verified: Boolean, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.titleSmall) {
    val tones = LocalTones.current
    val spoken = (if (verified) "prezzo verificato " else "circa ") + Format.euro(cents)
    Row(
        modifier.then(if (verified) Modifier.background(tones.sageWash, MaterialTheme.shapes.extraSmall).padding(start = 5.dp, end = 7.dp, top = 2.dp, bottom = 2.dp) else Modifier)
            .clearAndSetSemantics { contentDescription = spoken },
        Arrangement.spacedBy(3.dp), Alignment.CenterVertically,
    ) {
        if (verified) Glyph(R.drawable.ic_check, null, Modifier.size(16.dp), tones.onSageWash)
        Text(Format.euro(cents), style = style, maxLines = 1, softWrap = false, color = if (verified) tones.onSageWash else MaterialTheme.colorScheme.onSurface)
    }
}

/** Quanto del budget è già impegnato. Superato, la barra è piena e cambia colore. */
@Composable
fun BudgetBar(
    spendCents: Long, budgetCents: Long, modifier: Modifier = Modifier, track: Color = MaterialTheme.colorScheme.surfaceVariant,
    bar: Color = LocalTones.current.sage, over: Color = MaterialTheme.colorScheme.error,
) {
    val share = if (budgetCents <= 0) 1f else (spendCents.toFloat() / budgetCents).coerceIn(0f, 1f)
    Meter(share, modifier, track, if (spendCents > budgetCents) over else bar)
}

@Composable
fun Meter(share: Float, modifier: Modifier = Modifier, track: Color = MaterialTheme.colorScheme.surfaceVariant, bar: Color = LocalTones.current.sage) =
    Box(modifier.fillMaxWidth().height(8.dp).background(track, CircleShape)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(share).background(bar, CircleShape))
    }

/** Importo con la sua etichetta sopra: si leggono insieme. */
@Composable
fun Figure(
    label: String, value: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.titleLarge,
    ink: Color = LocalTones.current.heading, soft: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) = Column(modifier.semantics(mergeDescendants = true) {}) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = soft)
    Text(value, style = style, color = ink)
}

/** Offerta in corso con la sua scadenza; niente se il prezzo non è in offerta oggi. */
@Composable
fun OfferBadge(record: PriceRecord?, today: LocalDate, modifier: Modifier = Modifier) {
    val until = record?.takeIf { it.promoState(today) == PromoState.ACTIVE }?.validTo ?: return
    Badge("Offerta fino al ${Dates.dayMonth(until)}", modifier)
}
