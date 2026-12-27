package it.groceryplanner.app.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import it.groceryplanner.app.BuildConfig
import it.groceryplanner.app.R
import it.groceryplanner.app.data.GroceryRepository
import it.groceryplanner.app.data.Preferences
import it.groceryplanner.app.data.PriceStore
import it.groceryplanner.app.data.ThemeChoice
import it.groceryplanner.app.sync.AccountManager
import it.groceryplanner.app.sync.AccountState
import it.groceryplanner.app.ui.AccountRoute
import it.groceryplanner.app.ui.Dates
import it.groceryplanner.app.ui.EditProfileRoute
import it.groceryplanner.app.ui.PantryRoute
import it.groceryplanner.app.ui.PricesRoute
import it.groceryplanner.app.ui.ShowMessages
import it.groceryplanner.app.ui.SourcesRoute
import it.groceryplanner.app.ui.WorkspaceViewModel
import it.groceryplanner.app.ui.appViewModel
import it.groceryplanner.app.ui.capitalised
import it.groceryplanner.app.ui.components.Choices
import it.groceryplanner.app.ui.components.FoodFields
import it.groceryplanner.app.ui.components.Glyph
import it.groceryplanner.app.ui.components.Heading
import it.groceryplanner.app.ui.components.HouseholdFields
import it.groceryplanner.app.ui.components.IngredientPicker
import it.groceryplanner.app.ui.components.ListRow
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.MoneyFields
import it.groceryplanner.app.ui.components.PriceTag
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.Sheet
import it.groceryplanner.app.ui.components.Shelf
import it.groceryplanner.app.ui.components.Stepper
import it.groceryplanner.app.ui.count
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.Ingredient
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.PantryItem
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.price.PriceRecord
import kotlin.math.roundToLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProfileViewModel(
    repository: GroceryRepository, private val preferences: Preferences, account: AccountManager, private val prices: PriceStore,
) : WorkspaceViewModel(repository) {
    val theme: StateFlow<ThemeChoice> = preferences.theme.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeChoice.SYSTEM)
    val account: StateFlow<AccountState?> = account.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val userPrices: StateFlow<List<PriceRecord>> = prices.user.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val finished = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = finished.asStateFlow()

    fun theme(choice: ThemeChoice) {
        viewModelScope.launch { preferences.setTheme(choice) }
    }

    fun save(profile: Profile) {
        viewModelScope.launch {
            val change = repository.change { space ->
                val old = space.user.profile
                val updated = space.withProfile(profile)
                // Un nuovo supermercato abituale vale subito anche per la spesa in corso.
                val user = if (old?.preferredChain != profile.preferredChain) updated.user.copy(shopping = updated.user.shopping.copy(chain = null)) else updated.user
                user to updated
            }
            when {
                change.noRecipes != null -> say("Profilo salvato. Per alcuni pasti non ci sono ricette adatte: controlla il piano")
                change.replacedMeals > 0 -> say("Profilo salvato. ${count(change.replacedMeals, "pasto cambiato", "pasti cambiati")} nel piano")
                else -> say("Profilo salvato")
            }
            finished.value = true
        }
    }

    fun pantry(change: (Pantry) -> Pantry) = edit { it.user.copy(pantry = change(it.pantry)) }

    fun removePrice(record: PriceRecord) {
        viewModelScope.launch { repository.removePrice(record) }
    }
}

@Composable
private fun profileViewModel(key: String? = null): ProfileViewModel =
    appViewModel(key) { ProfileViewModel(it.repository, it.preferences, it.account, it.prices) }

