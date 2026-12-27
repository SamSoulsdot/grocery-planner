package it.groceryplanner.app.ui.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.groceryplanner.app.R
import it.groceryplanner.app.ui.Dates
import it.groceryplanner.app.ui.RecipeRoute
import it.groceryplanner.app.ui.ShowMessages
import it.groceryplanner.app.ui.appViewModel
import it.groceryplanner.app.ui.capitalised
import it.groceryplanner.app.ui.components.BudgetBar
import it.groceryplanner.app.ui.components.Choices
import it.groceryplanner.app.ui.components.Empty
import it.groceryplanner.app.ui.components.Glyph
import it.groceryplanner.app.ui.components.Heading
import it.groceryplanner.app.ui.components.ListRow
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.Notice
import it.groceryplanner.app.ui.components.PriceTag
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.Sheet
import it.groceryplanner.app.ui.components.Shelf
import it.groceryplanner.app.ui.components.Stepper
import it.groceryplanner.app.ui.components.SwitchRow
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.PlannedMeal
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.model.Slot
import it.groceryplanner.core.plan.BudgetCheck
import it.groceryplanner.core.plan.PlanResult
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

@Composable
fun PlanScreen(
    openRecipe: (RecipeRoute) -> Unit, openSwap: (Slot) -> Unit,
    viewModel: PlanViewModel = appViewModel { PlanViewModel(it.repository) },
) {
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    val budget by viewModel.budget.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val impossible by viewModel.noRecipes.collectAsStateWithLifecycle()
    ShowMessages(viewModel.messages)
    var menu by remember { mutableStateOf(false) }
    var newWeek by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Slot?>(null) }
    val space = workspace ?: return Loading()
    impossible?.let { NoRecipesDialog(it, viewModel::dismissNoRecipes) }
    val plan = space.plan ?: return Empty(
        "Nessun piano", "Scelgo le ricette in base a budget, tempo e preferenze.", "Prepara la settimana",
    ) { viewModel.newPlan(space.today, false) }

    Screen(
        Dates.range(plan.startDate, plan.endDate).capitalised(),
        actions = {
            IconButton({ menu = true }) { Glyph(R.drawable.ic_more_vert, "Altre azioni") }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(
                    { Text("Cambia le ricette non bloccate") },
                    {
                        menu = false
                        viewModel.newPlan(plan.startDate, false)
                    },
                )
                DropdownMenuItem(
                    { Text("Nuova settimana") },
                    {
                        menu = false
                        newWeek = true
                    },
                )
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 8.dp))
                Summary(space, budget, viewModel, newWeek = { newWeek = true })
            }
            for (day in 0 until plan.days) {
                val meals = plan.meals.filter { it.slot.day == day }.sortedBy { it.slot }
                item(key = day) {
                    Heading(Dates.day(plan.startDate.plusDays(day.toLong()), space.today))
                    Shelf {
                        meals.forEachIndexed { index, meal ->
                            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            MealRow(space, meal) { selected = meal.slot }
                        }
                    }
                }
            }
        }
    }
    val meal = selected?.let(plan::meal)
    if (meal != null) MealSheet(space, meal, viewModel, openRecipe, openSwap) { selected = null }
    if (newWeek) NewWeekDialog(space, { newWeek = false }) { start, leftovers ->
        newWeek = false
        viewModel.newPlan(start, leftovers)
    }
}

@Composable
private fun Summary(space: Workspace, budget: BudgetCheck?, viewModel: PlanViewModel, newWeek: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Spesa prevista", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            PriceTag(space.spendCents, space.list.verifiedCents * 2 > space.spendCents)
        }
        BudgetBar(space.spendCents, space.profile.weeklyBudgetCents)
        if (space.planEnded) Notice("Questa settimana è finita.", action = "Prepara la prossima", onAction = newWeek)
        if (budget != null && !budget.fits) {
            Text("Il piano costa ${Format.euro(-budget.remainingCents)} più del budget. Ecco che cosa puoi fare:", style = MaterialTheme.typography.bodyLarge)
            Shelf {
                // Prima quelle che bastano davvero, poi quelle che riducono soltanto la spesa.
                for (alternative in budget.alternatives.sortedBy { !it.solves(budget) }) {
                    val (title, detail) = alternative.describe(space)
                    ListRow(title, detail = if (alternative.solves(budget)) detail else "$detail Da solo non basta.", onClick = { viewModel.apply(alternative) }, trailing = { PriceTag(alternative.costCents, false) })
                }
            }
        }
    }
}

