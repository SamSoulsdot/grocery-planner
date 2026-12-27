package it.groceryplanner.core

import it.groceryplanner.core.model.Catalog
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.MealPlan
import it.groceryplanner.core.model.MealType
import it.groceryplanner.core.model.Nutrition
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.PantryItem
import it.groceryplanner.core.model.PlannedMeal
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.model.Slot
import it.groceryplanner.core.model.family
import it.groceryplanner.core.plan.BudgetAlternative
import it.groceryplanner.core.plan.BudgetCheck
import it.groceryplanner.core.plan.Constraint
import it.groceryplanner.core.plan.PlanResult
import it.groceryplanner.core.plan.Planner
import it.groceryplanner.core.price.PriceBook
import it.groceryplanner.core.price.PriceOrigin
import it.groceryplanner.core.price.PriceRecord
import it.groceryplanner.core.shopping.CustomItem
import it.groceryplanner.core.shopping.ShoppingLine
import it.groceryplanner.core.shopping.ShoppingList
import it.groceryplanner.core.shopping.ShoppingListBuilder
import it.groceryplanner.core.shopping.ShoppingState
import java.time.LocalDate
import java.time.LocalTime

/** I documenti dell'utente. [profile] null: la configurazione iniziale non è ancora stata fatta. */
data class UserData(
    val profile: Profile? = null,
    val pantry: Pantry = Pantry(),
    val plan: MealPlan? = null,
    val shopping: ShoppingState = ShoppingState(),
)

/** Esito di un'operazione che può cambiare il piano. [user] va sempre salvato. */
data class PlanChange(
    val user: UserData,
    val replacedMeals: Int = 0,
    /** Nessuna ricetta rispetta i vincoli per questo tipo di pasto. */
    val noRecipes: PlanResult.NoRecipes? = null,
)

/**
 * Fotografia coerente di dati dell'utente, catalogo e prezzi. Lista, costi e conflitti sono sempre
 * derivati da qui, quindi una modifica al piano aggiorna tutto il resto senza passaggi intermedi.
 */
class Workspace(val catalog: Catalog, val user: UserData, val records: List<PriceRecord>, val today: LocalDate) {
    /** Il negozio scelto per questa spesa vale anche per i costi del piano. */
    val profile: Profile = (user.profile ?: Profile()).let { saved -> user.shopping.chain?.let(saved::withMainChain) ?: saved }
    val pantry: Pantry get() = user.pantry
    val plan: MealPlan? get() = user.plan
    val prices = PriceBook(records, today)

    val planner: Planner by lazy { Planner(catalog, profile, pantry, prices) }
    val list: ShoppingList by lazy { ShoppingListBuilder.build(plan, catalog, profile, pantry, prices, user.shopping) }

    /** Spesa prevista: comprende prezzi pagati, quantità cambiate a mano e articoli aggiunti. */
    val spendCents: Long get() = list.totalCents
    val remainingCents: Long get() = profile.weeklyBudgetCents - spendCents

    /** Ricette del piano che non rispettano il profilo, per esempio dopo una sincronizzazione. */
    val conflicts: Map<Slot, Set<Constraint>> by lazy { plan?.let(planner::conflicts).orEmpty() }

    /** Pasti presi da una cucina diversa da quelle scelte, per non ripetere lo stesso piatto. */
    val otherCuisines: Int by lazy {
        val chosen = profile.cuisines
        if (chosen.isEmpty()) 0 else plan?.meals.orEmpty().count { meal ->
            val recipe = meal.recipeId?.let(catalog.recipes::get)
            recipe != null && meal.slot.type != MealType.BREAKFAST && recipe.family !in chosen
        }
    }

    /** Valori medi per persona di un pasto principale del piano; null se pochi piatti hanno valori affidabili. */
    val averageNutrition: Nutrition? by lazy {
        val mains = plan?.meals.orEmpty().filter { it.slot.type != MealType.BREAKFAST }.mapNotNull { it.recipeId?.let(catalog.recipes::get) }
        val known = mains.mapNotNull { it.nutrition }
        if (known.isEmpty() || known.size * 2 < mains.size) null else known.fold(Nutrition.ZERO, Nutrition::plus) * (1.0 / known.size)
    }

    /** Costoso: propone alternative quando il piano supera il budget. */
    fun budgetCheck(): BudgetCheck? = plan?.let(planner::check)

    val planEnded: Boolean get() = plan?.let { it.endDate < today } ?: false

    /** Primo pasto da cucinare, considerando l'ora per i pasti di oggi. */
    fun nextMeal(now: LocalTime): PlannedMeal? = plan?.let { plan ->
        plan.meals.sortedBy { it.slot }.firstOrNull { meal ->
            val date = plan.date(meal.slot)
            meal.recipeId != null && !meal.done && (date > today || (date == today && now < lastCall(meal.slot.type)))
        }
    }

