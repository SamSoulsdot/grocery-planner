package it.groceryplanner.app.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import it.groceryplanner.app.data.GroceryRepository
import it.groceryplanner.app.ui.Dates
import it.groceryplanner.app.ui.RecipeRoute
import it.groceryplanner.app.ui.WorkspaceViewModel
import it.groceryplanner.app.ui.appViewModel
import it.groceryplanner.app.ui.capitalised
import it.groceryplanner.app.ui.components.Choice
import it.groceryplanner.app.ui.components.FilterRow
import it.groceryplanner.app.ui.components.Heading
import it.groceryplanner.app.ui.components.ListRow
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.Muted
import it.groceryplanner.app.ui.components.Notice
import it.groceryplanner.app.ui.components.Price
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.SearchField
import it.groceryplanner.app.ui.components.panel
import it.groceryplanner.app.ui.count
import it.groceryplanner.app.ui.list.quantityText
import it.groceryplanner.app.ui.theme.Space
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.CuisineFamily
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.family
import it.groceryplanner.core.price.PriceStatus
import it.groceryplanner.core.search.RecipeMatch
import it.groceryplanner.core.search.SearchResults
import it.groceryplanner.core.search.search
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class SearchState(val space: Workspace, val results: SearchResults)

class SearchViewModel(repository: GroceryRepository, dispatcher: CoroutineDispatcher = Dispatchers.Default) : WorkspaceViewModel(repository) {
    private val text = MutableStateFlow("")
    val state: StateFlow<SearchState?> = combine(repository.workspace, text) { space, query -> SearchState(space, space.search(query)) }
        .flowOn(dispatcher).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun search(query: String) {
        text.value = query
    }
}

/** Scorciatoie: scrivono una parola nella ricerca, così si impara anche a farlo da soli. */
private val SHORTCUTS = listOf("veloce", "vegetariano", "proteico", "fibre", "vitamine")

@Composable
fun SearchScreen(onBack: () -> Unit, openRecipe: (RecipeRoute) -> Unit, openList: () -> Unit, viewModel: SearchViewModel = appViewModel { SearchViewModel(it.repository) }) {
    val current by viewModel.state.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var family by rememberSaveable { mutableStateOf<CuisineFamily?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(text) { viewModel.search(text) }
    Screen("Cerca", onBack = onBack) { padding ->
        val state = current ?: return@Screen Loading()
        val (space, results) = state
        val withNutrition = remember(space.catalog) { space.catalog.recipes.values.any { it.nutrition != null } }
        val recipes = results.recipes.filter { family == null || it.recipe.family == family }
        LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = padding) {
            item(key = "campo") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SearchField(text, { text = it }, "Per esempio: ceci senza cipolla", Modifier.focusRequester(focus))
                    FilterRow {
                        for (word in if (withNutrition) SHORTCUTS else SHORTCUTS.take(2)) {
                            val on = word in text.lowercase().split(' ')
                            Choice(word.replaceFirstChar(Char::uppercase), on) {
                                text = (if (on) text.split(' ').filterNot { it.equals(word, true) } else text.trim().split(' ') + word).filter { it.isNotEmpty() }.joinToString(" ")
                            }
                        }
                    }
                    FilterRow {
                        val families = remember(space.catalog) { space.catalog.recipes.values.map { it.family }.distinct().sorted() }
                        Choice("Tutte le cucine", family == null, multiple = false) { family = null }
                        for (option in families) Choice(option.label, family == option, multiple = false) { family = option }
                    }
                    if (results.query.explanation.isNotEmpty()) Muted("Cerco ricette: ${results.query.explanation.joinToString(", ")}.")
                }
            }
            if (results.meals.isNotEmpty()) {
                item(key = "piano") { Heading("Nel tuo piano") }
                panel(results.meals, { (meal, _) -> "piano-${meal.slot.day}-${meal.slot.type}" }) { (meal, recipe) ->
                    ListRow(
                        recipe.title, detail = "${Dates.day(checkNotNull(space.plan).date(meal.slot), space.today)}, ${meal.slot.type.label.lowercase()}",
                        onClick = { openRecipe(RecipeRoute(recipe.id, meal.servings, meal.slot)) },
                    )
                }
            }
            if (results.lines.isNotEmpty()) {
                item(key = "lista") { Heading("Nella lista della spesa") }
                panel(results.lines, { "lista-${it.id}" }) { line ->
                    ListRow(
                        line.ingredient.name, detail = line.quantityText() + if (line.checked) ", già nel carrello" else "", onClick = openList,
                        trailing = { Price(line.cents, line.paidCents != null || line.quote.status == PriceStatus.VERIFIED) },
                    )
                }
            }
            if (results.pantry.isNotEmpty()) item(key = "dispensa") {
                Heading("In dispensa")
                Text(results.pantry.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodyLarge)
            }
            recipes(space, recipes, openRecipe)
            if (recipes.isEmpty() && results.meals.isEmpty() && results.lines.isEmpty() && results.pantry.isEmpty()) item(key = "nulla") {
                Notice("Prova con meno parole o con un'altra cucina.", Modifier.padding(top = Space.l), title = "Non ho trovato nulla")
            }
        }
    }
}

private fun LazyListScope.recipes(space: Workspace, matches: List<RecipeMatch>, open: (RecipeRoute) -> Unit) {
    val (good, others) = matches.partition { it.allowed }
    if (good.isNotEmpty()) {
        item(key = "ricette") { Heading(count(good.size, "ricetta adatta a te", "ricette adatte a te")) }
        panel(good, { "ricetta-${it.recipe.id}" }) { RecipeRow(space, it, open) }
    }
    if (others.isNotEmpty()) {
        item(key = "altre") {
            Heading(count(others.size, "ricetta fuori dalle tue preferenze", "ricette fuori dalle tue preferenze"))
            Muted("Per tempo, dieta, allergie o alimenti esclusi. Il piano non le propone mai.", Modifier.padding(bottom = Space.s))
        }
        panel(others, { "ricetta-${it.recipe.id}" }) { RecipeRow(space, it, open) }
    }
}

@Composable
private fun RecipeRow(space: Workspace, match: RecipeMatch, open: (RecipeRoute) -> Unit) = ListRow(
    match.recipe.title, detail = "${Format.time(match.recipe).capitalised()}, cucina ${match.recipe.cuisine}" +
        (if (match.because.isEmpty()) "" else ", con ${match.because.joinToString(" e ") { it.substringBefore(" (").lowercase() }}") + if (match.planned) ". Già nel piano" else "",
    onClick = { open(RecipeRoute(match.recipe.id, space.profile.people)) },
)
