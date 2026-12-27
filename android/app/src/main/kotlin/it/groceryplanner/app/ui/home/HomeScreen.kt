package it.groceryplanner.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import it.groceryplanner.app.data.GroceryRepository
import it.groceryplanner.app.ui.Dates
import it.groceryplanner.app.ui.LocalContainer
import it.groceryplanner.app.ui.RecipeRoute
import it.groceryplanner.app.ui.ShowMessages
import it.groceryplanner.app.ui.WorkspaceViewModel
import it.groceryplanner.app.ui.appViewModel
import it.groceryplanner.app.ui.components.BudgetBar
import it.groceryplanner.app.ui.components.Button
import it.groceryplanner.app.ui.components.Empty
import it.groceryplanner.app.ui.components.Heading
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.MARGIN
import it.groceryplanner.app.ui.components.Muted
import it.groceryplanner.app.ui.components.Notice
import it.groceryplanner.app.ui.components.NoticeTone
import it.groceryplanner.app.ui.components.OutlinedButton
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.SearchButton
import it.groceryplanner.app.ui.components.TileBand
import it.groceryplanner.app.ui.components.lemonButton
import it.groceryplanner.app.ui.components.outdent
import it.groceryplanner.app.ui.count
import it.groceryplanner.app.ui.theme.LocalGlaze
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.MealType
import it.groceryplanner.core.model.PlannedMeal
import it.groceryplanner.core.model.Recipe
import it.groceryplanner.core.model.Slot
import it.groceryplanner.core.price.PriceStatus
import kotlinx.coroutines.launch

class HomeViewModel(repository: GroceryRepository) : WorkspaceViewModel(repository) {
    fun createPlan() {
        viewModelScope.launch {
            val change = repository.change { space -> space.newPlan(space.today).let { it.user to it } }
            if (change.noRecipes != null) say("Nessuna ricetta rispetta tutte le preferenze. Prova ad aumentare il tempo o a togliere un'esclusione")
        }
    }

    fun resolveConflicts() {
        viewModelScope.launch {
            val change = repository.change { space -> space.resolveConflicts().let { it.user to it } }
            say("${count(change.replacedMeals, "pasto sostituito", "pasti sostituiti")}. Lista e costi aggiornati")
        }
    }
}

/** Le tre domande di ogni giorno, in quest'ordine: che cosa mangio, quanto spendo, che cosa manca. */
@Composable
fun HomeScreen(
    openPlan: () -> Unit, openList: () -> Unit, openRecipe: (RecipeRoute) -> Unit, openSwap: (Slot) -> Unit, openSearch: () -> Unit,
    viewModel: HomeViewModel = appViewModel { HomeViewModel(it.repository) },
) {
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    ShowMessages(viewModel.messages)
    val space = workspace ?: return Loading()
    val plan = space.plan
    if (plan == null) {
        Empty("La settimana è ancora vuota", "Preparo un piano con le tue preferenze e calcolo la spesa.", "Prepara la settimana", viewModel::createPlan)
        return
    }
    Screen(Dates.long(space.today)) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
            SearchButton("Cerca un piatto o un ingrediente", openSearch, Modifier.padding(bottom = 16.dp))
            val next = space.nextMeal(LocalContainer.current.time())
            val recipe = next?.recipeId?.let(space.catalog.recipes::get)
            if (next != null && recipe != null) NextMeal(space, next, recipe, { openRecipe(RecipeRoute(recipe.id, next.servings, next.slot)) }) { openSwap(next.slot) }
            else WeekDone(space, openPlan)

            if (space.conflicts.isNotEmpty()) Notice(
                "Non rispettano più le tue preferenze o allergie.", Modifier.padding(top = 16.dp),
                title = count(space.conflicts.size, "ricetta da cambiare", "ricette da cambiare"),
                tone = NoticeTone.PROBLEM, action = "Sostituisci", onAction = viewModel::resolveConflicts,
            )
            if (next != null) Later(space, next, openRecipe)
            Budget(space, openPlan)
            ToBuy(space, openList)
        }
    }
}

