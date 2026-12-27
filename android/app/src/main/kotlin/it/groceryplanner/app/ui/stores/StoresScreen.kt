package it.groceryplanner.app.ui.stores

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import it.groceryplanner.app.R
import it.groceryplanner.app.data.CatalogStore
import it.groceryplanner.app.data.GroceryRepository
import it.groceryplanner.app.ui.ShowMessages
import it.groceryplanner.app.ui.WorkspaceViewModel
import it.groceryplanner.app.ui.appViewModel
import it.groceryplanner.app.ui.components.Button
import it.groceryplanner.app.ui.components.Glyph
import it.groceryplanner.app.ui.components.Heading
import it.groceryplanner.app.ui.components.ListRow
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.MARGIN
import it.groceryplanner.app.ui.components.Muted
import it.groceryplanner.app.ui.components.Notice
import it.groceryplanner.app.ui.components.OutlinedButton
import it.groceryplanner.app.ui.components.Price
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.Sheet
import it.groceryplanner.app.ui.components.TextButton
import it.groceryplanner.app.ui.components.Tick
import it.groceryplanner.app.ui.components.outdent
import it.groceryplanner.app.ui.count
import it.groceryplanner.app.ui.theme.LocalGlaze
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.price.PriceStatus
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
                    Modifier.padding(top = 12.dp), action = "Inserisci il CAP", onAction = openProfile,
                )
            }
            if (mine.isNotEmpty()) {
                item(key = "miei") { Heading("Dove vai") }
                items(mine, key = { it.chain }) { row -> ChainLine(current, row, Modifier.animateItem(), { viewModel.toggle(row.chain) }) { selected = row.chain } }
            }
            item(key = "altri") {
                Heading(if (mine.isEmpty()) "Scegli dove vai" else current.place?.let { "Altri vicino a $it" } ?: "Altri")
                if (mine.isEmpty()) Muted("Spunta tutti i supermercati che frequenti: il primo diventa il principale.")
            }
            items(others, key = { it.chain }) { row -> ChainLine(current, row, Modifier.animateItem(), { viewModel.toggle(row.chain) }) { selected = row.chain } }
            item(key = "fonti") { TextButton(openSources, Modifier.padding(top = 12.dp).offset(x = (-10).dp)) { Text("Da dove vengono questi dati") } }
        }
    }
    current.rows.firstOrNull { it.chain == selected }?.let { ChainSheet(current, it, viewModel::choose) { selected = null } }
}

/** Il consiglio in una frase: è la risposta alla domanda "dove mi conviene?". */
@Composable
private fun Advice(state: StoresState, viewModel: StoresViewModel) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val places = state.space.list.stores.mapNotNull { it.first }
    if (places.size > 1) {
        Text("La spesa è divisa fra ${places.joinToString(" e ") { it.label }}.", style = MaterialTheme.typography.bodyLarge)
        for ((chain, lines) in state.space.list.stores) if (chain != null) ListRow(
            "Da ${chain.label}", detail = count(lines.size, "prodotto", "prodotti"), trailing = { Price(lines.sumOf { it.cents }, lines.all { it.quote.status == PriceStatus.VERIFIED || it.paidCents != null }) },
        )
        OutlinedButton(viewModel::joinStores) { Text("Compra tutto da ${places.first().label}") }
        return@Column
    }
    when (val advice = state.advice) {
        StoreAdvice.NoPreferredStore -> Text("Scegli almeno un supermercato: la lista userà i suoi prezzi, quando ci sono.", style = MaterialTheme.typography.bodyLarge)
        is StoreAdvice.InsufficientData -> {
            Text("Non ho abbastanza prezzi verificati per dirti dove conviene.", style = MaterialTheme.typography.bodyLarge)
            Muted("Ne servono almeno ${advice.requiredLines} in comune fra due negozi, oggi sono ${advice.comparableLines}. Segna nella lista i prezzi che paghi e il confronto migliora.")
        }
        is StoreAdvice.StayHere -> {
            Text("Conviene fare tutta la spesa da ${advice.chain.label}.", style = MaterialTheme.typography.titleLarge)
            Muted(advice.bestAlternative?.let { "Passare anche da ${it.label} non farebbe risparmiare abbastanza." } ?: "Negli altri negozi non risultano prezzi migliori.")
        }
        is StoreAdvice.AddSecondStore -> SecondStore(advice) { viewModel.split(advice) }
    }
}

