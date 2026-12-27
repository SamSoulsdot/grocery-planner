package it.groceryplanner.app.ui.list

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.groceryplanner.app.R
import it.groceryplanner.app.ui.Dates
import it.groceryplanner.app.ui.ShowMessages
import it.groceryplanner.app.ui.appViewModel
import it.groceryplanner.app.ui.components.Button
import it.groceryplanner.app.ui.components.Choice
import it.groceryplanner.app.ui.components.Choices
import it.groceryplanner.app.ui.components.Empty
import it.groceryplanner.app.ui.components.FilterRow
import it.groceryplanner.app.ui.components.Glyph
import it.groceryplanner.app.ui.components.Heading
import it.groceryplanner.app.ui.components.ListRow
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.MARGIN
import it.groceryplanner.app.ui.components.MoneyField
import it.groceryplanner.app.ui.components.Muted
import it.groceryplanner.app.ui.components.OutlinedButton
import it.groceryplanner.app.ui.components.Price
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.SearchField
import it.groceryplanner.app.ui.components.Sheet
import it.groceryplanner.app.ui.components.SwitchRow
import it.groceryplanner.app.ui.components.TextButton
import it.groceryplanner.app.ui.components.Tick
import it.groceryplanner.app.ui.components.outdent
import it.groceryplanner.app.ui.count
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.price.PriceStatus
import it.groceryplanner.core.search.Query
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
    var search by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var store by rememberSaveable { mutableStateOf<ChainId?>(null) }
    val context = LocalContext.current
    val space = workspace ?: return Loading()
    val list = space.list
    if (space.plan == null && list.count == 0) {
        return Empty("La lista nasce dal piano", "Prepara la settimana: calcolo confezioni, quantità e costo.", "Vai al piano", openPlan)
    }
    // Un negozio rimasto senza prodotti non deve lasciare la lista filtrata e vuota.
    val place = store.takeIf { it in list.stores.map { (chain, _) -> chain } && list.stores.size > 1 }
    val query = remember(search) { Query(search) }
    fun visible(checked: Boolean, name: String) = query.matches(name) && when (filter) {
        Filter.ALL -> true
        Filter.MISSING -> !checked
        Filter.IN_CART -> checked
    }
    val departments = list.departments.mapNotNull { (name, lines) ->
        lines.filter { (place == null || it.chain == place) && visible(it.checked, it.ingredient.name) }.takeIf { it.isNotEmpty() }?.let { name to it }
    }
    val custom = if (place == null || place == list.chain) list.custom.filter { visible(it.id in list.customBought, it.name) } else emptyList()
    Screen(
        "Lista della spesa",
        actions = {
            IconButton({
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, list.asText(space))
                context.startActivity(Intent.createChooser(send, "Condividi la lista"))
            }) { Glyph(R.drawable.ic_share, "Condividi la lista", tint = MaterialTheme.colorScheme.primary) }
        },
        bottom = {
            Box(Modifier.fillMaxWidth().padding(horizontal = MARGIN, vertical = 8.dp)) {
                OutlinedButton({ adding = true }, Modifier.fillMaxWidth()) {
                    Glyph(R.drawable.ic_add, null)
                    Text("Aggiungi un prodotto", Modifier.padding(start = 8.dp))
                }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item(key = "totale") { Totals(space) }
            item(key = "ricerca") {
                Column(Modifier.padding(top = 14.dp), Arrangement.spacedBy(6.dp)) {
                    SearchField(search, { search = it }, "Cerca nella lista")
                    FilterRow {
                        for (option in Filter.entries) Choice(option.label, filter == option, multiple = false) { filter = option }
                    }
                    if (list.stores.size > 1) FilterRow {
                        Choice("Tutti i negozi", place == null, multiple = false) { store = null }
                        for ((chain, lines) in list.stores) if (chain != null) Choice("${chain.label} ${lines.size}", place == chain, multiple = false) { store = chain }
                    }
                }
            }
            if (departments.isEmpty() && custom.isEmpty()) item(key = "vuoto") {
                Text(
                    when {
                        !query.isEmpty -> "Nella lista non c'è \"${search.trim()}\"."
                        filter == Filter.IN_CART -> "Il carrello è ancora vuoto. Tocca la casella di un prodotto quando lo prendi."
                        else -> "Hai preso tutto."
                    },
                    Modifier.padding(vertical = 24.dp), style = MaterialTheme.typography.bodyLarge,
                )
            }
            for ((department, lines) in departments) {
                item(key = "titolo-$department") { Heading(department, Modifier.animateItem()) }
                // Nel reparto, quello che è già nel carrello scende in fondo.
                items(lines.sortedBy { it.checked }, key = { it.id }) { line ->
                    LineRow(line, line.chain.takeIf { place == null && it != list.chain }, Modifier.animateItem(), { viewModel.toggle(line) }) { selected = line.id }
                }
            }
            if (custom.isNotEmpty()) {
                item(key = "altro") { Heading("Altro") }
                items(custom.sortedBy { it.id in list.customBought }, key = { it.id }) { item ->
                    CustomRow(item, item.id in list.customBought, Modifier.animateItem(), { viewModel.toggleCustom(item.id) }) { editing = item }
                }
            }
            if (query.isEmpty && filter == Filter.ALL) {
                if (list.fromPantry.isNotEmpty()) item(key = "dispensa") {
                    Heading("Già in dispensa")
                    Text(list.fromPantry.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodyLarge)
                }
                if (list.removed.isNotEmpty()) item(key = "tolti") {
                    Heading("Tolti dalla lista")
                    for (ingredient in list.removed) ListRow(ingredient.name, trailing = {
                        TextButton({ viewModel.restore(ingredient.id) }) { Text("Rimetti") }
                    })
                }
            }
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

private enum class Filter(val label: String) { ALL("Tutto"), MISSING("Da prendere"), IN_CART("Nel carrello") }

@Composable
private fun Totals(space: Workspace) {
    val list = space.list
    val verified = list.lines.any { it.paidCents != null || it.quote.status == PriceStatus.VERIFIED }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Price(list.totalCents, list.totalCents > 0 && list.verifiedCents == list.totalCents, style = MaterialTheme.typography.headlineMedium)
            Text(list.stores.mapNotNull { it.first?.label }.joinToString(" e ").ifEmpty { "senza un supermercato scelto" }, Modifier.padding(bottom = 3.dp), style = MaterialTheme.typography.titleMedium)
        }
        Text(
            "Nel carrello ${list.checkedCount} su ${count(list.count, "prodotto", "prodotti")}, ${Format.euro(list.inCartCents)}",
            style = MaterialTheme.typography.bodyLarge,
        )
        Muted(if (verified) "In giallo i prezzi verificati, gli altri sono stime." else "Prezzi stimati: quelli verificati saranno in giallo.")
    }
}

