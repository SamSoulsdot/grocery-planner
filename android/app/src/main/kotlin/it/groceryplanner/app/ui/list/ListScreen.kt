package it.groceryplanner.app.ui.list

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.groceryplanner.app.R
import it.groceryplanner.app.ui.Dates
import it.groceryplanner.app.ui.ShowMessages
import it.groceryplanner.app.ui.appViewModel
import it.groceryplanner.app.ui.components.Empty
import it.groceryplanner.app.ui.components.Glyph
import it.groceryplanner.app.ui.components.Heading
import it.groceryplanner.app.ui.components.ListRow
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.MoneyField
import it.groceryplanner.app.ui.components.PriceTag
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.Sheet
import it.groceryplanner.app.ui.components.Shelf
import it.groceryplanner.app.ui.components.SwitchRow
import it.groceryplanner.app.ui.count
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.price.PriceStatus
import it.groceryplanner.core.shopping.CustomItem
import it.groceryplanner.core.shopping.ShoppingLine
import it.groceryplanner.core.store.ProductDirectory

@Composable
fun ListScreen(openPlan: () -> Unit, viewModel: ListViewModel = appViewModel { ListViewModel(it.repository, it.catalogs) }) {
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    ShowMessages(viewModel.messages)
    var selected by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<CustomItem?>(null) }
    var adding by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val space = workspace ?: return Loading()
    val list = space.list
    if (space.plan == null && list.count == 0) {
        return Empty("La lista nasce dal piano", "Prepara la settimana: calcolo confezioni, quantità e costo.", "Vai al piano", openPlan)
    }
    Screen(
        "Lista della spesa",
        actions = {
            IconButton({
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, list.asText(space))
                context.startActivity(Intent.createChooser(send, "Condividi la lista"))
            }) { Glyph(R.drawable.ic_share, "Condividi la lista") }
        },
        floating = { 
            // Questa variante espone il testo ai lettori di schermo.
            ExtendedFloatingActionButton({ adding = true }) {
                Glyph(R.drawable.ic_add, null)
                Text("Aggiungi", Modifier.padding(start = 12.dp))
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item(key = "totale") { Totals(space) }
            for ((department, lines) in list.departments) {
                item(key = "titolo-$department") { Heading(department, Modifier.animateItem()) }
                item(key = "reparto-$department") {
                    Shelf(Modifier.animateItem()) {
                        // Nel reparto, quello che è già nel carrello scende in fondo.
                        for (line in lines.sortedBy { it.checked }) LineRow(line, { viewModel.toggle(line) }) { selected = line.id }
                    }
                }
            }
            if (list.custom.isNotEmpty()) item(key = "altro") {
                Heading("Altro")
                Shelf {
                    for (item in list.custom.sortedBy { it.id in list.customBought }) {
                        CustomRow(item, item.id in list.customBought, { viewModel.toggleCustom(item.id) }) { editing = item }
                    }
                }
            }
            if (list.fromPantry.isNotEmpty()) item(key = "dispensa") {
                Heading("Già in dispensa")
                Text(list.fromPantry.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodyLarge)
            }
            if (list.removed.isNotEmpty()) item(key = "tolti") {
                Heading("Tolti dalla lista")
                Shelf {
                    for (ingredient in list.removed) ListRow(ingredient.name, trailing = {
                        TextButton({ viewModel.restore(ingredient.id) }) { Text("Rimetti") }
                    })
                }
            }
            item(key = "spazio") { Text("", Modifier.heightIn(min = 72.dp)) }
        }
    }
    list.lines.firstOrNull { it.id == selected }?.let { LineSheet(space, it, products, viewModel) { selected = null } }
    if (adding || editing != null) CustomSheet(
        editing,
        onSave = { name, quantity, cents -> viewModel.saveCustom(editing?.id, name, quantity, cents) },
        onDelete = editing?.let { item -> { viewModel.removeCustom(item.id) } },
    ) {
        adding = false
        editing = null
    }
}

