package it.groceryplanner.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import it.groceryplanner.app.R
import it.groceryplanner.app.ui.theme.LocalGlaze

/** Margine laterale di tutte le schermate. */
val MARGIN = 20.dp

/** Impaginazione comune: titolo a sinistra e contenuto con larghezza leggibile anche su tablet. */
@Composable
fun Screen(
    title: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {},
    bottom: @Composable () -> Unit = {}, floating: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier,
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 60.dp).padding(start = if (onBack != null) 6.dp else MARGIN, end = 8.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) IconButton(onBack) { Glyph(R.drawable.ic_arrow_back, "Indietro", tint = MaterialTheme.colorScheme.primary) }
                Text(
                    title, Modifier.weight(1f).semantics { heading() }, color = MaterialTheme.colorScheme.primary,
                    style = if (onBack != null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineLarge,
                )
                actions()
            }
        },
        bottomBar = bottom,
        floatingActionButton = floating,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) { content(PaddingValues(start = MARGIN, end = MARGIN, top = 4.dp, bottom = 40.dp)) }
        }
    }
}

/** Allarga l'elemento oltre i margini della schermata, senza spostare quello che gli sta intorno. */
fun Modifier.outdent(by: Dp): Modifier = layout { measurable, constraints ->
    val extra = by.roundToPx()
    val placeable = measurable.measure(constraints.offset(horizontal = extra * 2))
    layout(constraints.constrainWidth(placeable.width - extra * 2), placeable.height) { placeable.place(-extra, 0) }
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

/** Titolo di una parte della schermata, con un collegamento facoltativo a destra. */
@Composable
fun Heading(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) =
    Row(modifier.fillMaxWidth().padding(top = 26.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        if (action != null) TextButton(onAction, Modifier.offset(x = 10.dp)) { Text(action) }
    }

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Riga con titolo, dettaglio e un elemento a destra. */
@Composable
fun ListRow(
    title: String, modifier: Modifier = Modifier, detail: String? = null, @DrawableRes icon: Int? = null,
    onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier.outdent(8.dp).fillMaxWidth().clip(MaterialTheme.shapes.small)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) Glyph(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail != null) Muted(detail)
        }
        if (trailing != null) trailing() else if (onClick != null) Glyph(R.drawable.ic_chevron_right, null, tint = MaterialTheme.colorScheme.outline)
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
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(2.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodyMedium)
            if (action != null) TextButton(onAction, Modifier.offset(x = (-10).dp), color = ink) { Text(action) }
        }
    }
}

/** Schermata vuota: dice che cosa manca e che cosa fare. */
@Composable
fun Empty(title: String, text: String, action: String, onAction: () -> Unit) = Column(Modifier.fillMaxSize().statusBarsPadding()) {
    TileBand(rows = 3, side = 56.dp)
    Column(Modifier.padding(horizontal = MARGIN, vertical = 32.dp), Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyLarge)
        Button(onAction, Modifier.padding(top = 8.dp)) { Text(action) }
    }
}

/** Una scelta fra tante. Selezionata è piena, così si riconosce anche senza distinguere i colori. */
@Composable
fun Choice(text: String, selected: Boolean, modifier: Modifier = Modifier, multiple: Boolean = true, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val role = if (multiple) Modifier.toggleable(selected, role = Role.Checkbox) { onClick() } else Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick)
    // L'area da toccare è alta 48 dp anche se il disegno è più piccolo.
    Box(modifier.heightIn(min = LocalMinimumInteractiveComponentSize.current).clip(MaterialTheme.shapes.small).then(role), contentAlignment = Alignment.Center) {
        Row(
            Modifier.clip(MaterialTheme.shapes.small).background(if (selected) scheme.primary else LocalGlaze.current.wash)
                .heightIn(min = 38.dp).padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (selected && multiple) Glyph(R.drawable.ic_check, null, Modifier.size(17.dp), scheme.onPrimary)
            Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) scheme.onPrimary else scheme.onSurface)
        }
    }
}

