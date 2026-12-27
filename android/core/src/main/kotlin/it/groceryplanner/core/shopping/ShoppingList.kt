package it.groceryplanner.core.shopping

import it.groceryplanner.core.model.Catalog
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.Ingredient
import it.groceryplanner.core.model.MealPlan
import it.groceryplanner.core.model.MeasureUnit
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.PantryItem
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.model.Slot
import it.groceryplanner.core.price.Basket
import it.groceryplanner.core.price.PriceBook
import it.groceryplanner.core.price.PriceStatus
import it.groceryplanner.core.price.Purchasing
import it.groceryplanner.core.price.Quote
import java.time.LocalDate
import kotlinx.serialization.Serializable

@Serializable
data class CustomItem(val id: String, val name: String, val quantity: String = "", val cents: Long? = null)

/** Quello che l'utente ha deciso sulla lista. Il resto è sempre ricalcolato dal piano. */
@Serializable
data class ShoppingState(
    /** Catena scelta per questa spesa; null usa quella del profilo. */
    val chain: ChainId? = null,
    /** Ingrediente → quantità messa nel carrello. */
    val bought: Map<String, Double> = emptyMap(),
    /** Ingrediente → prezzo pagato in centesimi. */
    val paid: Map<String, Long> = emptyMap(),
    /** Ingrediente → quantità da comprare decisa a mano. */
    val overrides: Map<String, Double> = emptyMap(),
    val removed: Set<String> = emptySet(),
    val custom: List<CustomItem> = emptyList(),
    val customBought: Set<String> = emptySet(),
    /** Ingrediente → supermercato diverso dal principale dove comprarlo. */
    val places: Map<String, ChainId> = emptyMap(),
)

data class ShoppingLine(
    val ingredient: Ingredient,
    /** Dove si compra; null se non è stato scelto nessun supermercato. */
    val chain: ChainId?,
    /** Fabbisogno del piano al netto della dispensa; null: quanto basta. */
    val needed: Double?,
    val inPantry: Double?,
    /** Cosa comprare ancora. Vuoto se la riga è già nel carrello. */
    val basket: Basket,
    val bought: Double?,
    /** Costo complessivo: già nel carrello più ancora da comprare. */
    val cents: Long,
    val quote: Quote,
    val paidCents: Long?,
    val edited: Boolean,
    val usedIn: List<Slot>,
    /** Data del primo utilizzo, se il prodotto fresco rischia di non arrivarci. */
    val buyCloseTo: LocalDate?,
) {
    val id: String get() = ingredient.id
    val checked: Boolean get() = bought != null && basket.purchases.isEmpty()

    /** Comprato e poi diventato superfluo dopo una modifica al piano. */
    val noLongerNeeded: Boolean get() = usedIn.isEmpty()

    /** Era spuntato, ma il piano ora ne richiede di più. */
    val needsMore: Boolean get() = bought != null && !checked

    val leftover: Double get() = (basket.amount + (bought ?: 0.0) - (needed ?: 0.0)).coerceAtLeast(0.0)
}

data class ShoppingList(
    val chain: ChainId?,
    val lines: List<ShoppingLine>,
    val custom: List<CustomItem>,
    val customBought: Set<String>,
    /** Ingredienti del piano interamente coperti dalla dispensa. */
    val fromPantry: List<Ingredient>,
    val removed: List<Ingredient>,
) {
    val departments: List<Pair<String, List<ShoppingLine>>> = lines
        .groupBy { it.ingredient.department }.toList()
        .sortedBy { (name, _) -> DEPARTMENTS.indexOf(name).let { if (it < 0) DEPARTMENTS.size else it } }

    /** Righe per supermercato, il principale per primo. Con un solo negozio c'è un solo gruppo. */
    val stores: List<Pair<ChainId?, List<ShoppingLine>>> = lines.groupBy { it.chain }.toList().sortedWith(compareBy({ it.first != chain }, { it.first }))

    val totalCents: Long = lines.sumOf { it.cents } + custom.sumOf { it.cents ?: 0 }
    val inCartCents: Long = lines.filter { it.checked }.sumOf { it.cents } + custom.filter { it.id in customBought }.sumOf { it.cents ?: 0 }

    /** Parte del totale basata su prezzi osservati o pagati, non su stime. */
    val verifiedCents: Long = lines.filter { it.paidCents != null || it.quote.status == PriceStatus.VERIFIED }.sumOf { it.cents }
    val count: Int = lines.size + custom.size
    val checkedCount: Int = lines.count { it.checked } + custom.count { it.id in customBought }

    companion object {
        /** Ordine tipico di un percorso in negozio. */
        val DEPARTMENTS = listOf(
            "Ortofrutta", "Pane", "Carne", "Pesce", "Salumi", "Formaggi", "Latticini e uova", "Frigo",
            "Dispensa", "Etnico", "Spezie", "Bevande", "Surgelati",
        )
    }
}

object ShoppingListBuilder {
    private const val TOLERANCE = 1.02

