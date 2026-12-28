package it.groceryplanner.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import it.groceryplanner.app.R
import it.groceryplanner.app.ui.theme.LocalTones
import it.groceryplanner.app.ui.theme.Space
import it.groceryplanner.core.model.Allergen
import it.groceryplanner.core.model.Catalog
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.CuisineFamily
import it.groceryplanner.core.model.DietPreference
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.Ingredient
import it.groceryplanner.core.model.NutritionGoal
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.model.RecipeKind
import it.groceryplanner.core.model.family

@Composable
fun FieldTitle(text: String, help: String? = null) = Column(Modifier.padding(top = Space.xl, bottom = Space.s), Arrangement.spacedBy(2.dp)) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = LocalTones.current.heading)
    if (help != null) Muted(help)
}

private fun <T> Set<T>.toggle(item: T): Set<T> = if (item in this) this - item else this + item

@Composable
fun HouseholdFields(profile: Profile, onChange: (Profile) -> Unit) = Column {
    Panel {
        Stepper("Persone a tavola", profile.people, Profile.PEOPLE, { onChange(profile.copy(people = it)) })
        Stepper("Giorni da organizzare", profile.planDays, Profile.DAYS, { onChange(profile.copy(planDays = it)) })
        Stepper("Tempo massimo per ricetta", profile.maxMinutes, Profile.MINUTES, { onChange(profile.copy(maxMinutes = it)) }, step = 5, text = Format::minutes)
    }
    FieldTitle("Pasti da organizzare ogni giorno")
    Choices(
        Profile.MEALS.toList(), { it == profile.mealsPerDay },
        { listOf("Solo cena", "Pranzo e cena", "Anche colazione")[it - 1] }, { onChange(profile.copy(mealsPerDay = it)) },
    )
}

@Composable
fun MoneyFields(profile: Profile, onChange: (Profile) -> Unit) = Column {
    MoneyField("Budget settimanale", profile.weeklyBudgetCents, { onChange(profile.copy(weeklyBudgetCents = it ?: 0)) })
    var cap by rememberSaveable { mutableStateOf(profile.cap.orEmpty()) }
    TextInput(
        cap,
        { text ->
            cap = text.filter(Char::isDigit).take(5)
            onChange(profile.copy(cap = cap.ifEmpty { null }))
        },
        "CAP", Modifier.padding(top = Space.m), help = "Serve solo a trovare i negozi vicini. Puoi lasciarlo vuoto.", wrong = cap.isNotEmpty() && cap.length != 5, keyboard = KeyboardType.Number,
    )
    FieldTitle("Supermercati dove vai", "Scegline quanti vuoi. Confronto i prezzi e ti dico se conviene passare da due.")
    Choices(ChainId.entries, { it in profile.chains }, { it.label }, { onChange(profile.toggleChain(it)) }, multiple = true)
    if (profile.chains.size > 1) {
        FieldTitle("Quale è il principale?", "Lì calcolo il costo del piano.")
        Choices(profile.chains.sorted(), { it == profile.preferredChain }, { it.label }, { onChange(profile.withMainChain(it)) })
    }
}

/** Cucine preferite e obiettivi: preferenze, non vincoli. */
@Composable
fun TasteFields(profile: Profile, catalog: Catalog, onChange: (Profile) -> Unit) = Column {
    val recipes = remember(catalog) { catalog.recipes.values.filter { it.verified && it.kind != RecipeKind.BREAKFAST && it.kind != RecipeKind.SIDE } }
    val sizes = remember(recipes) { recipes.groupingBy { it.family }.eachCount() }
    FieldTitle("Cucine che ti piacciono", if (profile.cuisines.isEmpty()) "Senza scelte le uso tutte." else "Parto da queste e aggiungo le altre solo per non ripetere i piatti o se il budget è stretto.")
    Choices(
        CuisineFamily.entries.filter { it in sizes }, { it in profile.cuisines }, { "${it.label} ${sizes[it]}" },
        { onChange(profile.copy(cuisines = profile.cuisines.toggle(it))) }, multiple = true,
    )
    // Senza valori nutrizionali nel catalogo la scelta non avrebbe effetto: meglio non mostrarla.
    if (recipes.any { it.nutrition != null }) {
        FieldTitle("Che cosa vuoi mangiare di più", "Puoi combinarli. Sono stime sugli ingredienti crudi, non indicazioni mediche.")
        Choices(NutritionGoal.entries, { it in profile.goals }, { it.label }, { onChange(profile.copy(goals = profile.goals.toggle(it))) }, multiple = true)
        for (goal in NutritionGoal.entries.filter { it in profile.goals }) Muted("${goal.label}: ${goal.detail.replaceFirstChar(Char::lowercase)}.", Modifier.padding(top = 4.dp))
    }
}