@Composable
private fun MealRow(space: Workspace, meal: PlannedMeal, onClick: () -> Unit) {
    val recipe = meal.recipeId?.let(space.catalog.recipes::get)
    val conflict = meal.slot in space.conflicts
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Modifica il pasto", onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(meal.slot.type.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                recipe?.title ?: "Fuori casa o da scegliere", style = MaterialTheme.typography.titleMedium,
                color = if (recipe == null || meal.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                textDecoration = if (meal.done) TextDecoration.LineThrough else null,
            )
            if (conflict) {
                Text("Non rispetta le tue preferenze: cambiala", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            } else if (recipe != null) {
                Text(
                    "${Format.minutes(recipe.totalMinutes)}, cucina ${recipe.cuisine}" + if (meal.servings != space.profile.people) ", per ${meal.servings}" else "",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (meal.done) Glyph(R.drawable.ic_check, "Cucinato", Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
        else if (meal.locked) Glyph(R.drawable.ic_lock, "Bloccato", Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MealSheet(
    space: Workspace, meal: PlannedMeal, viewModel: PlanViewModel, openRecipe: (RecipeRoute) -> Unit, openSwap: (Slot) -> Unit, close: () -> Unit,
) = Sheet(close) {
    val plan = space.plan ?: return@Sheet
    val recipe = meal.recipeId?.let(space.catalog.recipes::get)
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text("${meal.slot.type.label}, ${Dates.day(plan.date(meal.slot), space.today).lowercase()}", style = MaterialTheme.typography.bodyMedium)
            Text(recipe?.title ?: "Fuori casa o da scegliere", style = MaterialTheme.typography.headlineSmall)
        }
        if (recipe != null) {
            ListRow("Apri la ricetta", icon = R.drawable.ic_restaurant, onClick = {
                close()
                openRecipe(RecipeRoute(recipe.id, meal.servings, meal.slot))
            })
        }
        ListRow(if (recipe == null) "Scegli una ricetta" else "Cambia ricetta", icon = R.drawable.ic_swap_horiz, onClick = {
            close()
            openSwap(meal.slot)
        })
        if (recipe == null) {
            ListRow("Scegli per me", icon = R.drawable.ic_refresh, onClick = {
                close()
                viewModel.restore(meal.slot)
            })
            return@Column
        }
        Box(Modifier.padding(horizontal = 16.dp)) { Stepper("Porzioni", meal.servings, Profile.PEOPLE, { viewModel.servings(meal.slot, it) }) }
        ListRow(
            if (meal.locked) "Sblocca" else "Blocca", detail = if (meal.locked) "Potrà cambiare con le nuove ricette" else "Resta anche se cambi le altre ricette",
            icon = if (meal.locked) R.drawable.ic_lock_open else R.drawable.ic_lock, onClick = { viewModel.lock(meal.slot) },
        )
        ListRow(if (meal.done) "Segna come da cucinare" else "Segna come cucinato", icon = R.drawable.ic_check, onClick = {
            close()
            viewModel.done(meal.slot)
        })
        ListRow("Mangio fuori", detail = "Toglie i suoi ingredienti dalla lista", icon = R.drawable.ic_close, onClick = {
            close()
            viewModel.skip(meal.slot)
        })
    }
}

@Composable
private fun NewWeekDialog(space: Workspace, close: () -> Unit, create: (LocalDate, Boolean) -> Unit) {
    val today = space.today
    val monday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
    val options = listOf(today, today.plusDays(1), monday).distinct().filter { it != space.plan?.startDate }
    var start by remember { mutableStateOf(options.last()) }
    val hasShopping = space.user.shopping.bought.isNotEmpty()
    var leftovers by remember { mutableStateOf(hasShopping) }
    AlertDialog(
        close, title = { Text("Nuova settimana") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Il piano attuale viene sostituito e la lista riparte da zero.")
                Choices(options, { it == start }, { Dates.day(it, today) }, { start = it })
                if (hasShopping) SwitchRow("Salva gli avanzi in dispensa", leftovers, "Quello che hai comprato e non serviva tutto") { leftovers = it }
            }
        },
        confirmButton = { TextButton({ create(start, leftovers) }) { Text("Prepara") } },
        dismissButton = { TextButton(close) { Text("Annulla") } },
    )
}

@Composable
private fun NoRecipesDialog(problem: PlanResult.NoRecipes, close: () -> Unit) = AlertDialog(
    close, title = { Text("Nessuna ricetta adatta per ${problem.type.label.lowercase()}") },
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Nessuna ricetta verificata rispetta tutte le tue preferenze insieme.")
            // Allergie, dieta e alcol non si propongono mai come vincoli da allentare.
            val relaxable = problem.recoverable.filterKeys { it.relaxable }
            for ((constraint, count) in relaxable) Text("${constraint.label}: allentandolo tornano disponibili $count ricette.")
            if (relaxable.isEmpty()) Text("Le allergie e la dieta non vengono mai ignorate, quindi per ora questo pasto va organizzato a parte.")
        }
    },
    confirmButton = { TextButton(close) { Text("Ho capito") } },
)
