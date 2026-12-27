package it.groceryplanner.app.ui.plan

import androidx.lifecycle.viewModelScope
import it.groceryplanner.app.data.GroceryRepository
import it.groceryplanner.app.ui.WorkspaceViewModel
import it.groceryplanner.core.PlanChange
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.Slot
import it.groceryplanner.core.plan.BudgetAlternative
import it.groceryplanner.core.plan.BudgetCheck
import it.groceryplanner.core.plan.PlanResult
import it.groceryplanner.core.plan.SwapOption
import java.time.LocalDate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PlanViewModel(repository: GroceryRepository, dispatcher: CoroutineDispatcher = Dispatchers.Default) : WorkspaceViewModel(repository) {
    /** Calcolato fuori dal thread dell'interfaccia: con il budget superato cerca le alternative. */
    val budget: StateFlow<BudgetCheck?> = repository.workspace.mapLatest { it.budgetCheck() }.flowOn(dispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val working = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = working.asStateFlow()
    private val impossible = MutableStateFlow<PlanResult.NoRecipes?>(null)

    /** Nessuna ricetta rispetta i vincoli: la schermata spiega quali si possono allentare. */
    val noRecipes: StateFlow<PlanResult.NoRecipes?> = impossible.asStateFlow()

    fun dismissNoRecipes() {
        impossible.value = null
    }

    fun newPlan(start: LocalDate, keepLeftovers: Boolean) = change("Piano pronto. Lista e costi aggiornati") { it.newPlan(start, keepLeftovers) }

    fun apply(alternative: BudgetAlternative) = edit("Fatto. Lista e costi aggiornati") { it.apply(alternative) }

    fun place(slot: Slot, recipeId: String) = edit("Ricetta nel piano. Lista e costi aggiornati") { it.swap(slot, recipeId) }
    fun lock(slot: Slot) = edit { it.toggleLock(slot) }
    fun done(slot: Slot) = edit { it.toggleDone(slot) }
    fun servings(slot: Slot, servings: Int) = edit { it.servings(slot, servings) }
    fun skip(slot: Slot) = edit("Pasto fuori casa. Lista e costi aggiornati") { it.skip(slot) }

    fun restore(slot: Slot) {
        viewModelScope.launch {
            val found = repository.change { space -> space.restore(slot).let { (it ?: space.user) to (it != null) } }
            say(if (found) "Ricetta aggiunta. Lista e costi aggiornati" else "Nessuna ricetta rispetta le tue preferenze")
        }
    }

    private fun change(message: String, action: (Workspace) -> PlanChange) {
        if (working.value) return
        working.value = true
        viewModelScope.launch {
            try {
                val result = repository.change { space -> action(space).let { it.user to it } }
                impossible.value = result.noRecipes
                if (result.noRecipes == null) say(message)
            } finally {
                working.value = false
            }
        }
    }
}

class SwapViewModel(repository: GroceryRepository, val slot: Slot, dispatcher: CoroutineDispatcher = Dispatchers.Default) : WorkspaceViewModel(repository) {
    /** null durante il calcolo. */
    val options: StateFlow<List<SwapOption>?> = repository.workspace
        .mapLatest { space -> space.plan?.let { space.planner.swapOptions(it, slot) }.orEmpty() }
        .flowOn(dispatcher).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val finished = MutableStateFlow(false)
    val done: StateFlow<Boolean> = finished.asStateFlow()

    fun choose(option: SwapOption) {
        viewModelScope.launch {
            repository.edit { it.swap(slot, option.recipe.id) }
            finished.value = true
        }
    }
}

/** Applicandola il piano rientra nel budget (o il budget copre il piano). */
fun BudgetAlternative.solves(check: BudgetCheck): Boolean = this is BudgetAlternative.RaiseBudget || costCents <= check.budgetCents

/** Descrizione breve di un'alternativa di budget. */
fun BudgetAlternative.describe(space: Workspace): Pair<String, String> = when (this) {
    is BudgetAlternative.CheapestPlan -> "Ricette più economiche" to "Stessi pasti, con piatti meno costosi e più ripetuti."
    is BudgetAlternative.FewerDays -> "Organizza ${if (days == 1) "un giorno" else "$days giorni"}" to "Con le ricette più economiche rientri nel budget."
    is BudgetAlternative.FewerMeals -> "Organizza ${if (mealsPerDay == 1) "solo la cena" else "$mealsPerDay pasti al giorno"}" to "Con le ricette più economiche rientri nel budget."
    is BudgetAlternative.RaiseBudget -> "Porta il budget a ${Format.euro(costCents)}" to "Copre il piano attuale senza cambiarlo."
    is BudgetAlternative.UsePantry -> "Ho già i prodotti base" to
        "Segna in dispensa ${ingredientIds.joinToString(", ") { space.catalog.ingredient(it).name.lowercase() }}."
}

