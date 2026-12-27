package it.groceryplanner.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.groceryplanner.app.R

/** Impaginazione comune: titolo a sinistra e contenuto con larghezza leggibile anche su tablet. */
@Composable
fun Screen(
    title: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {},
    bottom: @Composable () -> Unit = {}, floating: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier,
        topBar = {
            TopAppBar(
                title = { Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, maxLines = 1) },
                navigationIcon = { if (onBack != null) IconButton(onBack) { Glyph(R.drawable.ic_arrow_back, "Indietro") } },
                actions = actions,
            )
        },
        bottomBar = bottom,
        floatingActionButton = floating,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) { content(PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp)) }
        }
    }
}

@Composable
fun Glyph(@DrawableRes icon: Int, description: String?, modifier: Modifier = Modifier, tint: Color = Color.Unspecified) {
    val color = if (tint == Color.Unspecified) LocalContentColor.current else tint
    Icon(painterResource(icon), description, modifier, color)
}

@Composable
fun Loading() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    CircularProgressIndicator(Modifier.semantics { contentDescription = "Caricamento" })
}

/** Ripiano: gruppo di righe sullo stesso fondo. */
@Composable
fun Shelf(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.padding(vertical = 4.dp), content = content)
    }

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)

/** Riga con titolo, dettaglio e un elemento a destra. */
@Composable
fun ListRow(
    title: String, modifier: Modifier = Modifier, detail: String? = null, @DrawableRes icon: Int? = null,
    onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) Glyph(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) trailing() else if (onClick != null) Glyph(R.drawable.ic_chevron_right, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Foglio dal basso, aperto subito per intero: le azioni principali non restano sotto il bordo. */
@Composable
fun Sheet(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    ModalBottomSheet(close, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)), content = content)

enum class NoticeTone { INFO, WARNING, PROBLEM }

@Composable
fun Notice(
    text: String, modifier: Modifier = Modifier, title: String? = null, tone: NoticeTone = NoticeTone.INFO,
    action: String? = null, onAction: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val (back, ink) = when (tone) {
        NoticeTone.INFO -> scheme.secondaryContainer to scheme.onSecondaryContainer
        NoticeTone.WARNING -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        NoticeTone.PROBLEM -> scheme.errorContainer to scheme.onErrorContainer
    }
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = back, contentColor = ink) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Glyph(if (tone == NoticeTone.INFO) R.drawable.ic_info else R.drawable.ic_warning, null, tint = ink)
            Column(Modifier.weight(1f)) {
                if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium)
                if (action != null) TextButton(onAction, contentPadding = PaddingValues(vertical = 8.dp)) { Text(action, color = ink) }
            }
        }
    }
}

/** Schermata vuota: dice che cosa manca e che cosa fare. */
@Composable
fun Empty(title: String, text: String, action: String, onAction: () -> Unit) = Column(
    Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.Start,
) {
    Text(title, style = MaterialTheme.typography.headlineLarge)
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onAction, Modifier.padding(top = 8.dp)) { Text(action) }
}

@Composable
fun <T> Choices(options: List<T>, selected: (T) -> Boolean, label: (T) -> String, onClick: (T) -> Unit, modifier: Modifier = Modifier) =
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (option in options) FilterChip(
            selected = selected(option), onClick = { onClick(option) }, label = { Text(label(option), style = MaterialTheme.typography.labelLarge) },
            leadingIcon = if (selected(option)) ({ Glyph(R.drawable.ic_check, null, Modifier.size(18.dp)) }) else null,
        )
    }

@Composable
fun Stepper(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit, modifier: Modifier = Modifier, step: Int = 1, text: (Int) -> String = Int::toString) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        FilledTonalIconButton({ onChange((value - step).coerceIn(range)) }, enabled = value > range.first) { Glyph(R.drawable.ic_remove, "Diminuisci: $label") }
        Text(
            text(value), Modifier.widthIn(min = 72.dp).padding(horizontal = 8.dp).clearAndSetSemantics { contentDescription = "$label: ${text(value)}" },
            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
        )
        FilledTonalIconButton({ onChange((value + step).coerceIn(range)) }, enabled = value < range.last) { Glyph(R.drawable.ic_add, "Aumenta: $label") }
    }
}

const val CHECK_LABEL = "Controlla sempre l'etichetta: gli ingredienti cambiano da una marca all'altra."
