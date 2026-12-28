package it.groceryplanner.app.ui.stores

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import it.groceryplanner.app.R
import it.groceryplanner.app.data.CatalogStore
import it.groceryplanner.app.data.GroceryRepository
import it.groceryplanner.app.ui.Dates
import it.groceryplanner.app.ui.ShowMessages
import it.groceryplanner.app.ui.WorkspaceViewModel
import it.groceryplanner.app.ui.appViewModel
import it.groceryplanner.app.ui.components.Badge
import it.groceryplanner.app.ui.components.BadgeTone
import it.groceryplanner.app.ui.components.Button
import it.groceryplanner.app.ui.components.Glyph
import it.groceryplanner.app.ui.components.Heading
import it.groceryplanner.app.ui.components.ListRow
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.Muted
import it.groceryplanner.app.ui.components.Notice
import it.groceryplanner.app.ui.components.OfferBadge
import it.groceryplanner.app.ui.components.OutlinedButton
import it.groceryplanner.app.ui.components.Panel
import it.groceryplanner.app.ui.components.Price
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.Sheet
import it.groceryplanner.app.ui.components.TextButton
import it.groceryplanner.app.ui.components.Tick
import it.groceryplanner.app.ui.components.panel
import it.groceryplanner.app.ui.components.ruled
import it.groceryplanner.app.ui.count
import it.groceryplanner.app.ui.theme.LocalTones
import it.groceryplanner.app.ui.theme.Space
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.Ingredient
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.price.PriceRecord
import it.groceryplanner.core.price.PriceStatus
import it.groceryplanner.core.price.PromoState
import it.groceryplanner.core.price.Purchasing
import it.groceryplanner.core.shopping.ChainEstimate
import it.groceryplanner.core.shopping.StoreAdvice
import it.groceryplanner.core.shopping.StoreComparator
import it.groceryplanner.core.store.NearbyStore
import it.groceryplanner.core.store.Store
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

data class ChainRow(val estimate: ChainEstimate, val nearby: List<NearbyStore>) {
    val chain: ChainId get() = estimate.chain
}

/** [place] null: CAP assente o non riconosciuto, quindi niente distanze. */
data class StoresState(val space: Workspace, val place: String?, val rows: List<ChainRow>, val advice: StoreAdvice)

class StoresViewModel(repository: GroceryRepository, private val catalogs: CatalogStore, dispatcher: CoroutineDispatcher = Dispatchers.Default) :
    WorkspaceViewModel(repository) {
    val state: StateFlow<StoresState?> = repository.workspace.mapLatest { space ->
        val data = catalogs.openData()
        val place = data.postcodes.find(space.profile.cap)
        val nearest = place?.let { data.stores.nearest(it.position) }.orEmpty()
        val comparison = StoreComparator.compare(space.list, space.prices, space.profile, nearest.mapValues { it.value.distanceKm })
        val rows = comparison.estimates.map { estimate ->
            ChainRow(estimate, place?.let { data.stores.near(it.position, estimate.chain).take(5) }.orEmpty())
        }
        // Prima i supermercati scelti, con il principale in testa, poi gli altri dal più vicino.
        val chosen = space.profile.chains
        val order = compareBy<ChainRow>({ chosen.indexOf(it.chain).let { i -> if (i < 0) chosen.size else i } }, { it.estimate.distanceKm ?: Double.MAX_VALUE })
        StoresState(space, place?.city, rows.sortedWith(order), comparison.advice)
    }.flowOn(dispatcher).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun choose(chain: ChainId) = edit("Lista calcolata per ${chain.label}") { it.chooseChain(chain) }

    /** Aggiunge o toglie un supermercato dal profilo; il piano non cambia. */
    fun toggle(chain: ChainId) = edit { space ->
        val saved = (space.user.profile ?: Profile()).toggleChain(chain)
        space.withProfile(saved).user.let { user -> user.copy(shopping = user.shopping.copy(chain = user.shopping.chain?.takeIf { it in saved.chains }, places = user.shopping.places.filterValues { it in saved.chains })) }
    }

    fun split(advice: StoreAdvice.AddSecondStore) = edit("Spesa divisa: ${advice.lines.size} prodotti da ${advice.chain.label}") { it.buyAt(advice.lines.map { line -> line.ingredient.id }, advice.chain) }

    fun joinStores() = edit("Tutta la spesa in un negozio") { it.buyAt(it.list.lines.map { line -> line.id }, null) }
}