@Composable
private fun Totals(space: Workspace) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val list = space.list
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            list.chain?.let { "Da ${it.label}" } ?: "Nessun supermercato scelto", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
        )
        PriceTag(list.totalCents, list.verifiedCents * 2 > list.totalCents)
    }
    Text(
        "Nel carrello ${list.checkedCount} su ${count(list.count, "prodotto", "prodotti")}, ${Format.euro(list.inCartCents)}",
        style = MaterialTheme.typography.bodyLarge,
    )
    Text(
        "Cartellino pieno: prezzo verificato. Tratteggiato: stima.", style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun LineRow(line: ShoppingLine, onToggle: () -> Unit, onOpen: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClickLabel = "Dettagli e prezzo", onClick = onOpen).heightIn(min = 60.dp).padding(end = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Checkbox(line.checked, { onToggle() }, Modifier.semantics { contentDescription = "Nel carrello: ${line.ingredient.name}" })
    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
        Text(
            line.ingredient.name, style = MaterialTheme.typography.titleMedium, textDecoration = if (line.checked) TextDecoration.LineThrough else null,
            color = if (line.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
        Text(line.quantityText(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val note = when {
            line.noLongerNeeded -> "Il piano non lo usa più"
            line.buyCloseTo != null && !line.checked -> "Fresco: meglio comprarlo verso ${Dates.long(line.buyCloseTo!!).lowercase()}"
            else -> null
        }
        if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
    }
    PriceTag(line.cents, line.paidCents != null || line.quote.status == PriceStatus.VERIFIED)
}

@Composable
private fun CustomRow(item: CustomItem, checked: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClickLabel = "Modifica", onClick = onOpen).heightIn(min = 56.dp).padding(end = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Checkbox(checked, { onToggle() }, Modifier.semantics { contentDescription = "Nel carrello: ${item.name}" })
    Column(Modifier.weight(1f)) {
        Text(item.name, style = MaterialTheme.typography.titleMedium, textDecoration = if (checked) TextDecoration.LineThrough else null)
        if (item.quantity.isNotEmpty()) Text(item.quantity, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    item.cents?.let { PriceTag(it, true) }
}

@Composable
private fun LineSheet(space: Workspace, line: ShoppingLine, products: ProductDirectory?, viewModel: ListViewModel, close: () -> Unit) = Sheet(close) {
    var paid by remember(line.id) { mutableStateOf<Long?>(null) }
    var remember by remember(line.id) { mutableStateOf(true) }
    var quantity by remember(line.id) { mutableStateOf("") }
    Column(
        Modifier.verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(line.ingredient.name, style = MaterialTheme.typography.headlineSmall)
        Text(explain(space, line), style = MaterialTheme.typography.bodyLarge)
        Text(priceSource(space, line), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val known = products?.find(space.list.chain, line.id).orEmpty().take(3)
        if (known.isNotEmpty()) Text(
            "Prodotti che Open Food Facts associa a ${space.list.chain?.label}: " +
                known.joinToString("; ") { "${it.name} ${it.brand} ${Format.number(it.amount)} ${it.unit}" } + ". La disponibilità in negozio non è verificata.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!line.checked) {
            MoneyField("Quanto l'hai pagato", null, { paid = it }, Modifier.fillMaxWidth(), "Totale per ${line.basket.describe(line)}. Facoltativo")
            if (space.list.chain != null && line.basket.purchases.size == 1) {
                SwitchRow("Ricorda questo prezzo", remember, "Vale per i prossimi calcoli da ${space.list.chain?.label}") { remember = it }
            }
            Button({
                viewModel.buy(line, paid, remember)
                close()
            }, Modifier.fillMaxWidth()) { Text("Metti nel carrello") }
            OutlinedTextField(
                quantity, { quantity = it }, Modifier.fillMaxWidth(), label = { Text(line.ingredient.unit.fieldLabel) }, singleLine = true,
                isError = quantity.isNotEmpty() && Format.parseNumber(quantity) == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                trailingIcon = {
                    TextButton({ viewModel.quantity(line.id, Format.parseNumber(quantity)) }, enabled = (Format.parseNumber(quantity) ?: 0.0) > 0) { Text("Cambia") }
                },
            )
            if (line.edited) TextButton({ viewModel.quantity(line.id, null) }) { Text("Torna alla quantità calcolata") }
            Row {
                TextButton({
                    viewModel.haveAtHome(line)
                    close()
                }) { Text("Ce l'ho in casa") }
                TextButton({
                    viewModel.remove(line)
                    close()
                }) { Text("Togli dalla lista") }
            }
        } else {
            Button({
                viewModel.toggle(line)
                close()
            }, Modifier.fillMaxWidth()) { Text("Togli dal carrello") }
        }
    }
}

/** Fabbisogno, dispensa e avanzo: spiega perché si compra quella quantità. */
private fun explain(space: Workspace, line: ShoppingLine): String {
    val unit = line.ingredient
    val recipes = line.usedIn.mapNotNull { space.plan?.meal(it)?.recipeId?.let(space.catalog.recipes::get)?.title }.distinct()
    return listOfNotNull(
        when {
            line.noLongerNeeded -> "Il piano non lo usa più."
            line.needed == null -> "Le ricette ne chiedono quanto basta."
            else -> "Te ne servono ${Format.amount(line.needed!!, unit)}" + (line.inPantry?.let { ", oltre a ${Format.amount(it, unit)} che hai in dispensa" } ?: "") + "."
        },
        if (line.edited) "Hai scelto tu la quantità." else null,
        if (line.needed != null && line.leftover >= 5) "Avanzano ${Format.amount(line.leftover, unit)}." else null,
        if (recipes.isNotEmpty()) "Per: ${recipes.joinToString(", ")}." else null,
    ).joinToString(" ")
}

private fun priceSource(space: Workspace, line: ShoppingLine): String {
    if (line.paidCents != null) return "Prezzo pagato: ${Format.euro(line.paidCents!!)}."
    val option = line.quote.options.first()
    val unit = Format.unitPrice(option.price / option.amount, line.ingredient.unit)
    val record = option.record
    if (record != null) return "$unit, ${record.origin.label.lowercase()}, rilevato il ${Dates.full(record.observedOn)}" +
        (record.validTo?.takeIf { record.isPromo }?.let { ". Offerta valida fino al ${Dates.full(it)}" } ?: "") + "."
    val reference = line.quote.referenceId?.let(space.catalog.references::get) ?: return "$unit, stima."
    return "Circa $unit. È una stima, non il prezzo di un supermercato. Fonte: ${reference.source}, ${reference.area}, ${reference.period}."
}

@Composable
private fun CustomSheet(item: CustomItem?, onSave: (String, String, Long?) -> Unit, onDelete: (() -> Unit)?, close: () -> Unit) = Sheet(close) {
    var name by remember { mutableStateOf(item?.name.orEmpty()) }
    var quantity by remember { mutableStateOf(item?.quantity.orEmpty()) }
    var cents by remember { mutableStateOf(item?.cents) }
    Column(
        Modifier.verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(item?.name ?: "Un altro prodotto", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Prodotto") }, singleLine = true)
        OutlinedTextField(quantity, { quantity = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Quantità (facoltativa)") }, singleLine = true)
        MoneyField("Prezzo (facoltativo)", cents, { cents = it }, Modifier.fillMaxWidth())
        Button({
            onSave(name, quantity, cents)
            close()
        }, Modifier.fillMaxWidth(), enabled = name.isNotBlank()) { Text(if (item == null) "Metti in lista" else "Salva") }
        if (onDelete != null) TextButton({
            onDelete()
            close()
        }) { Text("Elimina") }
    }
}
