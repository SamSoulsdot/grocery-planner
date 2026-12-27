package it.groceryplanner.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import it.groceryplanner.app.R
import it.groceryplanner.app.data.GroceryRepository
import it.groceryplanner.app.ui.Dates
import it.groceryplanner.app.ui.LocalContainer
import it.groceryplanner.app.ui.RecipeRoute
import it.groceryplanner.app.ui.ShowMessages
import it.groceryplanner.app.ui.WorkspaceViewModel
import it.groceryplanner.app.ui.appViewModel
import it.groceryplanner.app.ui.components.BigPriceTag
import it.groceryplanner.app.ui.components.BudgetBar
import it.groceryplanner.app.ui.components.Empty
import it.groceryplanner.app.ui.components.ListRow
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.Notice
import it.groceryplanner.app.ui.components.NoticeTone
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.Shelf
import it.groceryplanner.app.ui.count
import it.groceryplanner.app.ui.theme.LocalLabelColors
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.MealPlan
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

@Composable
fun HomeScreen(
    openPlan: () -> Unit, openList: () -> Unit, openRecipe: (RecipeRoute) -> Unit,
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
    Screen("Settimana ${Dates.range(plan.startDate, plan.endDate)}") { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding), Arrangement.spacedBy(16.dp)) {
            Budget(space)
            if (space.conflicts.isNotEmpty()) Notice(
                "Non rispettano più le tue preferenze o allergie.", title = count(space.conflicts.size, "ricetta da cambiare", "ricette da cambiare"),
                tone = NoticeTone.PROBLEM, action = "Sostituisci", onAction = viewModel::resolveConflicts,
            )
            if (space.planEnded) {
                Notice("Il piano è terminato ${Dates.long(plan.endDate).lowercase()}.", action = "Prepara la prossima settimana", onAction = openPlan)
            } else if (space.remainingCents < 0) {
                Notice(
                    "La spesa prevista supera il budget di ${Format.euro(-space.remainingCents)}.", tone = NoticeTone.WARNING,
                    action = "Vedi come rientrare", onAction = openPlan,
                )
            }
            Shelf {
                val next = space.nextMeal(LocalContainer.current.time())
                val recipe = next?.recipeId?.let(space.catalog.recipes::get)
                if (next != null && recipe != null) ListRow(
                    recipe.title, icon = R.drawable.ic_restaurant,
                    detail = "${Dates.day(plan.date(next.slot), space.today)} a ${next.slot.type.label.lowercase()}, ${Format.minutes(recipe.totalMinutes)}",
                    onClick = { openRecipe(RecipeRoute(recipe.id, next.servings, next.slot)) },
                )
                ListRow(planStatus(plan), icon = R.drawable.ic_calendar_month, detail = "Vedi o cambia i pasti", onClick = openPlan)
                val list = space.list
                ListRow(
                    if (list.count == 0) "Non serve comprare nulla" else if (list.checkedCount == list.count) "Spesa completata" else "Lista della spesa",
                    icon = R.drawable.ic_shopping_cart, onClick = openList,
                    detail = "${list.checkedCount} su ${count(list.count, "prodotto", "prodotti")} nel carrello",
                )
            }
        }
    }
}

private fun planStatus(plan: MealPlan): String {
    val home = plan.meals.filter { it.recipeId != null }
    val done = home.count { it.done }
    return if (done == 0) "${count(home.size, "pasto", "pasti")} in programma" else "$done ${if (done == 1) "pasto cucinato" else "pasti cucinati"} su ${home.size}"
}

@Composable
private fun Budget(space: Workspace) {
    val verified = space.list.lines.count { it.quote.status == PriceStatus.VERIFIED || it.paidCents != null }
    val total = space.list.lines.size
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BigPriceTag(space.spendCents, verified * 2 > total, "Spesa prevista")
        BudgetBar(space.spendCents, space.profile.weeklyBudgetCents)
        val budget = Format.euro(space.profile.weeklyBudgetCents)
        if (space.remainingCents >= 0) {
            Text("Restano ${Format.euro(space.remainingCents)} su $budget", style = MaterialTheme.typography.titleMedium)
        } else {
            Text("${Format.euro(-space.remainingCents)} oltre il budget di $budget", style = MaterialTheme.typography.titleMedium, color = LocalLabelColors.current.over)
        }
        Text(
            when {
                total == 0 -> "Hai già in casa tutto quello che serve."
                verified == 0 -> "Il totale è una stima: nessun prodotto ha ancora un prezzo verificato."
                verified == total -> "Tutti i prezzi sono verificati."
                else -> "${count(verified, "prezzo verificato", "prezzi verificati")} su $total, gli altri sono stime."
            },
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