@Composable
private fun SecondStore(advice: StoreAdvice.AddSecondStore, split: () -> Unit) {
    val travel = advice.travelCents
    Text("Conviene passare anche da ${advice.chain.label}", style = MaterialTheme.typography.titleLarge)
    Text(
        if (travel == null) "Risparmi ${Format.euro(advice.grossCents)}, ma non conosco la distanza: valuta tu il viaggio."
        else "Risparmi ${Format.euro(advice.netCents)}, già tolti ${Format.euro(travel)} di viaggio (${Format.number(advice.distanceKm ?: 0.0)} km in linea d'aria).",
        style = MaterialTheme.typography.bodyLarge,
    )
    for (line in advice.lines) ListRow(line.ingredient.name, detail = "${Format.euro(line.hereCents)} nel tuo negozio", trailing = { Price(line.thereCents, true) })
    Button(split) { Text("Dividi la spesa") }
}

@Composable
private fun ChainLine(state: StoresState, row: ChainRow, modifier: Modifier, onToggle: () -> Unit, onOpen: () -> Unit) {
    val nearest = row.nearby.firstOrNull()
    val estimate = row.estimate
    val chosen = row.chain in state.space.profile.chains
    Row(
        modifier.outdent(12.dp).fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClickLabel = "Punti vendita", onClick = onOpen).padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tick(chosen, "Ci vado: ${row.chain.label}", onToggle = onToggle)
        Column(Modifier.weight(1f).padding(vertical = 8.dp), Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(row.chain.label, style = MaterialTheme.typography.titleMedium)
                if (row.chain == state.space.profile.preferredChain) Text(
                    "principale", Modifier.background(LocalGlaze.current.lemon, MaterialTheme.shapes.extraSmall).padding(horizontal = 6.dp, vertical = 1.dp),
                    style = MaterialTheme.typography.labelMedium, color = LocalGlaze.current.onLemon,
                )
            }
            val address = nearest?.let { "${it.store.address.ifEmpty { it.store.city }}, a ${Format.number(it.distanceKm)} km" }
                ?: if (state.place != null) "Nessun negozio trovato entro 15 km" else null
            if (address != null) Muted(address)
            if (chosen && estimate.verifiedLines > 0) Muted("Prezzi verificati: ${estimate.verifiedLines} su ${estimate.lines}")
        }
        // Un totale fatto quasi solo di stime sembrerebbe un confronto e non lo è.
        if (estimate.coverage >= 0.5) Price(estimate.totalCents, true) else Glyph(R.drawable.ic_chevron_right, null, tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun ChainSheet(state: StoresState, row: ChainRow, choose: (ChainId) -> Unit, close: () -> Unit) = Sheet(close) {
    val context = LocalContext.current
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = MARGIN).padding(bottom = 16.dp)) {
        Text(row.chain.label, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Muted(
            if (row.nearby.isEmpty()) "Nessun punto vendita da mostrare." else "${count(row.nearby.size, "punto vendita più vicino", "punti vendita più vicini")}. Le distanze sono in linea d'aria.",
            Modifier.padding(vertical = 4.dp),
        )
        for (nearby in row.nearby) ListRow(
            nearby.store.address.ifEmpty { nearby.store.name }, detail = "${nearby.store.city}, ${Format.number(nearby.distanceKm)} km",
            onClick = { openMap(context, nearby.store) }, trailing = { Glyph(R.drawable.ic_location_on, "Apri nella mappa", tint = MaterialTheme.colorScheme.primary) },
        )
        Button({
            choose(row.chain)
            close()
        }, Modifier.fillMaxWidth().padding(top = 16.dp), enabled = row.chain != state.space.profile.preferredChain) {
            Text(if (row.chain == state.space.profile.preferredChain) "È il principale di questa spesa" else "Fai questa spesa qui")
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
