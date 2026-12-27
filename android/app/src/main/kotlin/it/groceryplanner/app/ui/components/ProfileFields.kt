package it.groceryplanner.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import it.groceryplanner.app.R
import it.groceryplanner.core.model.Allergen
import it.groceryplanner.core.model.Catalog
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.DietPreference
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.Ingredient
import it.groceryplanner.core.model.Profile

@Composable
fun FieldTitle(text: String, help: String? = null) = Column(Modifier.padding(top = 20.dp, bottom = 6.dp)) {
    Text(text, style = MaterialTheme.typography.titleMedium)
    if (help != null) Text(help, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun HouseholdFields(profile: Profile, onChange: (Profile) -> Unit) = Column {
    Stepper("Persone a tavola", profile.people, Profile.PEOPLE, { onChange(profile.copy(people = it)) })
    Stepper("Giorni da organizzare", profile.planDays, Profile.DAYS, { onChange(profile.copy(planDays = it)) })
    FieldTitle("Pasti da organizzare ogni giorno")
    Choices(
        Profile.MEALS.toList(), { it == profile.mealsPerDay },
        { listOf("Solo cena", "Pranzo e cena", "Anche colazione")[it - 1] }, { onChange(profile.copy(mealsPerDay = it)) },
    )
    Stepper("Tempo massimo per ricetta", profile.maxMinutes, Profile.MINUTES, { onChange(profile.copy(maxMinutes = it)) }, step = 5, text = Format::minutes)
}

@Composable
fun MoneyFields(profile: Profile, onChange: (Profile) -> Unit) = Column {
    MoneyField("Budget settimanale", profile.weeklyBudgetCents, { onChange(profile.copy(weeklyBudgetCents = it ?: 0)) }, Modifier.fillMaxWidth())
    var cap by rememberSaveable { mutableStateOf(profile.cap.orEmpty()) }
    OutlinedTextField(
        cap,
        { text ->
            cap = text.filter(Char::isDigit).take(5)
            onChange(profile.copy(cap = cap.ifEmpty { null }))
        },
        Modifier.fillMaxWidth().padding(top = 12.dp), label = { Text("CAP") }, singleLine = true,
        supportingText = { Text("Serve solo a trovare i negozi vicini. Puoi lasciarlo vuoto.") },
        isError = cap.isNotEmpty() && cap.length != 5, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    FieldTitle("Supermercato abituale")
    Choices(ChainId.entries, { it == profile.preferredChain }, { it.label }, { onChange(profile.copy(preferredChain = it.takeIf { it != profile.preferredChain })) })
}

@Composable
fun FoodFields(profile: Profile, catalog: Catalog, onChange: (Profile) -> Unit) = Column {
    FieldTitle("Alimentazione")
    Choices(DietPreference.entries, { it == profile.diet }, { it.label }, { onChange(profile.copy(diet = it)) })
    FieldTitle("Allergie e intolleranze", "Escludiamo le ricette che contengono questi allergeni e anche quelle che potrebbero contenerli.")
    Choices(
        Allergen.entries, { it in profile.avoidAllergens }, { it.label },
        { onChange(profile.copy(avoidAllergens = if (it in profile.avoidAllergens) profile.avoidAllergens - it else profile.avoidAllergens + it)) },
    )
    if (profile.avoidAllergens.isNotEmpty()) Notice(CHECK_LABEL, Modifier.padding(top = 8.dp), tone = NoticeTone.WARNING)
    FieldTitle("Alimenti che non vuoi")
    IngredientPicker(
        catalog, profile.dislikedIngredients, "Cerca un alimento da escludere",
        { onChange(profile.copy(dislikedIngredients = profile.dislikedIngredients + it.id)) },
        { onChange(profile.copy(dislikedIngredients = profile.dislikedIngredients - it.id)) },
    )
    SwitchRow("Niente alcol nelle ricette", profile.avoidAlcohol) { onChange(profile.copy(avoidAlcohol = it)) }
}

@Composable
fun SwitchRow(text: String, checked: Boolean, detail: String? = null, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp).padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Column(Modifier.weight(1f)) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(checked, null)
}

/** Importo in euro scritto all'italiana. Restituisce null finché il testo non è un importo valido. */
@Composable
fun MoneyField(label: String, cents: Long?, onChange: (Long?) -> Unit, modifier: Modifier = Modifier, help: String? = null) {
    var text by rememberSaveable { mutableStateOf(cents?.let { Format.number(it / 100.0, 2) }.orEmpty()) }
    OutlinedTextField(
        text,
        {
            text = it
            onChange(Format.parseEuro(it))
        },
        modifier, label = { Text(label) }, prefix = { Text("€ ") }, singleLine = true,
        isError = text.isNotEmpty() && Format.parseEuro(text) == null, supportingText = help?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

/** Ricerca fra gli ingredienti del catalogo; quelli scelti diventano etichette da togliere con un tocco. */
@Composable
fun IngredientPicker(catalog: Catalog, selected: Set<String>, hint: String, onAdd: (Ingredient) -> Unit, onRemove: (Ingredient) -> Unit) = Column {
    var query by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text(hint) }, singleLine = true)
    val matches = remember(query, selected) {
        val text = query.trim().lowercase()
        if (text.length < 2) emptyList()
        else catalog.ingredients.values.filter { it.id !in selected && text in it.name.lowercase() }
            .sortedWith(compareBy({ !it.name.lowercase().startsWith(text) }, { it.name })).take(6)
    }
    for (ingredient in matches) ListRow(
        ingredient.name, detail = ingredient.department,
        onClick = {
            onAdd(ingredient)
            query = ""
        },
        trailing = { Glyph(R.drawable.ic_add, null, tint = MaterialTheme.colorScheme.primary) },
    )
    if (query.trim().length >= 2 && matches.isEmpty()) {
        Text("Nessun ingrediente trovato nelle ricette disponibili.", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
    }
    val chosen = selected.mapNotNull(catalog.ingredients::get).sortedBy { it.name }
    if (chosen.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (ingredient in chosen) InputChip(
            true, { onRemove(ingredient) }, { Text(ingredient.name) }, trailingIcon = { Glyph(R.drawable.ic_close, "Togli ${ingredient.name}") },
        )
    }
}