    private fun lastCall(type: MealType): LocalTime = when (type) {
        MealType.BREAKFAST -> LocalTime.of(11, 0)
        MealType.LUNCH -> LocalTime.of(15, 0)
        MealType.DINNER -> LocalTime.of(23, 0)
    }

    // ---- Piano -------------------------------------------------------------------------------

    /**
     * Crea il piano che parte da [start]. Con la stessa data cambia le ricette non bloccate e non
     * ancora cucinate; con una data nuova apre un'altra settimana, con una lista della spesa vuota.
     */
    fun newPlan(start: LocalDate, keepLeftovers: Boolean = false): PlanChange {
        val old = plan
        val sameWeek = old != null && old.startDate == start
        val prepared = if (old == null || sameWeek) {
            user
        } else {
            user.copy(
                pantry = if (keepLeftovers) ShoppingListBuilder.pantryAfter(old, catalog, pantry, list) else pantry,
                shopping = ShoppingState(chain = user.shopping.chain, custom = user.shopping.custom.filter { it.id !in user.shopping.customBought }),
            )
        }
        val done = if (sameWeek) old.meals.filter { it.done }.associateBy { it.slot } else emptyMap()
        val keep = if (sameWeek) old.meals.map { if (it.done) it.copy(locked = true) else it } else emptyList()
        return when (val result = prepared.workspace().planner.generate(start, (old?.seed ?: -1) + 1, keep, old?.remembered().orEmpty())) {
            is PlanResult.NoRecipes -> PlanChange(user, noRecipes = result)
            is PlanResult.Ready -> PlanChange(
                prepared.copy(plan = result.plan.copy(meals = result.plan.meals.map { meal -> done[meal.slot]?.takeIf { it.recipeId == meal.recipeId } ?: meal })),
            )
        }
    }

    /** Cucine o obiettivi diversi: i pasti del piano restano adatti, ma sono stati scelti con altri gusti. */
    fun tastesDiffer(new: Profile): Boolean =
        plan != null && !planEnded && (new.cuisines != profile.cuisines || new.goals != profile.goals)

    /**
     * Salva il profilo e adatta il piano: i vincoli nuovi valgono subito, i pasti ancora adatti restano.
     * Con [refresh] sceglie di nuovo tutte le ricette non bloccate e non ancora cucinate.
     */
    fun withProfile(new: Profile, refresh: Boolean = false): PlanChange {
        val old = user.profile ?: return PlanChange(user.copy(profile = new))
        val saved = user.copy(profile = new)
        val plan = plan ?: return PlanChange(saved)
        val affectsPlan = old.copy(cap = new.cap, preferredChain = new.preferredChain, otherChains = new.otherChains, weeklyBudgetCents = new.weeklyBudgetCents, travelCentsPerKm = new.travelCentsPerKm) != new
        if (!affectsPlan) return PlanChange(saved)
        if (refresh) {
            val change = saved.workspace().newPlan(plan.startDate)
            if (change.noRecipes == null) return change.copy(replacedMeals = plan.replacedIn(checkNotNull(change.user.plan)))
        }
        return adapt(saved, plan, old.people)
    }

    /** Sostituisce i pasti in conflitto con il profilo attuale. */
    fun resolveConflicts(): PlanChange = plan?.let { adapt(user, it, profile.people) } ?: PlanChange(user)

    private fun adapt(saved: UserData, plan: MealPlan, previousPeople: Int): PlanChange {
        val planner = saved.workspace().planner
        return when (val result = planner.adapt(plan, previousPeople)) {
            is PlanResult.Ready -> PlanChange(
                saved.copy(plan = result.plan), replacedMeals = plan.replacedIn(result.plan),
            )
            is PlanResult.NoRecipes -> {
                // Meglio un pasto vuoto di una ricetta non sicura.
                val conflicts = planner.conflicts(plan).keys
                val cleared = plan.copy(meals = plan.meals.map { if (it.slot in conflicts) it.copy(recipeId = null, locked = false) else it })
                PlanChange(saved.copy(plan = cleared), replacedMeals = conflicts.size, noRecipes = result)
            }
        }
    }

    private fun MealPlan.replacedIn(new: MealPlan): Int = meals.count { meal -> new.meal(meal.slot).let { it != null && it.recipeId != meal.recipeId } }

    fun swap(slot: Slot, recipeId: String): UserData = user.copy(plan = planner.swap(checkNotNull(plan), slot, recipeId))

    /** Pasto fuori casa: non genera acquisti. */
    fun skip(slot: Slot): UserData = meal(slot) { it.copy(recipeId = null, locked = true, done = false) }

