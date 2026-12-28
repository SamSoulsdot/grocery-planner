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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
import it.groceryplanner.app.ui.components.BudgetBar
import it.groceryplanner.app.ui.components.Button
import it.groceryplanner.app.ui.components.Empty
import it.groceryplanner.app.ui.components.Figure
import it.groceryplanner.app.ui.components.Glyph
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.Muted
import it.groceryplanner.app.ui.components.Notice
import it.groceryplanner.app.ui.components.NoticeTone
import it.groceryplanner.app.ui.components.OutlinedButton
import it.groceryplanner.app.ui.components.Panel
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.SearchButton
import it.groceryplanner.app.ui.components.TextButton
import it.groceryplanner.app.ui.components.ruled
import it.groceryplanner.app.ui.count
import it.groceryplanner.app.ui.plan.WeekStrip
import it.groceryplanner.app.ui.theme.LocalTones
import it.groceryplanner.app.ui.theme.Space
import it.groceryplanner.app.ui.theme.dishTitle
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

/** In quest'ordine: quanto resta, che cosa si mangia, a che punto è la settimana, che cosa manca. */
@Composable
fun HomeScreen(
    openPlan: () -> Unit, openList: () -> Unit, openRecipe: (RecipeRoute) -> Unit, openSwap: (Slot) -> Unit, openSearch: () -> Unit,
    viewModel: HomeViewModel = appViewModel { HomeViewModel(it.repository) },
) {
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    ShowMessages(viewModel.messages)
    val space = workspace ?: return Loading()
    if (space.plan == null) {
        Empty("La settimana è ancora vuota", "Preparo un piano con le tue preferenze e calcolo la spesa.", "Prepara la settimana", R.drawable.ic_calendar_today, viewModel::createPlan)
        return
    }
    Screen(Dates.long(space.today)) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding), Arrangement.spacedBy(14.dp)) {
            SearchButton("Cerca un piatto o un ingrediente", openSearch)
            if (space.conflicts.isNotEmpty()) Notice(
                "Non rispettano più le tue preferenze o allergie.", title = count(space.conflicts.size, "ricetta da cambiare", "ricette da cambiare"),
                tone = NoticeTone.PROBLEM, action = "Sostituisci", onAction = viewModel::resolveConflicts,
            )
            Budget(space, openPlan)
            val next = space.nextMeal(LocalContainer.current.time())
            val recipe = next?.recipeId?.let(space.catalog.recipes::get)
            if (next != null && recipe != null) NextMeal(space, next, recipe, { openRecipe(RecipeRoute(recipe.id, next.servings, next.slot)) }) { openSwap(next.slot) }
            else WeekDone(space, openPlan)
            Week(space, next, openPlan, openRecipe)
            ToBuy(space, openList)
        }
    }
}

@Composable
private fun Budget(space: Workspace, openPlan: () -> Unit) {
    val tones = LocalTones.current
    val verified = space.list.lines.count { it.quote.status == PriceStatus.VERIFIED || it.paidCents != null }
    val total = space.list.lines.size
    val over = space.remainingCents < 0
    val shape = MaterialTheme.shapes.large
    Column(
        Modifier.fillMaxWidth().shadow(5.dp, shape, ambientColor = tones.shadow, spotColor = tones.shadow).background(tones.panel, shape).padding(horizontal = Space.margin, vertical = 18.dp),
        Arrangement.spacedBy(14.dp),
    ) {
        Figure(
            if (over) "Oltre il budget" else "Restano", Format.euro(if (over) -space.remainingCents else space.remainingCents), Modifier.semantics { heading() },
            MaterialTheme.typography.displaySmall, if (over) tones.panelOver else tones.onPanel, tones.onPanelSoft,
        )
        BudgetBar(space.spendCents, space.profile.weeklyBudgetCents, track = tones.panelTrack, bar = tones.panelBar, over = tones.panelOver)
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.xl), Arrangement.spacedBy(Space.s)) {
            Figure("Spesa prevista", Format.euro(space.spendCents), Modifier.weight(1f), ink = tones.onPanel, soft = tones.onPanelSoft)
            Figure("Budget settimanale", Format.euro(space.profile.weeklyBudgetCents), Modifier.weight(1f), ink = tones.onPanel, soft = tones.onPanelSoft)
        }
        Text(
            when {
                total == 0 -> "Hai già in casa tutto quello che serve."
                verified == 0 -> "È una stima: nessun prodotto ha ancora un prezzo verificato."
                verified == total -> "Tutti i prezzi sono verificati."
                else -> "${count(verified, "prezzo verificato", "prezzi verificati")} su $total, gli altri sono stime."
            },
            style = MaterialTheme.typography.bodyMedium, color = tones.onPanelSoft,
        )
        if (over) OutlinedButton(openPlan, color = tones.onPanel, border = tones.onPanelSoft) { Text("Vedi come rientrare") }
    }
}