    fun build(
        plan: MealPlan?,
        catalog: Catalog,
        profile: Profile,
        pantry: Pantry,
        prices: PriceBook,
        state: ShoppingState,
    ): ShoppingList {
        val chain = state.chain ?: profile.preferredChain
        val needs = plan?.let { Needs.of(it.meals, catalog) }.orEmpty()
        val covered = mutableListOf<Ingredient>()
        val lines = mutableListOf<ShoppingLine>()
        for (id in (needs.keys + state.bought.keys).distinct()) {
            val ingredient = catalog.ingredients[id] ?: continue
            val need = needs[id]
            val missing = need?.let { Needs.missing(it.amount, it.unspecified, id, pantry) }
            val bought = state.bought[id]
            if (missing == null && bought == null) {
                covered += ingredient
                continue
            }
            if (id in state.removed && bought == null) continue
            val place = state.places[id] ?: chain
            lines += line(ingredient, place, need, missing, bought, plan, pantry, prices.quote(place, ingredient), state)
        }
        return ShoppingList(
            chain = chain,
            lines = lines.sortedBy { it.ingredient.name.lowercase() },
            custom = state.custom,
            customBought = state.customBought,
            fromPantry = covered.sortedBy { it.name },
            removed = state.removed.filter { it in needs && it !in state.bought }.mapNotNull(catalog.ingredients::get).sortedBy { it.name },
        )
    }

    private fun line(
        ingredient: Ingredient, chain: ChainId?, need: Need?, missing: Missing?, bought: Double?, plan: MealPlan?,
        pantry: Pantry, quote: Quote, state: ShoppingState,
    ): ShoppingLine {
        val id = ingredient.id
        val override = state.overrides[id]
        val target = override ?: missing?.amount
        val basket = when {
            bought == null -> basket(ingredient, target, quote)
            missing == null || target == null || target <= bought * TOLERANCE -> Basket.EMPTY
            else -> basket(ingredient, target - bought, quote)
        }
        val paid = state.paid[id].takeIf { bought != null }
        val boughtCents = when {
            bought == null -> 0L
            paid != null -> paid
            else -> basket(ingredient, bought, quote).cents
        }
        val firstUse = need?.usedIn?.minOrNull()
        val close = if (plan != null && firstUse != null && ingredient.shelfDays != null && firstUse.day >= ingredient.shelfDays) {
            plan.date(firstUse)
        } else {
            null
        }
        return ShoppingLine(
            ingredient = ingredient, chain = chain, needed = missing?.amount, inPantry = pantry.find(id)?.amount, basket = basket,
            bought = bought, cents = boughtCents + basket.cents, quote = quote, paidCents = paid,
            edited = override != null, usedIn = need?.usedIn.orEmpty(), buyCloseTo = close,
        )
    }

    private fun basket(ingredient: Ingredient, amount: Double?, quote: Quote): Basket =
        Purchasing.basket(ingredient, amount, quote)

    /** Spunta una riga registrando la quantità realmente acquistata e, se noto, il prezzo. */
    fun check(state: ShoppingState, line: ShoppingLine, paidCents: Long? = null): ShoppingState {
        val total = (line.bought ?: 0.0) + line.basket.amount
        val paid = paidCents?.let { it + (state.paid[line.id] ?: 0) }
        return state.copy(
            bought = state.bought + (line.id to total),
            paid = if (paid != null) state.paid + (line.id to paid) else state.paid,
        )
    }

    fun uncheck(state: ShoppingState, id: String): ShoppingState = state.copy(bought = state.bought - id, paid = state.paid - id)

    /**
     * Dispensa a fine settimana: si toglie quanto usato e si aggiungono gli avanzi della spesa.
     * I freschi che non durano fino alla settimana dopo non vengono riportati.
     */
    fun pantryAfter(plan: MealPlan, catalog: Catalog, pantry: Pantry, list: ShoppingList): Pantry {
        val needs = Needs.of(plan.meals, catalog)
        val lines = list.lines.filter { it.bought != null }.associateBy { it.id }
        val kept = pantry.items.mapNotNull { item ->
            val amount = item.amount ?: return@mapNotNull item
            val total = amount - (needs[item.ingredientId]?.amount ?: 0.0) + (lines[item.ingredientId]?.bought ?: 0.0)
            PantryItem(item.ingredientId, total).takeIf { total > 1 }
        }
        val present = pantry.items.map { it.ingredientId }.toSet()
        val added = lines.values.filter { it.id !in present }.mapNotNull { line ->
            val shelf = line.ingredient.shelfDays
            val rest = (line.bought ?: 0.0) - (line.needed ?: 0.0)
            when {
                shelf != null && shelf <= plan.days -> null
                line.needed == null && !line.noLongerNeeded -> PantryItem(line.id, null)
                rest > line.ingredient.minimumLeftover() -> PantryItem(line.id, rest)
                else -> null
            }
        }
        return Pantry((kept + added).sortedBy { it.ingredientId })
    }

    private fun Ingredient.minimumLeftover() = if (unit == MeasureUnit.PIECE) 0.9 else 5.0
}
