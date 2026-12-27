package it.groceryplanner.app.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.groceryplanner.app.R
import it.groceryplanner.app.ui.Dates
import it.groceryplanner.app.ui.RecipeRoute
import it.groceryplanner.app.ui.appViewModel
import it.groceryplanner.app.ui.capitalised
import it.groceryplanner.app.ui.components.Button
import it.groceryplanner.app.ui.components.CHECK_LABEL
import it.groceryplanner.app.ui.components.Glyph
import it.groceryplanner.app.ui.components.Heading
import it.groceryplanner.app.ui.components.ListRow
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.MARGIN
import it.groceryplanner.app.ui.components.Muted
import it.groceryplanner.app.ui.components.Notice
import it.groceryplanner.app.ui.components.NoticeTone
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.Sheet
import it.groceryplanner.app.ui.components.TextButton
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.PlannedMeal
import it.groceryplanner.core.model.Recipe
import it.groceryplanner.core.model.RecipeIngredient
import it.groceryplanner.core.model.Slot
import it.groceryplanner.core.plan.RecipeFilter
import java.time.LocalDate

@Composable
fun RecipeScreen(route: RecipeRoute, onBack: () -> Unit, viewModel: PlanViewModel = appViewModel("recipe") { PlanViewModel(it.repository) }) {
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    val space = workspace ?: return Loading()
    val recipe = space.catalog.recipes[route.id] ?: return Screen("Ricetta", onBack = onBack) { padding ->
        Notice("Questa ricetta non è più nel catalogo.", Modifier.padding(padding), tone = NoticeTone.WARNING)
    }
    val slot = route.slot
    val meal = slot?.let { space.plan?.meal(it) }?.takeIf { it.recipeId == recipe.id }
    val servings = meal?.servings ?: route.servings
    val links = LocalUriHandler.current
    var placing by rememberSaveable { mutableStateOf(false) }
    Screen(
        meal?.slot?.type?.label ?: "Ricetta", onBack = onBack,
        bottom = {
            val button = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = MARGIN, vertical = 12.dp)
            if (meal != null) Button({ viewModel.done(meal.slot) }, button) { Text(if (meal.done) "Segna come da cucinare" else "Segna come cucinato") }
            else if (RecipeFilter.allowed(recipe, space.profile) && places(space, recipe).isNotEmpty()) Button({ placing = true }, button) { Text("Metti nel piano") }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item {
                Text(recipe.title, style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
                Text(
                    "Cucina ${recipe.cuisine}, ${recipe.kind.label.lowercase()}, ${if (recipe.difficulty == "media") "difficoltà media" else recipe.difficulty}. ${times(recipe)}.",
                    Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge,
                )
                Allergens(space, recipe)
                Heading("Ingredienti per $servings")
            }
            item {
                var original by rememberSaveable { mutableStateOf(false) }
                for (row in recipe.ingredients) IngredientRow(space, row, servings.toDouble() / recipe.servings, original)
                TextButton({ original = !original }, Modifier.offset(x = (-10).dp)) { Text(if (original) "Nascondi le dosi originali" else "Mostra le dosi originali") }
                for (omitted in recipe.omitted) Muted(
                    "Tolto dalla ricetta originale: ${omitted.sourceText}. ${omitted.reason}".trimEnd('.') + ".", Modifier.padding(top = 8.dp),
                )
                Heading("Preparazione")
                if (servings != recipe.servings) Muted(
                    "I tempi e le quantità citate nei passaggi si riferiscono alla ricetta originale per ${recipe.servings}.",
                    Modifier.padding(bottom = 8.dp),
                )
            }
            items(recipe.steps.size) { index ->
                Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${index + 1}", Modifier.width(26.dp), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    Text(recipe.steps[index], Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                }
            }
            item {
                val nutrition = recipe.nutrition
                if (nutrition != null) NutritionFacts(nutrition, recipe.nutritionNote, space.profile.goals)
                else Muted("Valori nutrizionali non calcolati: alla fonte mancano dosi che pesano sul risultato, oppure una parte degli ingredienti non finisce nel piatto.", Modifier.padding(top = 20.dp))
                Heading("Da dove viene")
                ListRow(
                    recipe.source.name, onClick = { links.openUri(recipe.source.url) },
                    detail = listOfNotNull(
                        recipe.source.author?.let { "Autore: $it." }, "Licenza: ${recipe.source.license}.",
                        recipe.source.notice ?: "Tradotta e adattata alle misure metriche.",
                        "Letta il ${Dates.full(LocalDate.parse(recipe.source.retrievedOn))}.",
                    ).joinToString(" "),
                    trailing = { Glyph(R.drawable.ic_open_in_new, "Apri la ricetta originale") },
                )
            }
        }
    }
    if (placing) PlaceSheet(space, recipe, { viewModel.place(it, recipe.id) }) { placing = false }
}