@Composable
fun StoresScreen(
    openProfile: () -> Unit, openSources: () -> Unit,
    viewModel: StoresViewModel = appViewModel { StoresViewModel(it.repository, it.catalogs) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ShowMessages(viewModel.messages)
    var selected by remember { mutableStateOf<ChainId?>(null) }
    val current = state ?: return Loading()
    val (mine, others) = current.rows.partition { it.chain in current.space.profile.chains }
    Screen("Supermercati") { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item(key = "consiglio") {
                Advice(current, viewModel)
                if (current.place == null) Notice(
                    if (current.space.profile.cap == null) "Con il CAP ti mostro i negozi vicini e le distanze." else "Il CAP ${current.space.profile.cap} non è fra quelli conosciuti.",
                    Modifier.padding(top = Space.m), action = "Inserisci il CAP", onAction = openProfile,
                )
            }
            if (mine.isNotEmpty()) {
                item(key = "miei") { Heading("Dove vai") }
                panel(mine, { it.chain }) { row -> ChainLine(current, row, { viewModel.toggle(row.chain) }) { selected = row.chain } }
            }
            item(key = "altri") {
                Heading(if (mine.isEmpty()) "Scegli dove vai" else current.place?.let { "Altri vicino a $it" } ?: "Altri")
                if (mine.isEmpty()) Muted("Spunta tutti i supermercati che frequenti: il primo diventa il principale.", Modifier.padding(bottom = Space.m))
            }
            panel(others, { it.chain }) { row -> ChainLine(current, row, { viewModel.toggle(row.chain) }) { selected = row.chain } }
            item(key = "fonti") { TextButton(openSources, Modifier.padding(top = Space.m).offset(x = (-10).dp)) { Text("Da dove vengono questi dati") } }
        }
    }
    current.rows.firstOrNull { it.chain == selected }?.let { ChainSheet(current, it, viewModel::choose) { selected = null } }
}

/** I prezzi osservati nella catena per i prodotti della lista, offerte comprese. Le stime restano fuori. */
private fun Workspace.checked(chain: ChainId): List<Pair<Ingredient, PriceRecord>> = list.lines.mapNotNull { line ->
    val quote = prices.quote(chain, line.ingredient)
    quote.options.firstOrNull()?.record?.takeIf { quote.status == PriceStatus.VERIFIED }?.let { line.ingredient to it }
}

/** Il consiglio in una frase: è la risposta alla domanda "dove mi conviene?". */
@Composable
private fun Advice(state: StoresState, viewModel: StoresViewModel) = Panel(raised = true) {
    val places = state.space.list.stores.mapNotNull { it.first }
    if (places.size > 1) {
        AdviceText("La spesa è divisa fra ${places.joinToString(" e ") { it.label }}")
        for ((chain, lines) in state.space.list.stores) if (chain != null) ListRow(
            "Da ${chain.label}", detail = count(lines.size, "prodotto", "prodotti"), trailing = { Price(lines.sumOf { it.cents }, lines.all { it.quote.status == PriceStatus.VERIFIED || it.paidCents != null }) },
        )
        OutlinedButton(viewModel::joinStores, Modifier.padding(Space.l)) { Text("Compra tutto da ${places.first().label}") }
        return@Panel
    }
    when (val advice = state.advice) {
        StoreAdvice.NoPreferredStore -> AdviceText("Scegli almeno un supermercato", "La lista userà i suoi prezzi, quando ci sono.")
        is StoreAdvice.InsufficientData -> AdviceText(
            "Non ho abbastanza prezzi verificati per dirti dove conviene",
            "Ne servono almeno ${advice.requiredLines} in comune fra due negozi, oggi sono ${advice.comparableLines}. Segna nella lista i prezzi che paghi e il confronto migliora.",
        )
        is StoreAdvice.StayHere -> AdviceText(
            "Conviene fare tutta la spesa da ${advice.chain.label}",
            advice.bestAlternative?.let { "Passare anche da ${it.label} non farebbe risparmiare abbastanza." } ?: "Negli altri negozi non risultano prezzi migliori.",
        )
        is StoreAdvice.AddSecondStore -> SecondStore(advice) { viewModel.split(advice) }
    }
}

