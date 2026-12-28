package it.groceryplanner.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import it.groceryplanner.app.R
import it.groceryplanner.app.ui.theme.Corner
import it.groceryplanner.app.ui.theme.LocalTones
import it.groceryplanner.app.ui.theme.Space

/** Impaginazione comune: titolo a sinistra e contenuto con larghezza leggibile anche su tablet. */
@Composable
fun Screen(
    title: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {},
    bottom: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit,
) {
    val tones = LocalTones.current
    Scaffold(
        modifier,
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 60.dp).padding(start = if (onBack != null) 6.dp else Space.margin, end = Space.s, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) IconButton(onBack) { Glyph(R.drawable.ic_arrow_back, "Indietro", tint = tones.heading) }
                Text(
                    title, Modifier.weight(1f).padding(start = if (onBack != null) 2.dp else 0.dp).semantics { heading() }, color = tones.heading,
                    style = if (onBack != null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineLarge,
                )
                actions()
            }
        },
        bottomBar = bottom,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) { content(PaddingValues(start = Space.margin, end = Space.margin, top = Space.xs, bottom = 40.dp)) }
        }
    }
}

/** Zona fissa in basso per l'azione principale, separata dal contenuto da un filo. */
@Composable
fun BottomBar(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier.fillMaxWidth().background(scheme.background).drawBehind { drawRect(scheme.outlineVariant, size = Size(size.width, 1.dp.toPx())) }
            .navigationBarsPadding().padding(horizontal = Space.margin, vertical = Space.m),
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.widthIn(max = 600.dp)) { content() } }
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

// ---- Pannelli ---------------------------------------------------------------------------------

/**
 * Un pannello, intero o a pezzi: negli elenchi lunghi ogni riga ne disegna una fetta, così resta un
 * pannello solo anche se le righe si caricano mentre si scorre.
 */
@Composable
fun PanelPiece(first: Boolean, last: Boolean, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val fill = MaterialTheme.colorScheme.surfaceContainerLowest
    val line = MaterialTheme.colorScheme.outlineVariant
    val top = if (first) Corner.panel else 0.dp
    val bottom = if (last) Corner.panel else 0.dp
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom)).background(fill).drawWithContent {
            drawContent()
            val width = 1.dp.toPx()
            val radius = Corner.panel.toPx()
            val from = (if (first) 0f else -2 * radius) + width / 2
            val to = (if (last) size.height else size.height + 2 * radius) - width / 2
            drawRoundRect(line, Offset(width / 2, from), Size(size.width - width, to - from), CornerRadius(radius - width / 2), Stroke(width))
        },
        content = content,
    )
}

/** Pannello intero. [raised] per quelli da vedere per primi: hanno un'ombra leggera. */
@Composable
fun Panel(modifier: Modifier = Modifier, raised: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val shadow = LocalTones.current.shadow
    PanelPiece(true, true, if (raised) modifier.shadow(5.dp, RoundedCornerShape(Corner.panel), ambientColor = shadow, spotColor = shadow) else modifier, content)
}

/** Righe di un elenco lungo dentro un solo pannello. */
fun <T> LazyListScope.panel(rows: List<T>, key: (T) -> Any, content: @Composable LazyItemScope.(T) -> Unit) = itemsIndexed(rows, { _, row -> key(row) }) { index, row ->
    PanelPiece(index == 0, index == rows.lastIndex, Modifier.animateItem()) { content(row) }
}

/** Filo sopra una riga. Sulla prima riga coincide con il bordo del pannello, quindi non si vede. */
fun Modifier.ruled(color: Color, inset: Dp = Space.l): Modifier =
    drawBehind { drawRect(color, Offset(inset.toPx(), 0f), Size(size.width - inset.toPx(), 1.dp.toPx())) }

/** Riga di un pannello: titolo, dettaglio e un elemento a destra. */
@Composable
fun ListRow(
    title: String, modifier: Modifier = Modifier, detail: String? = null, @DrawableRes icon: Int? = null,
    onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().ruled(MaterialTheme.colorScheme.outlineVariant, if (icon != null) 56.dp else Space.l)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = if (onClick != null) 56.dp else 48.dp).padding(horizontal = Space.l, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
    ) {
        if (icon != null) Glyph(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail != null) Muted(detail)
        }
        if (trailing != null) trailing()
        else if (onClick != null) Glyph(R.drawable.ic_chevron_right, null, Modifier.size(20.dp), MaterialTheme.colorScheme.outline)
    }
}