@Composable
fun <T> Choices(
    options: List<T>, selected: (T) -> Boolean, label: (T) -> String, onClick: (T) -> Unit, modifier: Modifier = Modifier, multiple: Boolean = false,
) = FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    for (option in options) Choice(label(option), selected(option), multiple = multiple) { onClick(option) }
}

/** Filtri su una riga sola, da scorrere di lato fino al bordo dello schermo. */
@Composable
fun FilterRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(
    modifier.outdent(MARGIN).fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = MARGIN),
    horizontalArrangement = Arrangement.spacedBy(8.dp), content = content,
)

/** Campo di ricerca. */
@Composable
fun SearchField(query: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    val state = rememberTextFieldState(query)
    val focus = LocalFocusManager.current
    val notify by rememberUpdatedState(onChange)
    // Ricorda l'ultimo testo comunicato: solo un valore deciso altrove, come un filtro, può sostituire quello che si sta scrivendo.
    var sent by remember { mutableStateOf(query) }
    LaunchedEffect(query) { if (query != sent) state.setTextAndPlaceCursorAtEnd(query) }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect {
            sent = it
            notify(it)
        }
    }
    BasicTextField(
        state, modifier.fillMaxWidth(), lineLimits = TextFieldLineLimits.SingleLine, cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), onKeyboardAction = { focus.clearFocus() },
        decorator = { field ->
            SearchBox {
                Box(Modifier.weight(1f)) {
                    if (state.text.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    field()
                }
                if (state.text.isNotEmpty()) IconButton({ state.clearText() }, Modifier.offset(x = 10.dp)) { Glyph(R.drawable.ic_close, "Cancella la ricerca") }
            }
        },
    )
}

/** Sembra un campo di ricerca, ma apre la schermata che cerca dappertutto. */
@Composable
fun SearchButton(hint: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    SearchBox(modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onClick)) {
        Text(hint, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

@Composable
private fun SearchBox(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().background(LocalGlaze.current.wash, MaterialTheme.shapes.small).heightIn(min = 50.dp).padding(horizontal = 14.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    Glyph(R.drawable.ic_search, null, tint = MaterialTheme.colorScheme.primary)
    content()
}

/** Casella da spuntare, quadrata con gli angoli smussati. */
@Composable
fun Tick(checked: Boolean, description: String, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val glaze = LocalGlaze.current
    Box(
        modifier.size(48.dp).toggleable(checked, remember { MutableInteractionSource() }, null, role = Role.Checkbox) { onToggle() }.semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        val frame = if (checked) Modifier.background(glaze.leaf, MaterialTheme.shapes.extraSmall)
        else Modifier.background(MaterialTheme.colorScheme.outline, MaterialTheme.shapes.extraSmall).padding(1.75.dp)
            .background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.extraSmall)
        Box(Modifier.size(24.dp).then(frame), contentAlignment = Alignment.Center) {
            if (checked) Glyph(R.drawable.ic_check, null, Modifier.size(19.dp), MaterialTheme.colorScheme.surface)
        }
    }
}

@Composable
fun Stepper(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit, modifier: Modifier = Modifier, step: Int = 1, text: (Int) -> String = Int::toString) {
    Row(modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        StepButton(R.drawable.ic_remove, "Diminuisci: $label", value > range.first) { onChange((value - step).coerceIn(range)) }
        Text(
            text(value), Modifier.widthIn(min = 72.dp).padding(horizontal = 8.dp).clearAndSetSemantics { contentDescription = "$label: ${text(value)}" },
            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
        )
        StepButton(R.drawable.ic_add, "Aumenta: $label", value < range.last) { onChange((value + step).coerceIn(range)) }
    }
}

@Composable
private fun StepButton(@DrawableRes icon: Int, description: String, enabled: Boolean, onClick: () -> Unit) = Box(
    Modifier.clip(MaterialTheme.shapes.small).background(LocalGlaze.current.wash).clickable(enabled, role = Role.Button, onClick = onClick)
        .defaultMinSize(48.dp).height(48.dp),
    contentAlignment = Alignment.Center,
) { Glyph(icon, description, tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)) }

const val CHECK_LABEL = "Controlla sempre l'etichetta: gli ingredienti cambiano da una marca all'altra."
