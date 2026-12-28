package it.groceryplanner.app.ui.plan

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import it.groceryplanner.app.ui.components.Figure
import it.groceryplanner.app.ui.components.Glyph
import it.groceryplanner.app.ui.components.ListRow
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.Muted
import it.groceryplanner.app.ui.components.Notice
import it.groceryplanner.app.ui.components.Panel
import it.groceryplanner.app.ui.components.Price
import it.groceryplanner.app.ui.components.Question
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.Sheet
import it.groceryplanner.app.ui.components.Stepper
import it.groceryplanner.app.ui.components.SwitchRow
import it.groceryplanner.app.ui.components.ruled
import it.groceryplanner.app.ui.count
import it.groceryplanner.app.ui.theme.LocalTones
import it.groceryplanner.app.ui.theme.Space
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.MealPlan
import it.groceryplanner.core.model.PlannedMeal
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.model.Slot
import it.groceryplanner.core.plan.BudgetCheck
import it.groceryplanner.core.plan.PlanResult
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.launch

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
        "Nessun piano", "Scelgo le ricette in base a budget, tempo e preferenze.", "Prepara la settimana", R.drawable.ic_calendar_today,
    ) { viewModel.newPlan(space.today, false) }

    val rows = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val shown by remember { derivedStateOf { (rows.firstVisibleItemIndex - FIRST_DAY).coerceAtLeast(0) } }
    Screen(
        if (plan.days == 1) Dates.long(plan.startDate) else Dates.range(plan.startDate, plan.endDate).capitalised(),
        actions = {
            IconButton({ menu = true }) { Glyph(R.drawable.ic_more_vert, "Altre azioni", tint = LocalTones.current.heading) }
            DropdownMenu(menu, { menu = false }, shape = MaterialTheme.shapes.medium) {
                DropdownMenuItem(
                    { Text("Cambia le ricette non bloccate", style = MaterialTheme.typography.bodyLarge) },
                    {
                        menu = false
                        viewModel.newPlan(plan.startDate, false)
                    },
                )
                DropdownMenuItem(
                    { Text("Nuova settimana", style = MaterialTheme.typography.bodyLarge) },
                    {
                        menu = false
                        newWeek = true
                    },
                )
            }
        },
    ) { padding ->
        Column {
            if (plan.days > 1) WeekStrip(space, plan, shown, Modifier.padding(horizontal = Space.margin).padding(top = 4.dp, bottom = 10.dp)) { day ->
                scope.launch { rows.animateScrollToItem(day + FIRST_DAY) }
            }
            LazyColumn(Modifier.fillMaxSize(), rows, contentPadding = padding) {
                item(key = "riepilogo") {
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 8.dp))
                    Summary(space, budget, viewModel, newWeek = { newWeek = true })
                }
                items(plan.days, key = { it }) { day -> DayPanel(space, plan, day, Modifier.padding(top = Space.m), openSwap) { selected = it } }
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

/** Posizione del primo giorno nell'elenco: prima c'è solo il riepilogo. */
private const val FIRST_DAY = 1

/** Un giorno per casella: porta al giorno, segna oggi in verde e mette la spunta dove si è cucinato tutto. */
@Composable
fun WeekStrip(space: Workspace, plan: MealPlan, shown: Int?, modifier: Modifier = Modifier, open: (Int) -> Unit) = Row(
    modifier.fillMaxWidth(), Arrangement.spacedBy(5.dp),
) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    for (day in 0 until plan.days) {
        val date = plan.startDate.plusDays(day.toLong())
        val meals = plan.meals.filter { it.slot.day == day && it.recipeId != null }
        val cooked = meals.isNotEmpty() && meals.all { it.done }
        val today = date == space.today
        val ink = if (today) scheme.onPrimary else scheme.onSurface
        Column(
            Modifier.weight(1f).widthIn(max = 72.dp).clip(shape).background(if (today) scheme.primary else if (shown == null) scheme.background else scheme.surfaceContainerLowest)
                .border(if (day == shown && !today) 1.5.dp else 1.dp, if (today) scheme.primary else if (day == shown) LocalTones.current.copper else scheme.outlineVariant, shape)
                .clickable(onClickLabel = "Vai al giorno", role = Role.Button) { open(day) }.padding(vertical = 8.dp)
                .clearAndSetSemantics { contentDescription = Dates.day(date, space.today) + if (cooked) ", tutto cucinato" else "" },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(Dates.shortDay(date), style = MaterialTheme.typography.labelSmall, color = if (today) ink else scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
            if (cooked) Glyph(R.drawable.ic_check, null, Modifier.size(24.dp), if (today) ink else LocalTones.current.sage)
            else Text("${date.dayOfMonth}", style = MaterialTheme.typography.titleLarge, color = ink, maxLines = 1)
        }
    }
}

@Composable
private fun Summary(space: Workspace, budget: BudgetCheck?, viewModel: PlanViewModel, newWeek: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
    val over = space.remainingCents < 0
    if (space.planEnded) Notice("Questa settimana è finita.", action = "Prepara la prossima", onAction = newWeek)
    Panel {
        Column(Modifier.padding(Space.l), Arrangement.spacedBy(Space.m)) {
            FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.l), Arrangement.spacedBy(Space.s)) {
                Figure("Spesa prevista", Format.euro(space.spendCents), Modifier.weight(1f), MaterialTheme.typography.headlineMedium)
                Figure(
                    if (over) "Oltre il budget" else "Restano", Format.euro(if (over) -space.remainingCents else space.remainingCents), Modifier.weight(1f),
                    MaterialTheme.typography.headlineMedium, if (over) MaterialTheme.colorScheme.error else LocalTones.current.sage,
                )
            }
            BudgetBar(space.spendCents, space.profile.weeklyBudgetCents)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                space.averageNutrition?.let { Muted("In media a pasto: ${it.short()}") }
                if (space.otherCuisines > 0) Muted("${count(space.otherCuisines, "piatto viene", "piatti vengono")} da cucine diverse da quelle che hai scelto.")
            }
        }
        if (over && budget != null && !budget.fits) {
            Text("Ecco che cosa puoi fare", Modifier.fillMaxWidth().padding(horizontal = Space.l).padding(top = Space.xs, bottom = Space.s), style = MaterialTheme.typography.titleSmall, color = LocalTones.current.heading)
            // Prima quelle che bastano davvero, poi quelle che riducono soltanto la spesa.
            for (alternative in budget.alternatives.sortedBy { !it.solves(budget) }) {
                val (title, detail) = alternative.describe(space)
                ListRow(title, detail = if (alternative.solves(budget)) detail else "$detail Da solo non basta.", onClick = { viewModel.apply(alternative) }, trailing = { Price(alternative.costCents, false) })
            }
        }
    }
}

