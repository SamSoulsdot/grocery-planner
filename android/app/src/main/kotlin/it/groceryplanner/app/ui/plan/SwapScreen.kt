package it.groceryplanner.app.ui.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.groceryplanner.app.ui.RecipeRoute
import it.groceryplanner.app.ui.appViewModel
import it.groceryplanner.app.ui.capitalised
import it.groceryplanner.app.ui.components.Choice
import it.groceryplanner.app.ui.components.FilterRow
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.Muted
import it.groceryplanner.app.ui.components.Notice
import it.groceryplanner.app.ui.components.OutlinedButton
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.SearchField
import it.groceryplanner.app.ui.components.panel
import it.groceryplanner.app.ui.components.ruled
import it.groceryplanner.app.ui.theme.LocalTones
import it.groceryplanner.app.ui.theme.Space
import it.groceryplanner.core.model.CuisineFamily
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.Slot
import it.groceryplanner.core.model.family
import it.groceryplanner.core.search.Query

private enum class Order(val label: String) { BEST("Più adatte"), CHEAP("Più economiche"), FAST("Più veloci") }

@Composable
fun SwapScreen(
    slot: Slot, onBack: () -> Unit, openRecipe: (RecipeRoute) -> Unit,
    viewModel: SwapViewModel = appViewModel("swap-$slot") { SwapViewModel(it.repository, slot) },
) {
    val options by viewModel.options.collectAsStateWithLifecycle()
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    val done by viewModel.done.collectAsStateWithLifecycle()
    var order by rememberSaveable { mutableStateOf(Order.BEST) }
    var query by rememberSaveable { mutableStateOf("") }
    var family by rememberSaveable { mutableStateOf<CuisineFamily?>(null) }
    LaunchedEffect(done) { if (done) onBack() }
    Screen("Cambia ${slot.type.label.lowercase()}", onBack = onBack) { padding ->
        val all = options ?: return@Screen Loading()
        val meal = workspace?.plan?.meal(slot)
        val planned = workspace?.plan?.meals.orEmpty().mapNotNull { it.recipeId }.toSet()
        val catalog = workspace?.catalog ?: return@Screen Loading()
        val search = remember(query) { Query(query) }
        val shown = all.filter { search.matches(it.recipe, catalog) && (family == null || it.recipe.family == family) }.let { list ->
            when (order) {
                Order.BEST -> list
                Order.CHEAP -> list.sortedBy { it.costCents }
                Order.FAST -> list.sortedBy { it.recipe.prudentMinutes }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SearchField(query, { query = it }, "Per esempio: pollo veloce")
                    FilterRow { for (option in Order.entries) Choice(option.label, option == order, multiple = false) { order = option } }
                    FilterRow {
                        Choice("Tutte le cucine", family == null, multiple = false) { family = null }
                        for (option in all.map { it.recipe.family }.distinct().sorted()) Choice(option.label, option == family, multiple = false) { family = option }
                    }
                    Muted("Il costo indica quanto cambia la spesa di tutta la settimana.", Modifier.padding(bottom = Space.s))
                }
                if (shown.isEmpty()) Notice(
                    if (all.isEmpty()) "Nessun'altra ricetta rispetta le tue preferenze." else "Nessuna ricetta trovata per \"$query\".",
                )
            }
            panel(shown, { it.recipe.id }) { option ->
                val recipe = option.recipe
                val scheme = MaterialTheme.colorScheme
                Row(
                    Modifier.fillMaxWidth().ruled(scheme.outlineVariant)
                        .clickable(onClickLabel = "Apri la ricetta") { openRecipe(RecipeRoute(recipe.id, meal?.servings ?: recipe.servings)) }.padding(horizontal = Space.l, vertical = Space.m),
                    Arrangement.spacedBy(Space.m), Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                        Text(recipe.title, style = MaterialTheme.typography.titleMedium)
                        Muted("${Format.time(recipe).capitalised()}, cucina ${recipe.cuisine}" + if (recipe.id in planned) ". Già nel piano" else "")
                        Text(
                            if (option.deltaCents == 0L) "Stesso costo" else "${Format.euroDelta(option.deltaCents)} sulla spesa", style = MaterialTheme.typography.titleSmall,
                            color = if (option.deltaCents < 0) LocalTones.current.sage else scheme.onSurface,
                        )
                    }
                    OutlinedButton({ viewModel.choose(option) }, compact = true) { Text("Scegli") }
                }
            }
        }
    }
}
