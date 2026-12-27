package it.groceryplanner.core.plan

import it.groceryplanner.core.model.Catalog
import it.groceryplanner.core.model.MealPlan
import it.groceryplanner.core.model.MealType
import it.groceryplanner.core.model.MeasureUnit
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.PantryItem
import it.groceryplanner.core.model.PlannedMeal
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.model.Recipe
import it.groceryplanner.core.model.RecipeKind
import it.groceryplanner.core.model.Slot
import it.groceryplanner.core.price.PriceBook
import it.groceryplanner.core.shopping.CostModel
import it.groceryplanner.core.shopping.Needs
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.random.Random

sealed interface PlanResult {
    data class Ready(
        val plan: MealPlan,
        val budget: BudgetCheck,
        /** Ricette che rispettano i vincoli, per tipo di pasto. */
        val available: Map<MealType, Int>,
    ) : PlanResult {
        /** Le ricette sicure sono meno dei pasti: il piano è costretto a ripetersi. */
        val forcedRepeats: Boolean
            get() = available.any { (type, count) -> type != MealType.BREAKFAST && count < plan.days }
    }

    /** Per almeno un tipo di pasto nessuna ricetta rispetta i vincoli. */
    data class NoRecipes(val type: MealType, val recoverable: Map<Constraint, Int>) : PlanResult
}

data class BudgetCheck(val costCents: Long, val budgetCents: Long, val alternatives: List<BudgetAlternative>) {
    val remainingCents: Long get() = budgetCents - costCents
    val fits: Boolean get() = remainingCents >= 0
}

sealed interface BudgetAlternative {
    val costCents: Long

    /** Stessi pasti, ricette ripetute e più economiche. */
    data class CheapestPlan(val plan: MealPlan, override val costCents: Long) : BudgetAlternative

    data class FewerDays(val days: Int, val plan: MealPlan, override val costCents: Long) : BudgetAlternative

    data class FewerMeals(val mealsPerDay: Int, val plan: MealPlan, override val costCents: Long) : BudgetAlternative

    /** Budget che copre il piano attuale così com'è. */
    data class RaiseBudget(override val costCents: Long) : BudgetAlternative

    /** Costo se questi prodotti base, che forse sono già in casa, non vanno comprati. */
    data class UsePantry(val ingredientIds: List<String>, val plan: MealPlan, override val costCents: Long) : BudgetAlternative
}

data class SwapOption(val recipe: Recipe, val costCents: Long, val deltaCents: Long)

/**
 * Pianificatore deterministico: a parità di dati e di [MealPlan.seed] produce sempre lo stesso piano.
 *
 * I vincoli rigidi sono applicati da [RecipeFilter] prima della ricerca. La ricerca minimizza una
 * somma di centesimi: una quota del costo reale alla cassa (così gli ingredienti condivisi e le
 * confezioni già aperte contano), le penalità per la monotonia e, molto più pesante, lo sforamento
 * del budget.
 */