/** Come un'agenda: il giorno a sinistra, i suoi pasti a destra. */
@Composable
private fun DayPanel(space: Workspace, plan: MealPlan, day: Int, modifier: Modifier = Modifier, swap: (Slot) -> Unit, open: (Slot) -> Unit) = Panel(modifier) {
    val date = plan.startDate.plusDays(day.toLong())
    val today = date == space.today
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.width(72.dp).padding(start = Space.l, top = 14.dp).semantics(mergeDescendants = true) { heading() }) {
            Text("${date.dayOfMonth}", style = MaterialTheme.typography.headlineMedium, color = LocalTones.current.heading)
            Text(
                if (today) "Oggi" else if (date == space.today.plusDays(1)) "Domani" else Dates.shortDay(date), maxLines = 1, softWrap = false,
                style = MaterialTheme.typography.labelMedium, color = if (today) LocalTones.current.copperInk else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(Modifier.weight(1f)) {
            for (meal in plan.meals.filter { it.slot.day == day }.sortedBy { it.slot }) MealRow(space, meal, { swap(meal.slot) }) { open(meal.slot) }
        }
    }
}

@Composable
private fun MealRow(space: Workspace, meal: PlannedMeal, swap: () -> Unit, onClick: () -> Unit) {
    val recipe = meal.recipeId?.let(space.catalog.recipes::get)
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().ruled(scheme.outlineVariant, Space.s).clickable(onClickLabel = "Modifica il pasto", onClick = onClick)
            .heightIn(min = 64.dp).padding(start = Space.s, end = Space.xs, top = Space.s, bottom = Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Muted(meal.slot.type.label + (recipe?.let { ", ${Format.time(it)}" } ?: "") + if (recipe != null && meal.servings != space.profile.people) ", per ${meal.servings}" else "")
            Text(
                recipe?.title ?: "Fuori casa o da scegliere", style = MaterialTheme.typography.titleMedium,
                color = if (recipe == null || meal.done) scheme.onSurfaceVariant else scheme.onSurface,
                textDecoration = if (meal.done) TextDecoration.LineThrough else null,
            )
            if (meal.slot in space.conflicts) Text("Non rispetta le tue preferenze: cambiala", style = MaterialTheme.typography.bodyMedium, color = scheme.error)
        }
        when {
            meal.done -> Mark(R.drawable.ic_check, "Cucinato", LocalTones.current.sage)
            meal.locked -> Mark(R.drawable.ic_lock, "Bloccato", scheme.onSurfaceVariant)
            else -> IconButton(swap) { Glyph(R.drawable.ic_swap_horiz, "Scambia ${meal.slot.type.label.lowercase()}", Modifier.size(22.dp), scheme.primary) }
        }
    }
}

