package it.groceryplanner.app.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import it.groceryplanner.app.ui.components.Heading
import it.groceryplanner.app.ui.components.Muted
import it.groceryplanner.app.ui.components.Panel
import it.groceryplanner.app.ui.components.ruled
import it.groceryplanner.app.ui.theme.LocalTones
import it.groceryplanner.app.ui.theme.Space
import it.groceryplanner.core.model.DailyReference
import it.groceryplanner.core.model.Nutrition
import it.groceryplanner.core.model.NutritionGoal
import kotlin.math.roundToInt

private fun grams(value: Double) = "${value.roundToInt()} g"

fun Nutrition.short(): String = "${kcal.roundToInt()} kcal, ${grams(protein)} di proteine, ${grams(fiber)} di fibre"

/** Valori per porzione e quanto coprono del fabbisogno di una giornata. */
@Composable
fun NutritionFacts(nutrition: Nutrition, note: String?, goals: Set<NutritionGoal>) = Column {
    Heading("Valori per porzione")
    val main = listOf(
        "Energia" to "${nutrition.kcal.roundToInt()} kcal", "Proteine" to grams(nutrition.protein), "Carboidrati" to grams(nutrition.carbs),
        "di cui zuccheri" to grams(nutrition.sugars), "Grassi" to grams(nutrition.fat), "di cui saturi" to grams(nutrition.saturated), "Fibre" to grams(nutrition.fiber),
    )
    Panel {
        for ((name, value) in main) Row(
            Modifier.fillMaxWidth().ruled(MaterialTheme.colorScheme.outlineVariant, if (name.startsWith("di cui")) 32.dp else Space.l).padding(horizontal = Space.l, vertical = 9.dp), Arrangement.SpaceBetween,
        ) {
            Text(name, Modifier.padding(start = if (name.startsWith("di cui")) Space.l else 0.dp), style = MaterialTheme.typography.bodyLarge)
            Text(value, style = MaterialTheme.typography.titleSmall, color = LocalTones.current.heading)
        }
    }
    val rich = listOf(
        "vitamina A" to nutrition.vitaminA / DailyReference.VITAMIN_A, "vitamina C" to nutrition.vitaminC / DailyReference.VITAMIN_C,
        "vitamina D" to nutrition.vitaminD / DailyReference.VITAMIN_D, "vitamina E" to nutrition.vitaminE / DailyReference.VITAMIN_E,
        "vitamina B6" to nutrition.vitaminB6 / DailyReference.VITAMIN_B6, "vitamina B12" to nutrition.vitaminB12 / DailyReference.VITAMIN_B12,
        "folati" to nutrition.folate / DailyReference.FOLATE, "ferro" to nutrition.iron / DailyReference.IRON, "calcio" to nutrition.calcium / DailyReference.CALCIUM,
    ).filter { it.second >= SOURCE_OF }.sortedByDescending { it.second }
    if (rich.isNotEmpty()) Text(
        "Copre di una giornata: " + rich.joinToString(", ") { (name, share) -> "$name ${percent(share)}" } + ".",
        Modifier.padding(top = Space.m), style = MaterialTheme.typography.bodyLarge,
    )
    val fits = goals.filter { it.score(nutrition) >= GOOD_FIT }
    if (fits.isNotEmpty()) Text("Adatta ai tuoi obiettivi: ${fits.joinToString(", ") { it.label.lowercase() }}.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge)
    Muted(
        listOfNotNull("Stima sugli ingredienti crudi, dati USDA. Cottura, marca e scarti la cambiano: non è un'indicazione medica.", note).joinToString(" "),
        Modifier.padding(top = 8.dp),
    )
}

private fun percent(share: Double) = if (share > 1) "oltre il 100%" else "${(share * 20).roundToInt() * 5}%"

/** Sotto il 15% del fabbisogno giornaliero la quantità non è significativa (Reg. UE 1169/2011, allegato XIII). */
private const val SOURCE_OF = 0.15
private const val GOOD_FIT = 0.6
