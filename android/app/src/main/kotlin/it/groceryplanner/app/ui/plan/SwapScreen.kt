package it.groceryplanner.app.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.groceryplanner.app.ui.RecipeRoute
import it.groceryplanner.app.ui.appViewModel
import it.groceryplanner.app.ui.components.Choices
import it.groceryplanner.app.ui.components.ListRow
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.theme.LocalLabelColors
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.Slot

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
    LaunchedEffect(done) { if (done) onBack() }
    Screen("Cambia ${slot.type.label.lowercase()}", onBack = onBack) { padding ->
        val all = options ?: return@Screen Loading()
        val meal = workspace?.plan?.meal(slot)
        val planned = workspace?.plan?.meals.orEmpty().mapNotNull { it.recipeId }.toSet()
        val text = query.trim().lowercase()
        val shown = all.filter { text.isEmpty() || text in it.recipe.title.lowercase() || text in it.recipe.cuisine.lowercase() }.let { list ->
            when (order) {
                Order.BEST -> list
                Order.CHEAP -> list.sortedBy { it.costCents }
                Order.FAST -> list.sortedBy { it.recipe.totalMinutes }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Cerca per nome o cucina") }, singleLine = true)
                Choices(Order.entries, { it == order }, { it.label }, { order = it }, Modifier.padding(top = 8.dp))
                Text(
                    "Il costo indica quanto cambia la spesa di tutta la settimana.", Modifier.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (shown.isEmpty()) Text(
                    if (all.isEmpty()) "Nessun'altra ricetta rispetta le tue preferenze." else "Nessuna ricetta trovata per \"$query\".",
                    Modifier.padding(vertical = 16.dp), style = MaterialTheme.typography.bodyLarge,
                )
            }
            itemsIndexed(shown, key = { _, option -> option.recipe.id }) { index, option ->
                val top = if (index == 0) 12.dp else 0.dp
                val bottom = if (index == shown.lastIndex) 12.dp else 0.dp
                ListRow(
                    option.recipe.title,
                    Modifier.animateItem().clip(RoundedCornerShape(top, top, bottom, bottom)).background(MaterialTheme.colorScheme.surfaceContainerLowest),
                    detail = "${Format.minutes(option.recipe.totalMinutes)}, cucina ${option.recipe.cuisine}" + if (option.recipe.id in planned) ". Già nel piano" else "",
                    onClick = { openRecipe(RecipeRoute(option.recipe.id, meal?.servings ?: option.recipe.servings)) },
                    trailing = {
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.Center) {
                            Text(
                                Format.euroDelta(option.deltaCents), style = MaterialTheme.typography.titleSmall,
                                color = if (option.deltaCents > 0) LocalLabelColors.current.over else MaterialTheme.colorScheme.primary,
                            )
                            TextButton({ viewModel.choose(option) }) { Text("Scegli") }
                        }
                    },
                )
            }
        }
    }
}