@Composable
private fun Mark(@DrawableRes icon: Int, description: String, tint: Color) =
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Glyph(icon, description, Modifier.size(22.dp), tint) }

@Composable
private fun MealSheet(
    space: Workspace, meal: PlannedMeal, viewModel: PlanViewModel, openRecipe: (RecipeRoute) -> Unit, openSwap: (Slot) -> Unit, close: () -> Unit,
) {
    val plan = space.plan ?: return
    val recipe = meal.recipeId?.let(space.catalog.recipes::get)
    Sheet(recipe?.title ?: "Fuori casa o da scegliere", close, above = "${meal.slot.type.label}, ${Dates.day(plan.date(meal.slot), space.today).lowercase()}") {
        Panel {
            if (recipe != null) {
                ListRow("Apri la ricetta", icon = R.drawable.ic_article, onClick = {
                    close()
                    openRecipe(RecipeRoute(recipe.id, meal.servings, meal.slot))
                })
            }
            ListRow(if (recipe == null) "Scegli una ricetta" else "Cambia ricetta", icon = R.drawable.ic_swap_horiz, onClick = {
                close()
                openSwap(meal.slot)
            })
            if (recipe == null) ListRow("Scegli per me", icon = R.drawable.ic_refresh, onClick = {
                close()
                viewModel.restore(meal.slot)
            })
        }
        if (recipe == null) return@Sheet
        Panel {
            Stepper("Porzioni", meal.servings, Profile.PEOPLE, { viewModel.servings(meal.slot, it) })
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
}

@Composable
private fun NewWeekDialog(space: Workspace, close: () -> Unit, create: (LocalDate, Boolean) -> Unit) {
    val today = space.today
    val monday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
    val options = listOf(today, today.plusDays(1), monday).distinct().filter { it != space.plan?.startDate }
    var start by remember { mutableStateOf(options.last()) }
    val hasShopping = space.user.shopping.bought.isNotEmpty()
    var leftovers by remember { mutableStateOf(hasShopping) }
    Question("Nuova settimana", close, "Prepara", { create(start, leftovers) }, "Annulla") {
        Text("Il piano attuale viene sostituito e la lista riparte da zero.")
        Choices(options, { it == start }, { Dates.day(it, today) }, { start = it })
        if (hasShopping) Panel { SwitchRow("Salva gli avanzi in dispensa", leftovers, "Quello che hai comprato e non serviva tutto") { leftovers = it } }
    }
}

@Composable
private fun NoRecipesDialog(problem: PlanResult.NoRecipes, close: () -> Unit) = Question("Nessuna ricetta adatta per ${problem.type.label.lowercase()}", close, "Ho capito", close) {
    Text("Nessuna ricetta verificata rispetta tutte le tue preferenze insieme.")
    // Allergie, dieta e alcol non si propongono mai come vincoli da allentare.
    val relaxable = problem.recoverable.filterKeys { it.relaxable }
    for ((constraint, count) in relaxable) Text("${constraint.label}: allentandolo tornano disponibili $count ricette.")
    if (relaxable.isEmpty()) Text("Le allergie e la dieta non vengono mai ignorate, quindi per ora questo pasto va organizzato a parte.")
}
