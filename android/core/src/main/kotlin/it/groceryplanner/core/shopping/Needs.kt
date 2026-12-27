package it.groceryplanner.core.shopping

import it.groceryplanner.core.model.Catalog
import it.groceryplanner.core.model.Ingredient
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.PlannedMeal
import it.groceryplanner.core.model.Slot
import it.groceryplanner.core.price.Basket
import it.groceryplanner.core.price.Purchasing
import it.groceryplanner.core.price.Quote

/** Fabbisogno complessivo di un ingrediente nel piano. */
data class Need(
    val ingredientId: String,
    val amount: Double,
    /** Quante ricette lo usano senza indicare la dose. */
    val unspecified: Int,
    val usedIn: List<Slot>,
)

/** Quantità ancora da comprare; [amount] null significa "quanto basta". */
data class Missing(val amount: Double?)

object Needs {
    private const val EPSILON = 1e-6

    fun of(meals: List<PlannedMeal>, catalog: Catalog): Map<String, Need> {
        val result = LinkedHashMap<String, Need>()
        for (meal in meals.sortedBy { it.slot }) {
            val recipe = meal.recipeId?.let(catalog.recipes::get) ?: continue
            val factor = meal.servings.toDouble() / recipe.servings
            for (row in recipe.ingredients) {
                val old = result[row.ingredientId] ?: Need(row.ingredientId, 0.0, 0, emptyList())
                result[row.ingredientId] = old.copy(
                    amount = old.amount + (row.amount ?: 0.0) * factor,
                    unspecified = old.unspecified + if (row.amount == null) 1 else 0,
                    usedIn = if (meal.slot in old.usedIn) old.usedIn else old.usedIn + meal.slot,
                )
            }
        }
        return result
    }

    /** Toglie quello che c'è in dispensa. null: non serve comprare nulla. */
    fun missing(amount: Double, unspecified: Int, ingredientId: String, pantry: Pantry): Missing? {
        val stock = pantry.find(ingredientId)
        if (stock != null && stock.amount == null) return null
        val available = stock?.amount ?: 0.0
        return when {
            amount > available + EPSILON -> Missing(amount - available)
            amount > EPSILON -> null
            unspecified > 0 && available <= EPSILON -> Missing(null)
            else -> null
        }
    }
}

/** Costo alla cassa di una quantità, memorizzato perché il pianificatore lo chiede migliaia di volte. */
class CostModel(private val catalog: Catalog, private val pantry: Pantry, quote: (Ingredient) -> Quote) {
    private val quotes = catalog.ingredients.mapValues { quote(it.value) }
    private val memo = HashMap<Triple<String, Double, Boolean>, Long>()

    fun quote(ingredientId: String): Quote = quotes.getValue(ingredientId)

    fun basket(ingredientId: String, needed: Double?): Basket =
        Purchasing.basket(catalog.ingredient(ingredientId), needed, quotes.getValue(ingredientId))

    fun cents(ingredientId: String, amount: Double, unspecified: Int): Long =
        memo.getOrPut(Triple(ingredientId, amount, unspecified > 0)) {
            Needs.missing(amount, unspecified, ingredientId, pantry)?.let { basket(ingredientId, it.amount).cents } ?: 0L
        }
}