@Composable
private fun NextMeal(space: Workspace, meal: PlannedMeal, recipe: Recipe, open: () -> Unit, swap: () -> Unit) {
    val glaze = LocalGlaze.current
    val day = Dates.weekday(checkNotNull(space.plan).date(meal.slot), space.today)
    // Il pannello arriva ai bordi dello schermo, come un rivestimento.
    Column(Modifier.outdent(MARGIN).fillMaxWidth().background(glaze.panel)) {
        TileBand()
        Column(Modifier.padding(horizontal = MARGIN).padding(top = 16.dp, bottom = 20.dp)) {
            Text(if (day == "Oggi" && meal.slot.type == MealType.DINNER) "Stasera" else "$day a ${meal.slot.type.label.lowercase()}", style = MaterialTheme.typography.titleMedium, color = glaze.lemon)
            Text(recipe.title, Modifier.padding(top = 2.dp).semantics { heading() }, style = MaterialTheme.typography.headlineLarge, color = glaze.onPanel)
            Text(
                "${if (recipe.timeIsPartial) "Ci vogliono" else "Pronto in"} ${Format.time(recipe)}, cucina ${recipe.cuisine}", Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodyLarge, color = glaze.onPanelSoft,
            )
            FlowRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(open, colors = lemonButton()) { Text("Apri la ricetta") }
                OutlinedButton(swap, color = glaze.onPanel) { Text("Cambia") }
            }
        }
    }
}

@Composable
private fun WeekDone(space: Workspace, openPlan: () -> Unit) {
    val glaze = LocalGlaze.current
    Column(Modifier.outdent(MARGIN).fillMaxWidth().background(glaze.panel)) {
        TileBand()
        Column(Modifier.padding(horizontal = MARGIN).padding(top = 16.dp, bottom = 20.dp), Arrangement.spacedBy(12.dp)) {
            Text(
                if (space.planEnded) "La settimana è finita" else "Non c'è altro da cucinare", Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineLarge, color = glaze.onPanel,
            )
            Button(openPlan, colors = lemonButton()) { Text(if (space.planEnded) "Prepara la prossima settimana" else "Vedi il piano") }
        }
    }
}

/** I pasti dopo il prossimo, fino a domani sera. */
@Composable
private fun Later(space: Workspace, next: PlannedMeal, openRecipe: (RecipeRoute) -> Unit) {
    val plan = checkNotNull(space.plan)
    val meals = plan.meals.sortedBy { it.slot }.filter { it.slot > next.slot && !it.done && it.recipeId != null }.take(3)
    if (meals.isEmpty()) return
    Column(Modifier.padding(top = 14.dp)) {
        for (meal in meals) {
            val recipe = space.catalog.recipes[meal.recipeId] ?: continue
            Row(
                Modifier.outdent(8.dp).fillMaxWidth().clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button) { openRecipe(RecipeRoute(recipe.id, meal.servings, meal.slot)) }.padding(horizontal = 8.dp, vertical = 9.dp),
            ) {
                Text(
                    "${Dates.weekday(plan.date(meal.slot), space.today)}, ${meal.slot.type.label.lowercase()}", Modifier.width(126.dp).padding(top = 1.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(recipe.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun Budget(space: Workspace, openPlan: () -> Unit) {
    val verified = space.list.lines.count { it.quote.status == PriceStatus.VERIFIED || it.paidCents != null }
    val total = space.list.lines.size
    val over = space.remainingCents < 0
    val budget = Format.euro(space.profile.weeklyBudgetCents)
    Heading(
        if (over) "${Format.euro(-space.remainingCents)} oltre il budget" else "Restano ${Format.euro(space.remainingCents)}",
        action = if (over) "Vedi come rientrare" else null, onAction = openPlan,
    )
    BudgetBar(space.spendCents, space.profile.weeklyBudgetCents, Modifier.padding(top = 4.dp, bottom = 8.dp))
    Text("Spesa prevista ${Format.euro(space.spendCents)} su $budget", style = MaterialTheme.typography.bodyLarge)
    Muted(
        when {
            total == 0 -> "Hai già in casa tutto quello che serve."
            verified == 0 -> "È una stima: nessun prodotto ha ancora un prezzo verificato."
            verified == total -> "Tutti i prezzi sono verificati."
            else -> "${count(verified, "prezzo verificato", "prezzi verificati")} su $total, gli altri sono stime."
        },
        Modifier.padding(top = 3.dp),
    )
}

@Composable
private fun ToBuy(space: Workspace, openList: () -> Unit) {
    val list = space.list
    val left = list.count - list.checkedCount
    Heading(
        when {
            list.count == 0 -> "Non serve comprare nulla"
            left == 0 -> "Spesa completata"
            left == 1 -> "Manca un prodotto"
            else -> "Mancano $left prodotti"
        },
        action = "Apri la lista", onAction = openList,
    )
    Column(Modifier.outdent(8.dp).fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = openList).padding(horizontal = 8.dp, vertical = 4.dp)) {
        for ((department, lines) in list.departments) {
            val names = lines.filter { !it.checked }.map { it.ingredient.name.lowercase() }
            if (names.isEmpty()) continue
            Row(Modifier.padding(vertical = 5.dp)) {
                Text(department, Modifier.width(126.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Muted(names.take(3).joinToString(", ") + if (names.size > 3) " e ${count(names.size - 3, "altro", "altri")}" else "", Modifier.weight(1f))
            }
        }
    }
}