/** Nome e quantità sulla stessa riga, come in una lista scritta a mano. */
@Composable
private fun ItemRow(
    name: String, quantity: String, checked: Boolean, modifier: Modifier, action: String, onToggle: () -> Unit, onOpen: () -> Unit,
    note: String? = null, trailing: @Composable () -> Unit,
) = Row(
    modifier.outdent(12.dp).fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClickLabel = action, onClick = onOpen).heightIn(min = 48.dp).padding(end = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val scheme = MaterialTheme.colorScheme
    Tick(checked, "Nel carrello: $name", onToggle = onToggle)
    Column(Modifier.weight(1f).padding(end = 12.dp, top = 6.dp, bottom = 6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(
                name, style = MaterialTheme.typography.titleMedium, textDecoration = if (checked) TextDecoration.LineThrough else null,
                color = if (checked) scheme.onSurfaceVariant else scheme.onSurface,
            )
            if (quantity.isNotEmpty()) Muted(quantity)
        }
        if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = scheme.tertiary)
    }
    trailing()
}

@Composable
private fun LineRow(line: ShoppingLine, elsewhere: ChainId?, modifier: Modifier, onToggle: () -> Unit, onOpen: () -> Unit) = ItemRow(
    line.ingredient.name, line.quantityText(), line.checked, modifier, "Dettagli e prezzo", onToggle, onOpen,
    note = when {
        line.noLongerNeeded -> "Il piano non lo usa più"
        line.buyCloseTo != null && !line.checked -> "Fresco: meglio comprarlo verso ${Dates.long(line.buyCloseTo!!).lowercase()}"
        elsewhere != null -> "Da ${elsewhere.label}"
        else -> null
    },
) { Price(line.cents, line.paidCents != null || line.quote.status == PriceStatus.VERIFIED) }

@Composable
private fun CustomRow(item: CustomItem, checked: Boolean, modifier: Modifier, onToggle: () -> Unit, onOpen: () -> Unit) =
    ItemRow(item.name, item.quantity, checked, modifier, "Modifica", onToggle, onOpen) { item.cents?.let { Price(it, true) } }

@Composable
private fun LineSheet(space: Workspace, line: ShoppingLine, products: ProductDirectory?, viewModel: ListViewModel, close: () -> Unit) = Sheet(close) {
    var paid by remember(line.id) { mutableStateOf<Long?>(null) }
    var remember by remember(line.id) { mutableStateOf(true) }
    var quantity by remember(line.id) { mutableStateOf("") }
    Column(
        Modifier.verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(horizontal = MARGIN).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(line.ingredient.name, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text(explain(space, line), style = MaterialTheme.typography.bodyLarge)
        Muted(priceSource(space, line))
        val known = products?.find(line.chain, line.id).orEmpty().take(3)
        if (known.isNotEmpty()) Muted(
            "Prodotti che Open Food Facts associa a ${line.chain?.label}: " +
                known.joinToString("; ") { "${it.name} ${it.brand} ${Format.number(it.amount)} ${it.unit}" } + ". La disponibilità in negozio non è verificata.",
        )
        val chains = space.profile.chains
        if (chains.size > 1 && !line.checked) {
            Text("Dove lo compri", style = MaterialTheme.typography.titleMedium)
            Choices(chains, { it == line.chain }, { it.label }, { viewModel.buyAt(line, it) })
        }
        if (!line.checked) {
            MoneyField("Quanto l'hai pagato", null, { paid = it }, Modifier.fillMaxWidth(), "Totale per ${line.basket.describe(line)}. Facoltativo")
            if (line.chain != null && line.basket.purchases.size == 1) {
                SwitchRow("Ricorda questo prezzo", remember, "Vale per i prossimi calcoli da ${line.chain?.label}") { remember = it }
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
        Modifier.verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(horizontal = MARGIN).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(item?.name ?: "Un altro prodotto", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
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