/** Pasti del piano in cui la ricetta ha senso: dello stesso tipo e non ancora cucinati. */
private fun places(space: Workspace, recipe: Recipe): List<PlannedMeal> =
    space.plan?.meals.orEmpty().filter { RecipeFilter.suits(recipe, it.slot.type) && !it.done && it.recipeId != recipe.id }.sortedBy { it.slot }

@Composable
private fun PlaceSheet(space: Workspace, recipe: Recipe, choose: (Slot) -> Unit, close: () -> Unit) = Sheet(close) {
    val plan = space.plan ?: return@Sheet
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = MARGIN).padding(bottom = 16.dp)) {
        Text("Quando la cucini?", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        for (meal in places(space, recipe)) ListRow(
            "${Dates.day(plan.date(meal.slot), space.today)}, ${meal.slot.type.label.lowercase()}",
            detail = meal.recipeId?.let(space.catalog.recipes::get)?.let { "Al posto di ${it.title}" } ?: "Libero",
            onClick = {
                choose(meal.slot)
                close()
            },
        )
    }
}

private fun times(recipe: Recipe): String {
    val parts = listOfNotNull(
        recipe.prepMinutes?.let { "${Format.minutes(it)} di preparazione" }, recipe.cookMinutes?.let { "${Format.minutes(it)} di cottura" },
        recipe.restMinutes.takeIf { it > 0 }?.let { "${Format.minutes(it)} di riposo" },
    )
    if (recipe.timeIsPartial) return "Almeno ${parts.joinToString(" e ")}. La fonte non dice quanto serve per preparare"
    return if (parts.size > 1) "${Format.minutes(recipe.totalMinutes)} in tutto: ${parts.joinToString(", ")}" else Format.minutes(recipe.totalMinutes)
}

@Composable
private fun Allergens(space: Workspace, recipe: Recipe) = Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(4.dp)) {
    val unsafe = RecipeFilter.unsafeAllergens(recipe, space.profile)
    val certain = recipe.allergens.sortedBy { it.ordinal }.joinToString(", ") { it.label.lowercase() }
    val possible = (recipe.possibleAllergens - recipe.allergens).sortedBy { it.ordinal }.joinToString(", ") { it.label.lowercase() }
    val text = listOfNotNull(
        if (certain.isEmpty()) "Nessuno dei 14 allergeni dichiarati fra gli ingredienti." else "Contiene $certain.",
        if (possible.isEmpty()) null else "Può contenere $possible, secondo il prodotto che compri.",
        if (recipe.mayUseAnimalRennet) "I formaggi possono contenere caglio animale." else null,
        if (recipe.containsAlcohol) "Contiene alcol." else null,
        CHECK_LABEL,
    ).joinToString(" ")
    if (unsafe.isEmpty()) Notice(text, title = "Allergeni")
    else Notice(text, title = "Non adatta: ${unsafe.joinToString(", ") { it.label.lowercase() }}".capitalised(), tone = NoticeTone.PROBLEM)
}

@Composable
private fun IngredientRow(space: Workspace, row: RecipeIngredient, factor: Double, original: Boolean) {
    val ingredient = space.catalog.ingredient(row.ingredientId)
    ListRow(
        ingredient.name, detail = listOfNotNull(row.note?.capitalised(), if (original) "Originale: ${row.sourceText}" else null)
            .joinToString(". ").ifEmpty { null },
        trailing = { Text(row.amount?.let { Format.amount(it * factor, ingredient) } ?: "quanto basta", style = MaterialTheme.typography.titleSmall) },
    )
}