class Planner(
    private val catalog: Catalog,
    private val profile: Profile,
    private val pantry: Pantry,
    private val prices: PriceBook,
) {
    private val costs = CostModel(catalog, pantry) { prices.quote(profile.preferredChain, it) }
    private val candidates = MealType.entries.associateWith { RecipeFilter.candidates(catalog, profile, it) }

    /** Nuovo piano. Dei pasti in [keep] restano quelli bloccati e ancora compatibili con il profilo. */
    fun generate(startDate: LocalDate, seed: Int = 0, keep: List<PlannedMeal> = emptyList()): PlanResult =
        fill(startDate, seed, keep.filter { it.locked })

    /**
     * Adatta un piano esistente a un profilo modificato: conserva i pasti ancora validi, sostituisce
     * gli altri e aggiunge o toglie giorni e pasti. Le porzioni cambiate a mano restano.
     */
    fun adapt(plan: MealPlan, previousPeople: Int): PlanResult = fill(
        plan.startDate, plan.seed,
        plan.meals.map { if (it.servings == previousPeople) it.copy(servings = profile.people) else it },
    )

    private fun fill(startDate: LocalDate, seed: Int, keep: List<PlannedMeal>): PlanResult {
        val slots = slots(profile.planDays, profile.mealTypes)
        val fixed = keep.filter { it.slot in slots && stillValid(it) }
        slots.map { it.type }.distinct().firstOrNull { type ->
            candidates.getValue(type).isEmpty() && slots.any { s -> s.type == type && fixed.none { it.slot == s } }
        }?.let { return PlanResult.NoRecipes(it, RecipeFilter.recoverable(catalog, profile, it)) }

        val meals = search(slots, fixed, seed, Weights.VARIED)
        val plan = MealPlan(startDate, profile.planDays, meals, seed, catalog.data.version)
        return PlanResult.Ready(plan, check(plan), available(slots))
    }

    /** Confronto con il budget. Le alternative si calcolano solo se il piano non ci rientra. */
    fun check(plan: MealPlan): BudgetCheck {
        val cost = cost(plan.meals)
        val fixed = plan.meals.filter { it.locked && stillValid(it) }
        val alternatives = if (cost <= profile.weeklyBudgetCents) emptyList() else alternatives(plan, fixed, cost)
        return BudgetCheck(cost, profile.weeklyBudgetCents, alternatives)
    }

    /** Pasti del piano che non rispettano (più) i vincoli, con il motivo. */
    fun conflicts(plan: MealPlan): Map<Slot, Set<Constraint>> = plan.meals.mapNotNull { meal ->
        val recipe = meal.recipeId?.let(catalog.recipes::get) ?: return@mapNotNull null
        RecipeFilter.violations(recipe, profile).takeIf { it.isNotEmpty() }?.let { meal.slot to it }
    }.toMap()

    private fun available(slots: List<Slot>) = slots.map { it.type }.distinct().associateWith { candidates.getValue(it).size }

    /** Costo alla cassa dei pasti indicati, dispensa esclusa. */
    fun cost(meals: List<PlannedMeal>): Long =
        Needs.of(meals, catalog).values.sumOf { costs.cents(it.ingredientId, it.amount, it.unspecified) }

    /** Una ricetta bloccata che non rispetta più il profilo (per esempio una nuova allergia) decade. */
    fun stillValid(meal: PlannedMeal): Boolean {
        val id = meal.recipeId ?: return true
        val recipe = catalog.recipes[id] ?: return false
        return RecipeFilter.suits(recipe, meal.slot.type) && RecipeFilter.allowed(recipe, profile)
    }

    /** Ricette con cui sostituire un pasto, dalla più adatta, con l'effetto sul costo totale. */
    fun swapOptions(plan: MealPlan, slot: Slot, limit: Int = Int.MAX_VALUE): List<SwapOption> {
        val current = plan.meal(slot) ?: return emptyList()
        val before = cost(plan.meals)
        val meals = plan.meals.sortedBy { it.slot }
        val state = State(meals, plan.seed, Weights.VARIED)
        val index = meals.indexOfFirst { it.slot == slot }
        val planned = plan.meals.mapNotNull { it.recipeId }.toSet()
        return RecipeFilter.selectable(catalog, profile, slot.type).filter { it.id != current.recipeId }
            .map { recipe -> compiled.getValue(recipe.id).let { Triple(recipe, state.scoreWith(index, it), state.costWith(index, it)) } }
            // Chi cambia un pasto cerca un piatto nuovo: contorni e ricette già in programma vengono dopo.
            .sortedWith(compareBy({ it.first.kind == RecipeKind.SIDE }, { it.first.id in planned }, { it.second }, { it.first.id }))
            .take(limit)
            .map { (recipe, _, cost) -> SwapOption(recipe, cost, cost - before) }
    }

    fun swap(plan: MealPlan, slot: Slot, recipeId: String): MealPlan {
        val recipe = requireNotNull(catalog.recipes[recipeId]) { "Ricetta sconosciuta: $recipeId" }
        require(RecipeFilter.suits(recipe, slot.type) && RecipeFilter.allowed(recipe, profile)) {
            "La ricetta non rispetta i vincoli del profilo"
        }
        return plan.update(slot) { it.copy(recipeId = recipeId, locked = true, done = false) }
    }

    private fun slots(days: Int, types: List<MealType>) = (0 until days).flatMap { day -> types.map { Slot(day, it) } }

    private fun alternatives(plan: MealPlan, fixed: List<PlannedMeal>, cost: Long): List<BudgetAlternative> = buildList {
        val budget = profile.weeklyBudgetCents
        val cheapestMeals = search(plan.meals.map { it.slot }, fixed, plan.seed, Weights.CHEAPEST)
        val cheapest = cost(cheapestMeals)
        if (cheapest < cost) add(BudgetAlternative.CheapestPlan(plan.copy(meals = cheapestMeals), cheapest))

        val basics = Pantry.BASICS.filter { id -> pantry.find(id) == null }
        val stocked = Planner(catalog, profile, basics.fold(pantry) { all, id -> all.with(PantryItem(id)) }, prices)
        val stockedMeals = stocked.search(plan.meals.map { it.slot }, fixed, plan.seed, Weights.VARIED)
        val stockedCost = stocked.cost(stockedMeals)
        val used = Needs.of(stockedMeals, catalog).keys.filter { it in basics }
        if (used.isNotEmpty() && stockedCost < cost) {
            add(BudgetAlternative.UsePantry(used, plan.copy(meals = stockedMeals), stockedCost))
        }

        if (cheapest > budget) {
            for (days in profile.planDays - 1 downTo 1) {
                val meals = search(slots(days, profile.mealTypes), fixed.filter { it.slot.day < days }, plan.seed, Weights.CHEAPEST)
                val reduced = cost(meals)
                if (reduced <= budget) {
                    add(BudgetAlternative.FewerDays(days, plan.copy(days = days, meals = meals), reduced))
                    break
                }
            }
            if (profile.mealsPerDay > 1) {
                val types = profile.copy(mealsPerDay = profile.mealsPerDay - 1).mealTypes
                val meals = search(slots(profile.planDays, types), fixed.filter { it.slot.type in types }, plan.seed, Weights.CHEAPEST)
                val reduced = cost(meals)
                if (reduced <= budget) add(BudgetAlternative.FewerMeals(profile.mealsPerDay - 1, plan.copy(meals = meals), reduced))
            }
        }
        add(BudgetAlternative.RaiseBudget(roundUp(cost)))
    }

    /** Arrotonda all'euro superiore, così il budget proposto basta davvero. */
    private fun roundUp(cents: Long) = (cents + 99) / 100 * 100

    private fun search(slots: List<Slot>, fixed: List<PlannedMeal>, seed: Int, weights: Weights): List<PlannedMeal> {
        val pinned = fixed.associateBy { it.slot }
        val free = slots.indices.filter { slots[it] !in pinned }
        val empty = slots.map { pinned[it] ?: PlannedMeal(it, null, profile.people) }

        // Partenze diverse riducono il rischio di fermarsi su una soluzione mediocre.
        val greedy = State(empty, seed, weights)
        free.forEach { greedy.set(it, greedy.best(it)) }
        val frugal = State(empty, seed, weights)
        free.forEach { frugal.set(it, frugal.cheapest(it)) }
        val starts = mutableListOf(greedy, frugal)
        // Partendo dal piano più economico, se il budget è raggiungibile il risultato ci rientra.
        if (weights == Weights.VARIED) starts += State(search(slots, fixed, seed, Weights.CHEAPEST), seed, weights)
        val best = starts.onEach { improve(it, free) }.minBy { it.score() }
        return perturb(best, free, seed, weights).meals()
    }

    /** Cambia alcuni pasti in modo pseudocasuale ma ripetibile e tiene il risultato solo se migliora. */
    private fun perturb(start: State, free: List<Int>, seed: Int, weights: Weights): State {
        if (free.size < 3) return start
        val random = Random(seed)
        var best = start
        repeat(PERTURBATIONS) {
            val trial = State(best.meals(), seed, weights)
            repeat(minOf(4, free.size / 2)) {
                val index = free[random.nextInt(free.size)]
                trial.set(index, trial.options(index).let { it[random.nextInt(it.size)] })
            }
            improve(trial, free)
            if (trial.score() < best.score() - 1e-6) best = trial
        }
        return best
    }

    private fun improve(state: State, free: List<Int>) {
        repeat(MAX_PASSES) {
            var changed = false
            for (index in free) {
                val before = state.score()
                val option = state.best(index)
                if (state.scoreWith(index, option) < before - 1e-6) {
                    state.set(index, option)
                    changed = true
                }
            }
            if (!changed) return
        }
    }

    private val ingredientIds = catalog.ingredients.keys.toList()
    private val compiled: Map<String, Compiled> = run {
        val positions = ingredientIds.withIndex().associate { it.value to it.index }
        catalog.recipes.values.associate { it.id to Compiled(it, positions) }
    }
    private val options = candidates.mapValues { (_, recipes) -> recipes.map { compiled.getValue(it.id) } }

    /** Ricetta con dosi per porzione in vettori: la ricerca la valuta decine di migliaia di volte. */
    private inner class Compiled(val recipe: Recipe, positions: Map<String, Int>) {
        private val totals = recipe.ingredients.groupBy { positions.getValue(it.ingredientId) }
        val ingredients = totals.keys.toIntArray()
        val perServing = DoubleArray(ingredients.size) { i -> totals.getValue(ingredients[i]).sumOf { it.amount ?: 0.0 } / recipe.servings }
        val unspecified = IntArray(ingredients.size) { i -> totals.getValue(ingredients[i]).count { it.amount == null } }
        val breakfast = recipe.kind == RecipeKind.BREAKFAST
        val protein = protein(recipe)
        private val pieces = recipe.ingredients.filter { it.amount != null && catalog.ingredient(it.ingredientId).unit == MeasureUnit.PIECE }
            .map { it.amount!! / recipe.servings }.toDoubleArray()
        private var noiseSeed: Int? = null
        private var noise = 0.0

        /** Piccola preferenza pseudocasuale che dipende solo dal seme: rende diversi due piani altrimenti pari. */
        fun noise(seed: Int): Double {
            if (noiseSeed != seed) {
                noise = (hash(seed, recipe.id) % NOISE).toDouble()
                noiseSeed = seed
            }
            return noise
        }

        /** Dosi scomode, come un quarto di uovo, sono sconsigliate ma non vietate. */
        fun awkward(servings: Int): Boolean = pieces.any { perServing ->
            (perServing * servings * 2).let { abs(it - it.roundToLong()) > 0.01 }
        }
    }

    private fun protein(recipe: Recipe): String {
        val main = recipe.ingredients.filter { catalog.ingredient(it.ingredientId).department in PROTEIN_DEPARTMENTS }
            .maxByOrNull { it.amount ?: 0.0 }?.ingredientId ?: return "vegetale"
        return MEATS.firstOrNull { it in main } ?: main
    }

    private val memo = CostCache()

    private fun cents(ingredient: Int, amount: Double, unspecified: Int): Long {
        // Arrotondare al milligrammo evita che errori accumulati cambino il numero di confezioni.
        val milli = (amount * 1000).roundToLong().coerceAtLeast(0)
        if (milli == 0L && unspecified <= 0) return 0
        val key = ((milli shl 9) or ingredient.toLong() shl 1) or (if (unspecified > 0) 1L else 0L)
        return memo.getOrPut(key) { costs.cents(ingredientIds[ingredient], milli / 1000.0, unspecified) }
    }

    /** Piano parziale con costo e penalità aggiornati in modo incrementale. */
    private inner class State(start: List<PlannedMeal>, private val seed: Int, private val weights: Weights) {
        private val base = start
        private val chosen = arrayOfNulls<Compiled>(start.size)
        private val amounts = DoubleArray(ingredientIds.size)
        private val unspecified = IntArray(ingredientIds.size)
        private val deltaAmount = DoubleArray(ingredientIds.size)
        private val deltaCount = IntArray(ingredientIds.size)
        private val days = IntArray(start.size) { start[it].slot.day }
        private val mains = start.indices.filter { start[it].slot.type != MealType.BREAKFAST }.toIntArray()
        private val positions = IntArray(start.size) { mains.indexOf(it) }

        /** Costo attuale di ogni ingrediente: evita di ricalcolarlo per ogni ricetta provata. */
        private val paid = LongArray(ingredientIds.size)
        private var cost = 0L
        private var monotony = 0.0

        init {
            start.forEachIndexed { index, meal -> meal.recipeId?.let(compiled::get)?.let { set(index, it) } }
        }

        fun meals(): List<PlannedMeal> = base.mapIndexed { i, meal -> meal.copy(recipeId = chosen[i]?.recipe?.id) }

        fun options(index: Int): List<Compiled> = options.getValue(base[index].slot.type)

        fun set(index: Int, recipe: Compiled) {
            cost = costWith(index, recipe)
            monotony += penalty(index, recipe) - currentPenalty(index)
            val old = chosen[index]
            old?.let { apply(it, base[index].servings, -1, amounts, unspecified) }
            apply(recipe, base[index].servings, 1, amounts, unspecified)
            old?.let(::pay)
            pay(recipe)
            chosen[index] = recipe
        }

        private fun pay(recipe: Compiled) {
            for (id in recipe.ingredients) paid[id] = cents(id, amounts[id], unspecified[id])
        }

        private fun apply(recipe: Compiled, servings: Int, sign: Int, target: DoubleArray, counts: IntArray) {
            for (i in recipe.ingredients.indices) {
                target[recipe.ingredients[i]] += sign * recipe.perServing[i] * servings
                counts[recipe.ingredients[i]] += sign * recipe.unspecified[i]
            }
        }

        fun costWith(index: Int, recipe: Compiled): Long {
            val old = chosen[index]
            val servings = base[index].servings
            old?.let { apply(it, servings, -1, deltaAmount, deltaCount) }
            apply(recipe, servings, 1, deltaAmount, deltaCount)
            val change = settle(recipe) + (old?.let(::settle) ?: 0L)
            return cost + change
        }

        /** Somma le differenze di costo e azzera i vettori d'appoggio, così nessun ingrediente conta due volte. */
        private fun settle(recipe: Compiled): Long {
            var change = 0L
            for (id in recipe.ingredients) {
                if (deltaAmount[id] != 0.0 || deltaCount[id] != 0) {
                    change += cents(id, amounts[id] + deltaAmount[id], unspecified[id] + deltaCount[id]) - paid[id]
                }
                deltaAmount[id] = 0.0
                deltaCount[id] = 0
            }
            return change
        }

        fun score(): Double = score(cost, monotony)

        fun scoreWith(index: Int, recipe: Compiled): Double = scoreWith(index, recipe, currentPenalty(index))

        private fun scoreWith(index: Int, recipe: Compiled, released: Double): Double =
            score(costWith(index, recipe), monotony + penalty(index, recipe) - released)

        private fun currentPenalty(index: Int): Double = chosen[index]?.let { penalty(index, it) } ?: 0.0

        // Le opzioni sono già in ordine di identificativo: a parità di valore vince sempre la prima.
        fun best(index: Int): Compiled {
            val released = currentPenalty(index)
            return options(index).minBy { scoreWith(index, it, released) }
        }

        fun cheapest(index: Int): Compiled = options(index).minBy { costWith(index, it) }

        private fun score(cents: Long, monotony: Double): Double {
            val excess = (cents - profile.weeklyBudgetCents).coerceAtLeast(0)
            val overspent = if (excess > 0) OVER_BUDGET_FIXED + excess * OVER_BUDGET else 0.0
            val tight = (cents - profile.weeklyBudgetCents * COMFORT).coerceAtLeast(0.0) * TIGHT
            return cents * weights.cost + tight + overspent + monotony * weights.variety
        }

        /** Quanto la ricetta, in quella posizione, rende il piano monotono o scomodo. */
        private fun penalty(index: Int, recipe: Compiled): Double {
            var result = recipe.noise(seed)
            if (recipe.awkward(base[index].servings)) result += AWKWARD
            val day = days[index]
            var repeats = 0
            var close = 0
            for (other in chosen.indices) {
                if (other == index || chosen[other] !== recipe) continue
                repeats++
                if (abs(days[other] - day) <= 1) close++
            }
            if (recipe.breakfast) return result + repeats * REPEATED_BREAKFAST
            result += repeats * REPEATED_MAIN + close * REPEATED_SOON
            val position = positions[index]
            for (near in position - 1..position + 1 step 2) {
                if (near !in mains.indices) continue
                val other = chosen[mains[near]] ?: continue
                if (other.recipe.cuisine == recipe.recipe.cuisine) result += SAME_CUISINE
                if (other.protein == recipe.protein) result += SAME_PROTEIN
                if (days[mains[near]] == day && other.recipe.kind == recipe.recipe.kind) result += SAME_KIND
            }
            return result
        }
    }

    private enum class Weights(val cost: Double, val variety: Double) {
        VARIED(0.25, 1.0),
        CHEAPEST(1.0, 0.05),
    }

    private companion object {
        // Penalità in centesimi equivalenti.
        const val OVER_BUDGET_FIXED = 100_000.0
        const val OVER_BUDGET = 20.0
        // I prezzi sono in gran parte stime: oltre il 92% del budget la varietà deve valere di più.
        const val COMFORT = 0.92
        const val TIGHT = 1.5
        const val REPEATED_MAIN = 700.0
        const val REPEATED_SOON = 500.0
        const val REPEATED_BREAKFAST = 45.0
        const val SAME_CUISINE = 60.0
        const val SAME_PROTEIN = 90.0
        const val SAME_KIND = 40.0
        const val AWKWARD = 150.0
        const val NOISE = 180
        const val MAX_PASSES = 6
        const val PERTURBATIONS = 24
        val PROTEIN_DEPARTMENTS = setOf("Carne", "Pesce")
        val MEATS = listOf("pollo", "manzo", "maiale", "agnello", "tacchino", "vitello")

        fun hash(seed: Int, id: String): Int {
            var value = seed * 31 + 17
            for (char in id) value = value * 31 + char.code
            value = value xor (value ushr 15)
            return value * -1640531527 ushr 1
        }
    }
}