    /** Rimette in piano un pasto saltato con la ricetta più adatta; null se non ne esistono. */
    fun restore(slot: Slot): UserData? {
        val plan = checkNotNull(plan)
        val best = planner.swapOptions(plan, slot, 1).firstOrNull() ?: return null
        return meal(slot) { it.copy(recipeId = best.recipe.id, locked = false) }
    }

    fun toggleLock(slot: Slot): UserData = meal(slot) { it.copy(locked = !it.locked) }

    fun toggleDone(slot: Slot): UserData = meal(slot) { it.copy(done = !it.done) }

    fun servings(slot: Slot, servings: Int): UserData = meal(slot) { it.copy(servings = servings.coerceIn(Profile.PEOPLE)) }

    private fun meal(slot: Slot, change: (PlannedMeal) -> PlannedMeal) = user.copy(plan = plan?.update(slot, change))

    /** Applica un'alternativa proposta: il piano è quello già calcolato, quindi il costo promesso è esatto. */
    fun apply(alternative: BudgetAlternative): UserData {
        val saved = user.profile ?: Profile()
        return when (alternative) {
            is BudgetAlternative.CheapestPlan -> user.copy(plan = alternative.plan)
            is BudgetAlternative.UsePantry -> user.copy(
                plan = alternative.plan,
                pantry = alternative.ingredientIds.fold(pantry) { all, id -> all.with(PantryItem(id)) },
            )
            is BudgetAlternative.RaiseBudget -> user.copy(profile = saved.copy(weeklyBudgetCents = alternative.costCents))
            is BudgetAlternative.FewerDays -> user.copy(profile = saved.copy(planDays = alternative.days), plan = alternative.plan)
            is BudgetAlternative.FewerMeals -> user.copy(profile = saved.copy(mealsPerDay = alternative.mealsPerDay), plan = alternative.plan)
        }
    }

    // ---- Lista della spesa -------------------------------------------------------------------

    fun check(id: String, paidCents: Long? = null): UserData {
        val line = list.lines.firstOrNull { it.id == id } ?: return user
        return shopping { ShoppingListBuilder.check(it, line, paidCents) }
    }

    fun uncheck(id: String): UserData = shopping { ShoppingListBuilder.uncheck(it, id) }

    /** [amount] null torna alla quantità calcolata dal piano. */
    fun quantity(id: String, amount: Double?): UserData = shopping {
        it.copy(overrides = if (amount == null || amount <= 0) it.overrides - id else it.overrides + (id to amount))
    }

    fun remove(id: String): UserData = shopping { it.copy(removed = it.removed + id, overrides = it.overrides - id) }

    fun restoreLine(id: String): UserData = shopping { it.copy(removed = it.removed - id) }

    fun saveCustom(item: CustomItem): UserData = shopping { state ->
        state.copy(custom = if (state.custom.any { it.id == item.id }) state.custom.map { if (it.id == item.id) item else it } else state.custom + item)
    }

    fun removeCustom(id: String): UserData = shopping { state -> state.copy(custom = state.custom.filterNot { it.id == id }, customBought = state.customBought - id) }

    fun toggleCustom(id: String): UserData = shopping { it.copy(customBought = if (id in it.customBought) it.customBought - id else it.customBought + id) }

    fun chooseChain(chain: ChainId?): UserData = shopping { state -> state.copy(chain = chain, places = state.places.filterValues { it != chain }) }

    /** Decide in quale supermercato comprare un prodotto; null o il principale lo riportano a quello principale. */
    fun buyAt(ids: Collection<String>, chain: ChainId?): UserData = shopping { state ->
        state.copy(places = if (chain == null || chain == list.chain) state.places - ids.toSet() else state.places + ids.associateWith { chain })
    }

    /** Il prodotto è già in casa: va in dispensa e sparisce dalla lista. */
    fun haveAtHome(id: String): UserData = user.copy(pantry = pantry.with(PantryItem(id)))

    private fun shopping(change: (ShoppingState) -> ShoppingState) = user.copy(shopping = change(user.shopping))

    /** Prezzo osservato alla cassa, se la riga corrisponde a una sola confezione o a un prodotto a peso. */
    fun observedPrice(line: ShoppingLine, paidCents: Long): PriceRecord? {
        val chain = line.chain ?: return null
        val purchase = line.basket.purchases.singleOrNull() ?: return null
        if (paidCents <= 0) return null
        val loose = line.ingredient.loose
        return PriceRecord(
            chain = chain, ingredientId = line.id,
            price = if (loose) paidCents / 100.0 else paidCents / 100.0 / purchase.count,
            amount = if (loose) line.basket.amount else purchase.option.amount,
            observedOn = today, origin = PriceOrigin.USER, sourceName = PriceOrigin.USER.label,
        )
    }

    private fun UserData.workspace() = Workspace(catalog, this, records, today)
}
