package it.groceryplanner.app.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import it.groceryplanner.app.ui.components.CHECK_LABEL
import it.groceryplanner.app.ui.components.Glyph
import it.groceryplanner.app.ui.components.Heading
import it.groceryplanner.app.ui.components.ListRow
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.Notice
import it.groceryplanner.app.ui.components.NoticeTone
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.Shelf
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.Recipe
import it.groceryplanner.core.model.RecipeIngredient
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
    Screen(
        meal?.slot?.type?.label ?: "Ricetta", onBack = onBack,
        bottom = {
            if (meal != null) Button({ viewModel.done(meal.slot) }, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                Text(if (meal.done) "Segna come da cucinare" else "Segna come cucinato")
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item {
                Text(recipe.title, style = MaterialTheme.typography.headlineLarge)
                Text(
                    "Cucina ${recipe.cuisine}, ${recipe.kind.label.lowercase()}, ${if (recipe.difficulty == "media") "difficoltà media" else recipe.difficulty}. ${times(recipe)}.",
                    Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Allergens(space, recipe)
                Heading("Ingredienti per $servings")
            }
            item {
                var original by rememberSaveable { mutableStateOf(false) }
                Shelf {
                    for (row in recipe.ingredients) IngredientRow(space, row, servings.toDouble() / recipe.servings, original)
                }
                TextButton({ original = !original }) { Text(if (original) "Nascondi le dosi originali" else "Mostra le dosi originali") }
                for (omitted in recipe.omitted) Text(
                    "Tolto dalla ricetta originale: ${omitted.sourceText}. ${omitted.reason}".trimEnd('.') + ".", Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Heading("Preparazione")
                if (servings != recipe.servings) Text(
                    "I tempi e le quantità citate nei passaggi si riferiscono alla ricetta originale per ${recipe.servings}.",
                    Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(recipe.steps.size) { index ->
                Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${index + 1}", Modifier.width(24.dp), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    Text(recipe.steps[index], Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                }
            }
            item {
                HorizontalDivider(Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ListRow(
                    recipe.source.name, onClick = { links.openUri(recipe.source.url) },
                    detail = listOfNotNull(
                        recipe.source.author?.let { "Autore: $it." }, "Licenza: ${recipe.source.license}.",
                        "Tradotta e adattata alle misure metriche, letta il ${Dates.full(LocalDate.parse(recipe.source.retrievedOn))}.",
                    ).joinToString(" "),
                    trailing = { Glyph(R.drawable.ic_open_in_new, "Apri la ricetta originale") },
                )
            }
        }
    }
}

private fun times(recipe: Recipe): String {
    val parts = listOfNotNull(
        recipe.prepMinutes?.let { "${Format.minutes(it)} di preparazione" }, recipe.cookMinutes?.let { "${Format.minutes(it)} di cottura" },
        recipe.restMinutes.takeIf { it > 0 }?.let { "${Format.minutes(it)} di riposo" },
    )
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
