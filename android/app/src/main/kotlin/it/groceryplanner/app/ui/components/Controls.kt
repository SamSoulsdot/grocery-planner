package it.groceryplanner.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.groceryplanner.app.R
import it.groceryplanner.app.ui.theme.LocalTones
import it.groceryplanner.app.ui.theme.Space
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.OutlinedButton as MaterialOutlinedButton
import androidx.compose.material3.TextButton as MaterialTextButton

// ---- Pulsanti ---------------------------------------------------------------------------------

/** L'azione principale: una sola per schermata. */
@Composable
fun Button(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, colors: ButtonColors = ButtonDefaults.buttonColors(),
    content: @Composable RowScope.() -> Unit,
) = MaterialButton(
    onClick, modifier.heightIn(min = 50.dp), enabled, MaterialTheme.shapes.medium, colors,
    elevation = null, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp), content = content,
)

@Composable
fun OutlinedButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = MaterialTheme.colorScheme.primary,
    border: Color = LocalTones.current.control, compact: Boolean = false, content: @Composable RowScope.() -> Unit,
) = MaterialOutlinedButton(
    onClick, modifier.heightIn(min = if (compact) 40.dp else 50.dp), enabled, MaterialTheme.shapes.medium, ButtonDefaults.outlinedButtonColors(contentColor = color),
    border = BorderStroke(1.dp, if (enabled) border else MaterialTheme.colorScheme.outlineVariant),
    contentPadding = if (compact) PaddingValues(horizontal = 14.dp, vertical = 6.dp) else PaddingValues(horizontal = 20.dp, vertical = 10.dp), content = content,
)

@Composable
fun TextButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = MaterialTheme.colorScheme.primary, content: @Composable RowScope.() -> Unit,
) = MaterialTextButton(
    onClick, modifier, enabled, MaterialTheme.shapes.medium, ButtonDefaults.textButtonColors(contentColor = color),
    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp), content = content,
)

/** Finestra con una domanda. La conferma è piena, in rosso se l'azione non si può annullare. */
@Composable
fun Question(
    title: String, close: () -> Unit, confirm: String, onConfirm: () -> Unit, dismiss: String? = null, onDismiss: () -> Unit = close,
    enabled: Boolean = true, danger: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        close, title = { Text(title, style = MaterialTheme.typography.headlineSmall, color = LocalTones.current.heading) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(Space.m), content = content) }, textContentColor = scheme.onSurface,
        confirmButton = { Button(onConfirm, enabled = enabled, colors = if (danger) ButtonDefaults.buttonColors(scheme.error, scheme.onError) else ButtonDefaults.buttonColors()) { Text(confirm) } },
        dismissButton = dismiss?.let { { TextButton(onDismiss, Modifier.heightIn(min = 50.dp), enabled) { Text(it) } } },
    )
}

// ---- Scelte -----------------------------------------------------------------------------------

/** Una scelta fra tante. Selezionata è piena, così si riconosce anche senza distinguere i colori. */
@Composable
fun Choice(text: String, selected: Boolean, modifier: Modifier = Modifier, multiple: Boolean = true, @DrawableRes icon: Int? = null, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val ink = if (selected) scheme.onPrimary else scheme.onSurface
    val role = if (multiple) Modifier.toggleable(selected, role = Role.Checkbox) { onClick() } else Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick)
    // L'area da toccare è alta 48 dp anche se il disegno è più piccolo.
    Box(modifier.heightIn(min = LocalMinimumInteractiveComponentSize.current).clip(shape).then(role), contentAlignment = Alignment.Center) {
        Row(
            Modifier.clip(shape).background(if (selected) scheme.primary else scheme.surfaceContainerLowest)
                .then(if (selected) Modifier else Modifier.border(1.dp, scheme.outlineVariant, shape)).heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) Glyph(icon, null, Modifier.size(18.dp), ink)
            else if (selected && multiple) Glyph(R.drawable.ic_check, null, Modifier.size(18.dp), ink)
            Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = ink)
        }
    }
}

@Composable
fun <T> Choices(
    options: List<T>, selected: (T) -> Boolean, label: (T) -> String, onClick: (T) -> Unit, modifier: Modifier = Modifier, multiple: Boolean = false, icon: (T) -> Int? = { null },
) = FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
    for (option in options) Choice(label(option), selected(option), multiple = multiple, icon = icon(option)) { onClick(option) }
}

/** Filtri su una riga sola, da scorrere di lato fino al bordo dello schermo. */
@Composable
fun FilterRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(
    modifier.outdent(Space.margin).fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.margin),
    horizontalArrangement = Arrangement.spacedBy(Space.s), content = content,
)

/** Casella da spuntare. */
@Composable
fun Tick(checked: Boolean, description: String, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val tones = LocalTones.current
    val shape = MaterialTheme.shapes.extraSmall
    Box(
        modifier.size(48.dp).toggleable(checked, remember { MutableInteractionSource() }, null, role = Role.Checkbox) { onToggle() }.semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(24.dp).then(if (checked) Modifier.background(tones.sage, shape) else Modifier.border(1.5.dp, tones.control, shape)), contentAlignment = Alignment.Center) {
            if (checked) Glyph(R.drawable.ic_check, null, Modifier.size(20.dp), MaterialTheme.colorScheme.surfaceContainerLowest)
        }
    }
}

/** Riga di un pannello con un numero da aumentare o diminuire. */
@Composable
fun Stepper(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit, modifier: Modifier = Modifier, step: Int = 1, text: (Int) -> String = Int::toString) {
    Row(modifier.fillMaxWidth().ruled(MaterialTheme.colorScheme.outlineVariant).heightIn(min = 64.dp).padding(start = Space.l, end = Space.s), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(vertical = Space.s), style = MaterialTheme.typography.titleMedium)
        StepButton(R.drawable.ic_remove, "Diminuisci: $label", value > range.first) { onChange((value - step).coerceIn(range)) }
        Text(
            text(value), Modifier.widthIn(min = 56.dp).padding(horizontal = Space.xs).clearAndSetSemantics { contentDescription = "$label: ${text(value)}" },
            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, color = LocalTones.current.heading,
        )
        StepButton(R.drawable.ic_add, "Aumenta: $label", value < range.last) { onChange((value + step).coerceIn(range)) }
    }
}

@Composable
private fun StepButton(@DrawableRes icon: Int, description: String, enabled: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(48.dp).clip(MaterialTheme.shapes.small).clickable(enabled, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(36.dp).border(1.dp, if (enabled) LocalTones.current.control else scheme.outlineVariant, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
            Glyph(icon, description, Modifier.size(20.dp), if (enabled) scheme.primary else scheme.outline.copy(alpha = 0.5f))
        }
    }
}

/** Riga di un pannello che si accende o si spegne. */
@Composable
fun SwitchRow(text: String, checked: Boolean, detail: String? = null, onChange: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().ruled(scheme.outlineVariant).toggleable(checked, role = Role.Switch, onValueChange = onChange).heightIn(min = 60.dp).padding(horizontal = Space.l, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(text, style = MaterialTheme.typography.titleMedium)
            if (detail != null) Muted(detail)
        }
        Switch(
            checked, null,
            colors = SwitchDefaults.colors(uncheckedTrackColor = scheme.surfaceVariant, uncheckedBorderColor = LocalTones.current.control, uncheckedThumbColor = LocalTones.current.control),
        )
    }
}

const val CHECK_LABEL = "Controlla sempre l'etichetta: gli ingredienti cambiano da una marca all'altra."