@Composable
private fun AdviceText(title: String, text: String? = null) = Column(Modifier.fillMaxWidth().padding(Space.l), Arrangement.spacedBy(6.dp)) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = LocalTones.current.heading)
    if (text != null) Text(text, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun SecondStore(advice: StoreAdvice.AddSecondStore, split: () -> Unit) {
    val travel = advice.travelCents
    AdviceText(
        "Conviene passare anche da ${advice.chain.label}",
        if (travel == null) "Risparmi ${Format.euro(advice.grossCents)}, ma non conosco la distanza: valuta tu il viaggio."
        else "Risparmi ${Format.euro(advice.netCents)}, già tolti ${Format.euro(travel)} di viaggio (${Format.number(advice.distanceKm ?: 0.0)} km in linea d'aria).",
    )
    for (line in advice.lines) ListRow(line.ingredient.name, detail = "${Format.euro(line.hereCents)} nel tuo negozio", trailing = { Price(line.thereCents, true) })
    Button(split, Modifier.fillMaxWidth().padding(Space.l)) { Text("Dividi la spesa") }
}

@Composable
private fun ChainLine(state: StoresState, row: ChainRow, onToggle: () -> Unit, onOpen: () -> Unit) {
    val nearest = row.nearby.firstOrNull()
    val estimate = row.estimate
    val scheme = MaterialTheme.colorScheme
    val chosen = row.chain in state.space.profile.chains
    val offers = remember(state, row.chain) { state.space.checked(row.chain).count { (_, record) -> record.promoState(state.space.today) == PromoState.ACTIVE } }
    Row(
        Modifier.fillMaxWidth().ruled(scheme.outlineVariant, 52.dp).clickable(onClickLabel = "Punti vendita e prezzi", onClick = onOpen).heightIn(min = 64.dp).padding(start = Space.xs, end = Space.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tick(chosen, "Ci vado: ${row.chain.label}", onToggle = onToggle)
        Column(Modifier.weight(1f).padding(end = Space.m, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(2.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(row.chain.label, style = MaterialTheme.typography.titleMedium)
                if (row.chain == state.space.profile.preferredChain) Badge("Principale", tone = BadgeTone.SAGE)
            }
            val address = nearest?.let { "${it.store.address.ifEmpty { it.store.city }}, a ${Format.number(it.distanceKm)} km" }
                ?: if (state.place != null) "Nessun negozio trovato entro 15 km" else null
            if (address != null) Muted(address)
            if (chosen && estimate.verifiedLines > 0) Muted("Prezzi verificati: ${estimate.verifiedLines} su ${estimate.lines}")
            if (offers > 0) Badge(count(offers, "offerta sulla tua lista", "offerte sulla tua lista"), Modifier.padding(top = 2.dp))
        }
        // Un totale fatto quasi solo di stime sembrerebbe un confronto e non lo è.
        if (estimate.coverage >= 0.5) Price(estimate.totalCents, true) else Glyph(R.drawable.ic_chevron_right, null, Modifier.size(20.dp), scheme.outline)
    }
}

@Composable
private fun ChainSheet(state: StoresState, row: ChainRow, choose: (ChainId) -> Unit, close: () -> Unit) = Sheet(row.chain.label, close) {
    val context = LocalContext.current
    val main = row.chain == state.space.profile.preferredChain
    val prices = remember(state, row.chain) { state.space.checked(row.chain) }
    Muted(if (row.nearby.isEmpty()) "Nessun punto vendita da mostrare." else "${count(row.nearby.size, "punto vendita più vicino", "punti vendita più vicini")}. Le distanze sono in linea d'aria.")
    if (row.nearby.isNotEmpty()) Panel {
        for (nearby in row.nearby) ListRow(
            nearby.store.address.ifEmpty { nearby.store.name }, detail = "${nearby.store.city}, ${Format.number(nearby.distanceKm)} km",
            onClick = { openMap(context, nearby.store) }, trailing = { Glyph(R.drawable.ic_location_on, "Apri nella mappa", tint = MaterialTheme.colorScheme.primary) },
        )
    }
    if (main) Row(Modifier.padding(vertical = Space.xs), Arrangement.spacedBy(Space.s), Alignment.CenterVertically) {
        Glyph(R.drawable.ic_check, null, tint = LocalTones.current.sage)
        Text("È il principale di questa spesa", style = MaterialTheme.typography.titleMedium)
    } else Button({
        choose(row.chain)
        close()
    }, Modifier.fillMaxWidth()) { Text("Fai questa spesa qui") }
    Text("Prezzi verificati per la tua lista", Modifier.padding(top = Space.s).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = LocalTones.current.heading)
    if (prices.isEmpty()) Muted("Ancora nessuno: qui la spesa è calcolata con le stime. I prezzi che segni nella lista compaiono qui.")
    else Panel {
        for ((ingredient, record) in prices) Column(Modifier.fillMaxWidth().ruled(MaterialTheme.colorScheme.outlineVariant).padding(horizontal = Space.l, vertical = 10.dp), Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                Column(Modifier.weight(1f)) {
                    Text(ingredient.name, style = MaterialTheme.typography.titleMedium)
                    Muted("${Format.amount(record.amount, ingredient.unit)}, visto il ${Dates.dayMonth(record.observedOn)}")
                }
                Price(Purchasing.cents(record.price), true)
            }
            OfferBadge(record, state.space.today)
        }
    }
}

private fun openMap(context: Context, store: Store) {
    val label = Uri.encode("${store.chain.label}, ${store.address}, ${store.city}")
    val uri = "geo:${store.position.lat},${store.position.lon}?q=${store.position.lat},${store.position.lon}($label)".toUri()
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: ActivityNotFoundException) {
        // Nessuna app di mappe: si apre OpenStreetMap nel browser.
        val web = "https://www.openstreetmap.org/?mlat=${store.position.lat}&mlon=${store.position.lon}#map=17/${store.position.lat}/${store.position.lon}"
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, web.toUri())) }
    }
}