@Composable
fun ProfileScreen(open: (Any) -> Unit, viewModel: ProfileViewModel = profileViewModel()) {
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val account by viewModel.account.collectAsStateWithLifecycle()
    val prices by viewModel.userPrices.collectAsStateWithLifecycle()
    val space = workspace ?: return Loading()
    val profile = space.user.profile ?: return Loading()
    Screen("Profilo") { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
            Shelf {
                ListRow("Preferenze", detail = summary(profile, space.catalog.ingredients), icon = R.drawable.ic_edit, onClick = { open(EditProfileRoute) })
                ListRow(
                    "Dispensa", icon = R.drawable.ic_kitchen, onClick = { open(PantryRoute) },
                    detail = if (space.pantry.items.isEmpty()) "Segna quello che hai già" else count(space.pantry.items.size, "prodotto", "prodotti"),
                )
                ListRow(
                    "Prezzi che hai segnato", icon = R.drawable.ic_shopping_cart, onClick = { open(PricesRoute) },
                    detail = if (prices.isEmpty()) "Nessuno, si aggiungono dalla lista" else count(prices.size, "prezzo", "prezzi"),
                )
                ListRow("Account", detail = accountSummary(account), icon = R.drawable.ic_sync, onClick = { open(AccountRoute) })
            }
            Heading("Aspetto")
            Choices(ThemeChoice.entries, { it == theme }, { it.label }, viewModel::theme)
            Heading("Informazioni")
            Shelf {
                ListRow("Fonti e licenze", detail = "Ricette, prezzi, negozi e prodotti", icon = R.drawable.ic_info, onClick = { open(SourcesRoute) })
            }
            Text(
                "Versione ${BuildConfig.VERSION_NAME}, catalogo ${space.catalog.data.version}", Modifier.padding(top = 16.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun summary(profile: Profile, ingredients: Map<String, Ingredient>): String = listOfNotNull(
    "${count(profile.people, "persona", "persone")}, ${count(profile.planDays, "giorno", "giorni")}, ${Format.euro(profile.weeklyBudgetCents)} a settimana",
    "Alimentazione ${profile.diet.label.lowercase()}",
    profile.avoidAllergens.takeIf { it.isNotEmpty() }?.sortedBy { it.ordinal }?.joinToString(", ") { it.label.lowercase() }?.let { "Allergie: $it" },
    profile.dislikedIngredients.mapNotNull { ingredients[it]?.name?.lowercase() }.sorted().takeIf { it.isNotEmpty() }?.joinToString(", ")?.let { "Esclusi: $it" },
).joinToString(". ")

private fun accountSummary(state: AccountState?): String = when (state) {
    null -> ""
    AccountState.NotConfigured -> "I dati restano solo su questo telefono"
    AccountState.SignedOut -> "Accedi per ritrovare i dati su altri telefoni"
    is AccountState.SignedIn -> when {
        state.otherOwner -> "Serve una tua scelta per sincronizzare"
        state.lastError != null -> state.lastError
        state.pending > 0 -> "Modifiche da sincronizzare"
        else -> "Sincronizzato"
    }
}

@Composable
fun EditProfileScreen(onBack: () -> Unit, viewModel: ProfileViewModel = profileViewModel("edit")) {
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    ShowMessages(viewModel.messages)
    val space = workspace ?: return Loading()
    val original = space.user.profile ?: return Loading()
    var profile by remember { mutableStateOf(original) }
    var leaving by remember { mutableStateOf(false) }
    val problem = profile.problems().firstOrNull()
    val leave = { if (profile == original) onBack() else leaving = true }
    LaunchedEffect(saved) { if (saved) onBack() }
    BackHandler(profile != original) { leaving = true }
    Screen(
        "Preferenze", onBack = leave,
        bottom = {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                if (problem != null) Text(problem, Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.error)
                Button({ viewModel.save(profile) }, Modifier.fillMaxWidth(), enabled = problem == null && profile != original) { Text("Salva") }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(padding)) {
            Heading("A tavola")
            HouseholdFields(profile) { profile = it }
            Heading("Spesa")
            MoneyFields(profile) { profile = it }
            Stepper("Costo di viaggio al km", profile.travelCentsPerKm, 0..100, { profile = profile.copy(travelCentsPerKm = it) }, step = 5, text = { Format.euro(it.toLong()) })
            Heading("Cibo")
            FoodFields(profile, space.catalog) { profile = it }
        }
    }
    if (leaving) AlertDialog(
        { leaving = false }, title = { Text("Uscire senza salvare?") }, text = { Text("Le modifiche alle preferenze andranno perse.") },
        confirmButton = { TextButton(onBack) { Text("Esci") } }, dismissButton = { TextButton({ leaving = false }) { Text("Continua a modificare") } },
    )
}

@Composable
fun PantryScreen(onBack: () -> Unit, viewModel: ProfileViewModel = profileViewModel("pantry")) {
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<PantryItem?>(null) }
    val space = workspace ?: return Loading()
    val pantry = space.pantry
    Screen("Dispensa", onBack = onBack) { padding ->
        LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = padding) {
            item {
                Text(
                    "Quello che segni qui non finisce nella lista. Senza quantità vale come sufficiente per tutta la settimana.",
                    Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyLarge,
                )
                IngredientPicker(space.catalog, emptySet(), "Aggiungi un prodotto", { item -> viewModel.pantry { it.with(PantryItem(item.id)) } }, {})
                val missing = Pantry.BASICS.filter { pantry.find(it) == null }
                if (missing.isNotEmpty()) {
                    Heading("Prodotti base")
                    Choices(missing, { false }, { space.catalog.ingredient(it).name }, { id -> viewModel.pantry { it.with(PantryItem(id)) } })
                }
                if (pantry.items.isNotEmpty()) Heading("In casa")
            }
            items(pantry.items.filter { it.ingredientId in space.catalog.ingredients }.sortedBy { space.catalog.ingredient(it.ingredientId).name }, key = { it.ingredientId }) { item ->
                val ingredient = space.catalog.ingredient(item.ingredientId)
                ListRow(
                    ingredient.name, Modifier.animateItem(), detail = item.amount?.let { Format.amount(it, ingredient) } ?: "Ne ho abbastanza", onClick = { editing = item },
                    trailing = { IconButton({ viewModel.pantry { it.without(item.ingredientId) } }) { Glyph(R.drawable.ic_delete, "Togli ${ingredient.name}") } },
                )
            }
        }
    }
    editing?.let { item ->
        PantrySheet(space.catalog.ingredient(item.ingredientId), item, { amount -> viewModel.pantry { it.with(PantryItem(item.ingredientId, amount)) } }) { editing = null }
    }
}

@Composable
private fun PantrySheet(ingredient: Ingredient, item: PantryItem, save: (Double?) -> Unit, close: () -> Unit) = Sheet(close) {
    var text by remember(item) { mutableStateOf(item.amount?.let { Format.number(it) }.orEmpty()) }
    val value = Format.parseNumber(text)
    Column(
        Modifier.verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(ingredient.name, style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Quantità in ${ingredient.unit.symbol}") }, singleLine = true,
            isError = text.isNotEmpty() && value == null, supportingText = { Text("Lascia vuoto se ne hai abbastanza") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        Button({
            save(value)
            close()
        }, Modifier.fillMaxWidth(), enabled = text.isEmpty() || (value ?: 0.0) > 0) { Text("Salva") }
    }
}

@Composable
fun PricesScreen(onBack: () -> Unit, viewModel: ProfileViewModel = profileViewModel("prices")) {
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    val prices by viewModel.userPrices.collectAsStateWithLifecycle()
    val space = workspace ?: return Loading()
    Screen("Prezzi che hai segnato", onBack = onBack) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item {
                Text(
                    if (prices.isEmpty()) "Quando metti un prodotto nel carrello puoi scrivere quanto l'hai pagato: da lì i calcoli usano il prezzo vero al posto della stima."
                    else "Valgono per 90 giorni, poi tornano le stime. Gli altri utenti non li vedono.",
                    Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyLarge,
                )
            }
            items(prices.sortedByDescending { it.observedOn }) { record ->
                val ingredient = space.catalog.ingredients[record.ingredientId]
                ListRow(
                    ingredient?.name ?: record.ingredientId,
                    detail = "${record.chain.label}, ${ingredient?.let { Format.amount(record.amount, it.unit) } ?: Format.number(record.amount)}, ${Dates.full(record.observedOn)}",
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            PriceTag((record.price * 100).roundToLong(), true)
                            IconButton({ viewModel.removePrice(record) }) { Glyph(R.drawable.ic_delete, "Elimina il prezzo") }
                        }
                    },
                )
            }
        }
    }
}