// ---- Testi ------------------------------------------------------------------------------------

/** Titolo di una parte della schermata, con un collegamento facoltativo a destra. */
@Composable
fun Heading(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) =
    Row(modifier.fillMaxWidth().padding(top = Space.xl, bottom = Space.s), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = LocalTones.current.heading)
        if (action != null) TextButton(onAction, Modifier.offset(x = 10.dp)) { Text(action) }
    }

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

enum class BadgeTone { SAGE, COPPER }

/** Etichetta breve: dice uno stato, non è un pulsante. */
@Composable
fun Badge(text: String, modifier: Modifier = Modifier, tone: BadgeTone = BadgeTone.COPPER) {
    val tones = LocalTones.current
    val (back, ink) = if (tone == BadgeTone.SAGE) tones.sageWash to tones.onSageWash else tones.copperWash to tones.copperInk
    Text(text, modifier.background(back, MaterialTheme.shapes.extraSmall).padding(horizontal = 7.dp, vertical = 2.dp), ink, style = MaterialTheme.typography.labelMedium)
}

// ---- Avvisi e stati ---------------------------------------------------------------------------

enum class NoticeTone { INFO, WARNING, PROBLEM }

/** Avviso: il segno a sinistra ne dice il tipo anche a chi non distingue i colori. */
@Composable
fun Notice(
    text: String, modifier: Modifier = Modifier, title: String? = null, tone: NoticeTone = NoticeTone.INFO,
    action: String? = null, onAction: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val (back, ink, icon) = when (tone) {
        NoticeTone.INFO -> Triple(scheme.secondaryContainer, scheme.onSecondaryContainer, R.drawable.ic_info)
        NoticeTone.WARNING -> Triple(scheme.tertiaryContainer, scheme.onTertiaryContainer, R.drawable.ic_warning)
        NoticeTone.PROBLEM -> Triple(scheme.errorContainer, scheme.onErrorContainer, R.drawable.ic_error)
    }
    Row(modifier.fillMaxWidth().background(back, MaterialTheme.shapes.medium).padding(horizontal = 14.dp, vertical = Space.m), Arrangement.spacedBy(Space.m)) {
        Glyph(icon, null, Modifier.size(22.dp), ink)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleSmall, color = ink)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = ink)
            if (action != null) TextButton(onAction, Modifier.offset(x = (-10).dp), color = ink) { Text(action) }
        }
    }
}

@Composable
fun Loading() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    CircularProgressIndicator(Modifier.size(36.dp).semantics { contentDescription = "Caricamento" }, strokeWidth = 3.dp, trackColor = MaterialTheme.colorScheme.outlineVariant)
}

/** Schermata vuota: dice che cosa manca e che cosa fare. */
@Composable
fun Empty(title: String, text: String, action: String, @DrawableRes icon: Int, onAction: () -> Unit) =
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.margin).padding(top = 96.dp, bottom = Space.xl)) {
        Box(Modifier.size(56.dp).background(LocalTones.current.sageWash, MaterialTheme.shapes.large), contentAlignment = Alignment.Center) {
            Glyph(icon, null, Modifier.size(28.dp), LocalTones.current.onSageWash)
        }
        Text(title, Modifier.padding(top = Space.xl).semantics { heading() }, style = MaterialTheme.typography.headlineLarge, color = LocalTones.current.heading)
        Text(text, Modifier.padding(top = Space.s, bottom = Space.xl).widthIn(max = 480.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onAction) { Text(action) }
    }

// ---- Fogli e finestre -------------------------------------------------------------------------

/** Foglio dal basso, aperto subito per intero: le azioni principali non restano sotto il bordo. */
@Composable
fun Sheet(title: String, close: () -> Unit, above: String? = null, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    close, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
    containerColor = MaterialTheme.colorScheme.background,
) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(horizontal = Space.margin).padding(bottom = Space.l),
        Arrangement.spacedBy(Space.m),
    ) {
        Column {
            if (above != null) Muted(above)
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = LocalTones.current.heading)
        }
        content()
    }
}