@Composable
private fun NextMeal(space: Workspace, meal: PlannedMeal, recipe: Recipe, open: () -> Unit, swap: () -> Unit) {
    val day = Dates.weekday(checkNotNull(space.plan).date(meal.slot), space.today)
    Panel(raised = true) {
        Column(Modifier.padding(Space.margin)) {
            Text(
                if (day == "Oggi" && meal.slot.type == MealType.DINNER) "Stasera" else "$day a ${meal.slot.type.label.lowercase()}",
                style = MaterialTheme.typography.labelLarge, color = LocalTones.current.copperInk,
            )
            Text(recipe.title, Modifier.padding(top = Space.xs).semantics { heading() }, style = dishTitle, color = LocalTones.current.heading)
            Row(Modifier.padding(top = Space.s), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Glyph(R.drawable.ic_schedule, null, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                Muted("${Format.time(recipe)}, cucina ${recipe.cuisine}".replaceFirstChar(Char::uppercase))
            }
            FlowRow(Modifier.padding(top = Space.l), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(Space.s)) {
                Button(open) { Text("Apri la ricetta") }
                OutlinedButton(swap) { Text("Cambia") }
            }
        }
    }
}

@Composable
private fun WeekDone(space: Workspace, openPlan: () -> Unit) = Panel(raised = true) {
    Column(Modifier.padding(Space.margin), Arrangement.spacedBy(Space.l)) {
        Text(
            if (space.planEnded) "La settimana è finita" else "Non c'è altro da cucinare", Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineMedium, color = LocalTones.current.heading,
        )
        Button(openPlan) { Text(if (space.planEnded) "Prepara la prossima settimana" else "Vedi il piano") }
    }
}

/** A che punto è il piano, giorno per giorno, e i pasti che vengono dopo il prossimo. */
@Composable
private fun Week(space: Workspace, next: PlannedMeal?, openPlan: () -> Unit, openRecipe: (RecipeRoute) -> Unit) {
    val plan = checkNotNull(space.plan)
    val meals = plan.meals.filter { it.recipeId != null }
    val later = if (next == null) emptyList() else plan.meals.sortedBy { it.slot }.filter { it.slot > next.slot && !it.done && it.recipeId != null }.take(3)
    Panel {
        PanelTitle("Piano della settimana", "Vedi tutto", openPlan)
        Muted("${meals.count { it.done }} di ${count(meals.size, "pasto cucinato", "pasti cucinati")}", Modifier.padding(horizontal = Space.l))
        if (plan.days > 1) WeekStrip(space, plan, null, Modifier.padding(Space.l)) { openPlan() }
        for (meal in later) {
            val recipe = space.catalog.recipes[meal.recipeId] ?: continue
            Row(
                Modifier.fillMaxWidth().ruled(MaterialTheme.colorScheme.outlineVariant)
                    .clickable(role = Role.Button) { openRecipe(RecipeRoute(recipe.id, meal.servings, meal.slot)) }.padding(horizontal = Space.l, vertical = Space.m),
            ) {
                Muted("${Dates.weekday(plan.date(meal.slot), space.today)}, ${meal.slot.type.label.lowercase()}", Modifier.width(LABEL).padding(end = Space.s, top = 1.dp))
                Text(recipe.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** Colonna delle etichette negli elenchi della Home. */
private val LABEL = 118.dp

@Composable
private fun PanelTitle(text: String, action: String, onAction: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(start = Space.l, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = LocalTones.current.heading)
        TextButton(onAction) { Text(action) }
    }

/** Minuscolo a metà frase, tranne i nomi propri come Parmigiano Reggiano. */
private fun String.inSentence() = if (substringAfter(' ', "").firstOrNull()?.isUpperCase() == true) this else replaceFirstChar(Char::lowercase)

@Composable
private fun ToBuy(space: Workspace, openList: () -> Unit) {
    val list = space.list
    val left = list.count - list.checkedCount
    Panel {
        PanelTitle(
            when {
                list.count == 0 -> "Non serve comprare nulla"
                left == 0 -> "Spesa completata"
                left == 1 -> "Manca un prodotto"
                else -> "Mancano $left prodotti"
            },
            "Apri la lista", openList,
        )
        Column(Modifier.fillMaxWidth().clickable(onClick = openList).padding(start = Space.l, end = Space.l, top = 2.dp, bottom = Space.m)) {
            for ((department, lines) in list.departments) {
                val names = lines.filter { !it.checked }.map { it.ingredient.name.inSentence() }
                if (names.isEmpty()) continue
                Row(Modifier.padding(vertical = 5.dp)) {
                    Text(department, Modifier.width(LABEL).padding(end = Space.s), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Muted(names.take(3).joinToString(", ") + if (names.size > 3) " e ${count(names.size - 3, "altro", "altri")}" else "", Modifier.weight(1f))
                }
            }
        }
    }
}