@Composable
fun FoodFields(profile: Profile, catalog: Catalog, onChange: (Profile) -> Unit) = Column {
    FieldTitle("Alimentazione")
    Choices(DietPreference.entries, { it == profile.diet }, { it.label }, { onChange(profile.copy(diet = it)) })
    FieldTitle("Allergie e intolleranze", "Escludiamo le ricette che contengono questi allergeni e anche quelle che potrebbero contenerli.")
    Choices(
        Allergen.entries, { it in profile.avoidAllergens }, { it.label },
        { onChange(profile.copy(avoidAllergens = profile.avoidAllergens.toggle(it))) }, multiple = true,
    )
    if (profile.avoidAllergens.isNotEmpty()) Notice(CHECK_LABEL, Modifier.padding(top = 8.dp), tone = NoticeTone.WARNING)
    FieldTitle("Alimenti che non vuoi")
    IngredientPicker(
        catalog, profile.dislikedIngredients, "Cerca un alimento da escludere",
        { onChange(profile.copy(dislikedIngredients = profile.dislikedIngredients + it.id)) },
        { onChange(profile.copy(dislikedIngredients = profile.dislikedIngredients - it.id)) },
    )
    Panel(Modifier.padding(top = Space.xl)) { SwitchRow("Niente alcol nelle ricette", profile.avoidAlcohol) { onChange(profile.copy(avoidAlcohol = it)) } }
}

/** Ricerca fra gli ingredienti del catalogo; quelli scelti diventano etichette da togliere con un tocco. */
@Composable
fun IngredientPicker(catalog: Catalog, selected: Set<String>, hint: String, onAdd: (Ingredient) -> Unit, onRemove: (Ingredient) -> Unit) = Column {
    var query by rememberSaveable { mutableStateOf("") }
    SearchField(query, { query = it }, hint)
    val matches = remember(query, selected) {
        val text = query.trim().lowercase()
        if (text.length < 2) emptyList()
        else catalog.ingredients.values.filter { it.id !in selected && text in it.name.lowercase() }
            .sortedWith(compareBy({ !it.name.lowercase().startsWith(text) }, { it.name })).take(6)
    }
    if (matches.isNotEmpty()) Panel(Modifier.padding(top = Space.s)) {
        for (ingredient in matches) ListRow(
            ingredient.name, detail = ingredient.department,
            onClick = {
                onAdd(ingredient)
                query = ""
            },
            trailing = { Glyph(R.drawable.ic_add, null, tint = MaterialTheme.colorScheme.primary) },
        )
    }
    if (query.trim().length >= 2 && matches.isEmpty()) {
        Text("Nessun ingrediente trovato nelle ricette disponibili.", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
    }
    val chosen = selected.mapNotNull(catalog.ingredients::get).sortedBy { it.name }
    if (chosen.isNotEmpty()) FlowRow(Modifier.padding(top = Space.xs), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        for (ingredient in chosen) InputChip(
            true, { onRemove(ingredient) }, { Text(ingredient.name, style = MaterialTheme.typography.bodyMedium) }, shape = MaterialTheme.shapes.small,
            trailingIcon = { Glyph(R.drawable.ic_close, "Togli ${ingredient.name}", Modifier.size(18.dp)) },
        )
    }
}
