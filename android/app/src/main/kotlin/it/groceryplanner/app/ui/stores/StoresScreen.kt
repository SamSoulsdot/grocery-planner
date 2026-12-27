package it.groceryplanner.app.ui.stores

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import it.groceryplanner.app.ui.components.Glyph
import it.groceryplanner.app.ui.components.Heading
import it.groceryplanner.app.ui.components.ListRow
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.Notice
import it.groceryplanner.app.ui.components.PriceTag
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.Sheet
import it.groceryplanner.app.ui.components.Shelf
import it.groceryplanner.app.ui.count
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.Format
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
        // Prima il negozio abituale, poi i più vicini.
        StoresState(space, place?.city, rows.sortedWith(compareBy({ it.chain != space.profile.preferredChain }, { it.estimate.distanceKm ?: Double.MAX_VALUE })), comparison.advice)
    }.flowOn(dispatcher).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun choose(chain: ChainId) = edit("Lista calcolata per ${chain.label}") { it.chooseChain(chain) }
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
    Screen("Supermercati") { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item {
                if (current.place == null) Notice(
                    if (current.space.profile.cap == null) "Con il CAP ti mostro i negozi vicini e le distanze." else "Il CAP ${current.space.profile.cap} non è fra quelli conosciuti.",
                    action = "Inserisci il CAP", onAction = openProfile,
                )
                Heading("Dove conviene")
                Advice(current)
                Heading(current.place?.let { "Vicino a $it" } ?: "Catene")
                Shelf {
                    current.rows.forEachIndexed { index, row ->
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        ChainLine(current, row) { selected = row.chain }
                    }
                }
                TextButton(openSources, Modifier.padding(top = 12.dp)) { Text("Da dove vengono questi dati") }
            }
        }
    }
    current.rows.firstOrNull { it.chain == selected }?.let { ChainSheet(current, it, viewModel::choose) { selected = null } }
}

@Composable
private fun Advice(state: StoresState) {
    val text = when (val advice = state.advice) {
        StoreAdvice.NoPreferredStore -> "Scegli un supermercato qui sotto: la lista userà i suoi prezzi, quando ci sono."
        is StoreAdvice.InsufficientData ->
            "Non ho abbastanza prezzi verificati per confrontare i negozi: ne servono almeno ${advice.requiredLines} in comune, oggi sono ${advice.comparableLines}. " +
                "Segna i prezzi che paghi nella lista e il confronto migliora."
        is StoreAdvice.StayHere -> "Conviene fare tutta la spesa da ${advice.chain.label}. " +
            (advice.bestAlternative?.let { "Passare anche da ${it.label} non farebbe risparmiare abbastanza." } ?: "Negli altri negozi non risultano prezzi migliori.")
        is StoreAdvice.AddSecondStore -> return SecondStore(advice)
    }
    Notice(text)
}

@Composable
private fun SecondStore(advice: StoreAdvice.AddSecondStore) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val travel = advice.travelCents
    Notice(
        if (travel == null) "Risparmi ${Format.euro(advice.grossCents)}, ma non conosco la distanza: valuta tu il viaggio."
        else "Risparmi ${Format.euro(advice.netCents)}, già tolti ${Format.euro(travel)} di viaggio (${Format.number(advice.distanceKm ?: 0.0)} km in linea d'aria).",
        title = "Conviene passare anche da ${advice.chain.label}",
    )
    Shelf {
        for (line in advice.lines) ListRow(line.ingredient.name, detail = "${Format.euro(line.hereCents)} nel tuo negozio", trailing = { PriceTag(line.thereCents, true) })
    }
}

@Composable
private fun ChainLine(state: StoresState, row: ChainRow, onClick: () -> Unit) {
    val nearest = row.nearby.firstOrNull()
    val estimate = row.estimate
    ListRow(
        row.chain.label + if (row.chain == state.space.profile.preferredChain) ", il tuo negozio" else "",
        detail = listOfNotNull(
            nearest?.let { "${it.store.address.ifEmpty { it.store.city }}, a ${Format.number(it.distanceKm)} km" }
                ?: if (state.place != null) "Nessun negozio trovato entro 15 km" else null,
            when {
                estimate.lines == 0 -> null
                estimate.verifiedLines == 0 -> "Nessun prezzo verificato per la tua lista"
                else -> "Prezzi verificati: ${estimate.verifiedLines} su ${estimate.lines}"
            },
        ).joinToString(". "),
        onClick = onClick,
        // Un totale fatto quasi solo di stime sembrerebbe un confronto e non lo è.
        trailing = if (estimate.coverage >= 0.5) ({ PriceTag(estimate.totalCents, true) }) else null,
    )
}

@Composable
private fun ChainSheet(state: StoresState, row: ChainRow, choose: (ChainId) -> Unit, close: () -> Unit) = Sheet(close) {
    val context = LocalContext.current
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
        Text(row.chain.label, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.headlineSmall)
        Text(
            if (row.nearby.isEmpty()) "Nessun punto vendita da mostrare." else "${count(row.nearby.size, "punto vendita più vicino", "punti vendita più vicini")}. Le distanze sono in linea d'aria.",
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for (nearby in row.nearby) ListRow(
            nearby.store.address.ifEmpty { nearby.store.name }, detail = "${nearby.store.city}, ${Format.number(nearby.distanceKm)} km",
            onClick = { openMap(context, nearby.store) }, trailing = { Glyph(R.drawable.ic_location_on, "Apri nella mappa", tint = MaterialTheme.colorScheme.primary) },
        )
        Row(Modifier.padding(16.dp)) {
            Button({
                choose(row.chain)
                close()
            }, Modifier.fillMaxWidth(), enabled = row.chain != state.space.profile.preferredChain) {
                Text(if (row.chain == state.space.profile.preferredChain) "Già scelto per questa spesa" else "Fai la spesa qui")
            }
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