@Composable
fun SourcesScreen(onBack: () -> Unit, viewModel: ProfileViewModel = profileViewModel("sources")) {
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    val space = workspace ?: return Loading()
    val links = LocalUriHandler.current
    Screen("Fonti e licenze", onBack = onBack) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item {
                Heading("Ricette")
                for (source in space.catalog.recipes.values.map { it.source }.distinctBy { it.name }) Text(
                    "${space.catalog.recipes.size} ricette da ${source.name}, licenza ${source.license}. In ogni ricetta trovi autore e originale.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Heading("Negozi")
                Text("Overture Maps Foundation, licenze CDLA-Permissive 2.0, Apache 2.0 e CC0 1.0. Posizioni dichiarate dalla fonte, possono essere vecchie.", style = MaterialTheme.typography.bodyLarge)
                Heading("Prodotti")
                Text("© contributori Open Food Facts, licenza ODbL 1.0. Che un prodotto sia associato a una catena non significa che sia a scaffale.", style = MaterialTheme.typography.bodyLarge)
                ListRow("openfoodfacts.org", onClick = { links.openUri("https://world.openfoodfacts.org") }, trailing = { Glyph(R.drawable.ic_open_in_new, null) })
                Heading("Prezzi di riferimento")
                Text("Servono solo a stimare il costo e sono uguali per tutte le catene.", style = MaterialTheme.typography.bodyLarge)
            }
            items(space.catalog.references.values.toList(), key = { it.id }) { reference ->
                val url = reference.url
                ListRow(
                    reference.source.capitalised(), detail = "${reference.area}, ${reference.period}. ${reference.note}",
                    onClick = url?.let { { links.openUri(it) } }, trailing = url?.let { { Glyph(R.drawable.ic_open_in_new, "Apri la fonte") } },
                )
            }
            item {
                Heading("Caratteri e icone")
                Text("Barlow e Barlow Condensed, SIL Open Font License 1.1. Material Symbols, Apache 2.0.", style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
