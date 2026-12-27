package it.groceryplanner.core

import it.groceryplanner.core.TestData.catalog
import it.groceryplanner.core.TestData.noPrices
import it.groceryplanner.core.TestData.plan
import it.groceryplanner.core.TestData.planner
import it.groceryplanner.core.TestData.richProfile
import it.groceryplanner.core.TestData.today
import it.groceryplanner.core.model.Allergen
import it.groceryplanner.core.model.Diet
import it.groceryplanner.core.model.DietPreference
import it.groceryplanner.core.model.MealType
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.PantryItem
import it.groceryplanner.core.model.PlannedMeal
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.model.RecipeKind
import it.groceryplanner.core.model.Slot
import it.groceryplanner.core.plan.BudgetAlternative
import it.groceryplanner.core.plan.Constraint
import it.groceryplanner.core.plan.PlanResult
import it.groceryplanner.core.plan.RecipeFilter
import it.groceryplanner.core.shopping.ShoppingListBuilder
import it.groceryplanner.core.shopping.ShoppingState
import kotlin.system.measureTimeMillis
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class PlannerTest {
    private fun ingredientsOf(id: String) = catalog.recipes.getValue(id).ingredients.map { catalog.ingredient(it.ingredientId) }

    @Test
    fun `il piano e completo`() {
        for (meals in 1..3) for (days in listOf(1, 4, 7)) {
            val plan = plan(richProfile.copy(mealsPerDay = meals, planDays = days, maxMinutes = 90)).plan
            assertEquals(meals * days, plan.meals.size)
            assertEquals(plan.meals.size, plan.meals.map { it.slot }.distinct().size)
            assertTrue(plan.meals.all { it.recipeId in catalog.recipes && it.servings == 2 })
        }
    }

    @Test
    fun `stessi dati stesso piano, seme diverso piano diverso`() {
        assertEquals(plan(richProfile, seed = 3).plan, plan(richProfile, seed = 3).plan)
        assertNotEquals(plan(richProfile, seed = 3).plan.meals, plan(richProfile, seed = 4).plan.meals)
    }

    @Test
    fun `nessun allergene evitato entra nel piano, neanche come traccia possibile`() {
        for (allergen in Allergen.entries) {
            val profile = richProfile.copy(avoidAllergens = setOf(allergen), maxMinutes = 180, mealsPerDay = 3)
            for (type in MealType.entries) for (recipe in RecipeFilter.candidates(catalog, profile, type)) {
                assertTrue(ingredientsOf(recipe.id).none { allergen in it.allergens || allergen in it.possibleAllergens }, "${recipe.id} $allergen")
            }
            val result = planner(profile).generate(today)
            if (result is PlanResult.Ready) {
                for (meal in result.plan.meals) {
                    assertTrue(ingredientsOf(meal.recipeId!!).none { allergen in it.allergens || allergen in it.possibleAllergens })
                }
            }
        }
    }

    @Test
    fun `la dieta e rispettata`() {
        for (diet in DietPreference.entries) {
            val plan = plan(richProfile.copy(diet = diet, maxMinutes = 90)).plan
            assertTrue(plan.meals.all { meal -> ingredientsOf(meal.recipeId!!).all { it.diet <= diet.max } }, diet.name)
        }
        assertTrue(Diet.VEGAN < Diet.VEGETARIAN && Diet.VEGETARIAN < Diet.FISH && Diet.FISH < Diet.MEAT)
    }

    @Test
    fun `tempo, esclusioni e alcol sono vincoli rigidi`() {
        val profile = richProfile.copy(maxMinutes = 30, dislikedIngredients = setOf("cipolla", "aglio"), avoidAlcohol = true)
        for (meal in plan(profile).plan.meals) {
            val recipe = catalog.recipes.getValue(meal.recipeId!!)
            assertTrue(recipe.prudentMinutes <= 30 && !recipe.containsAlcohol)
            assertTrue(recipe.ingredients.none { it.ingredientId in profile.dislikedIngredients })
        }
    }

    @Test
    fun `vincoli impossibili vengono spiegati, senza mai proporre di ignorare le allergie`() {
        val result = planner(richProfile.copy(avoidAllergens = Allergen.entries.toSet(), diet = DietPreference.VEGAN, maxMinutes = 10)).generate(today)
        assertIs<PlanResult.NoRecipes>(result)
        assertFalse(Constraint.ALLERGENS.relaxable)
        val time = planner(richProfile.copy(diet = DietPreference.VEGAN, avoidAllergens = setOf(Allergen.MUSTARD, Allergen.SULPHITES), maxMinutes = 10)).generate(today)
        assertIs<PlanResult.NoRecipes>(time)
        assertTrue(time.recoverable.getValue(Constraint.TIME) > 0)
    }

    @Test
    fun `avvisa se le ricette sicure sono troppo poche per variare`() {
        val narrow = plan(richProfile.copy(diet = DietPreference.VEGAN, maxMinutes = 30))
        assertTrue(narrow.forcedRepeats && narrow.available.getValue(MealType.LUNCH) < 7)
        assertFalse(plan(richProfile).forcedRepeats)
    }

    @Test
    fun `con budget ampio non ripete le ricette principali`() {
        val meals = plan(richProfile).plan.meals.map { it.recipeId }
        assertEquals(meals.size, meals.distinct().size)
    }

    @Test
    fun `con budget piu stretto spende meno e rispetta il limite`() {
        val pantry = Pantry(Pantry.BASICS.map { PantryItem(it) })
        val rich = plan(richProfile, pantry)
        val tight = plan(richProfile.copy(weeklyBudgetCents = 7000), pantry)
        assertTrue(tight.budget.fits, "costo ${tight.budget.costCents}")
        assertTrue(tight.budget.costCents <= rich.budget.costCents)
        assertTrue(tight.budget.alternatives.isEmpty())
    }

    @Test
    fun `i contorni non sostituiscono un pasto, ma si possono scegliere`() {
        for (seed in 0..5) {
            val plan = plan(richProfile.copy(weeklyBudgetCents = 7000), seed = seed).plan
            assertTrue(plan.meals.none { catalog.recipes.getValue(it.recipeId!!).kind == RecipeKind.SIDE })
        }
        val planner = planner(richProfile)
        val plan = (planner.generate(today) as PlanResult.Ready).plan
        val options = planner.swapOptions(plan, Slot(0, MealType.LUNCH)).map { it.recipe }
        assertTrue(options.any { it.kind == RecipeKind.SIDE })
        assertTrue(options.first().kind != RecipeKind.SIDE && options.first().id !in plan.meals.map { it.recipeId })
    }

    @Test
    fun `un piatto ripetuto non torna il giorno dopo`() {
        for (seed in 0..5) {
            val meals = plan(richProfile.copy(weeklyBudgetCents = 7000), seed = seed).plan.meals
            for (a in meals) for (b in meals) if (a.slot < b.slot && a.recipeId == b.recipeId) {
                assertTrue(b.slot.day - a.slot.day > 1, "seme $seed: ${a.recipeId} ai giorni ${a.slot.day} e ${b.slot.day}")
            }
        }
    }

    @Test
    fun `se puo lascia un margine, perche i prezzi sono stime`() {
        for (seed in 0..3) {
            val check = plan(richProfile.copy(weeklyBudgetCents = 8000), seed = seed).budget
            assertTrue(check.costCents <= 8000 * 0.95, "seme $seed: ${check.costCents}")
        }
    }

    @Test
    fun `se un piano rientra nel budget lo trova`() {
        for (budget in 4000L..9000L step 1000) for (seed in 0..3) {
            val result = plan(richProfile.copy(weeklyBudgetCents = budget), seed = seed)
            val cheapest = result.budget.alternatives.filterIsInstance<BudgetAlternative.CheapestPlan>().singleOrNull()
            assertTrue(result.budget.fits || (cheapest?.costCents ?: Long.MAX_VALUE) > budget, "budget $budget seme $seed: ${result.budget.costCents} contro ${cheapest?.costCents}")
        }
    }

    @Test
    fun `se il budget non basta lo dice e propone alternative vere`() {
        val profile = richProfile.copy(weeklyBudgetCents = 2500)
        val result = plan(profile)
        assertFalse(result.budget.fits)
        assertEquals(2500 - result.budget.costCents, result.budget.remainingCents)
        val alternatives = result.budget.alternatives
        assertTrue(alternatives.isNotEmpty())
        alternatives.filterIsInstance<BudgetAlternative.FewerDays>().forEach { option ->
            assertTrue(option.costCents <= 2500 && option.days < 7)
        }
        alternatives.filterIsInstance<BudgetAlternative.CheapestPlan>().forEach {
            assertEquals(it.costCents, planner(profile).cost(it.plan.meals))
            assertTrue(it.costCents < result.budget.costCents)
        }
        val raise = alternatives.filterIsInstance<BudgetAlternative.RaiseBudget>().single()
        assertTrue(raise.costCents % 100 == 0L && raise.costCents > 2500)
        val best = alternatives.filterIsInstance<BudgetAlternative.CheapestPlan>().singleOrNull()?.costCents ?: result.budget.costCents
        assertTrue(raise.costCents >= best)
    }

    @Test
    fun `il risparmio dalla dispensa corrisponde al ricalcolo`() {
        val profile = richProfile.copy(weeklyBudgetCents = 2500)
        val result = plan(profile)
        assertFalse(result.budget.fits)
        val option = result.budget.alternatives.filterIsInstance<BudgetAlternative.UsePantry>().single()
        assertTrue(option.costCents < result.budget.costCents && option.ingredientIds.all { it in Pantry.BASICS })
        val withBasics = planner(profile, Pantry(option.ingredientIds.map { PantryItem(it) })).cost(option.plan.meals)
        assertEquals(option.costCents, withBasics)
    }

    @Test
    fun `sostituire un pasto aggiorna costo e lista`() {
        val planner = planner(richProfile)
        val plan = plan(richProfile).plan
        val slot = Slot(2, MealType.DINNER)
        val options = planner.swapOptions(plan, slot)
        assertTrue(options.size > 10 && options.none { it.recipe.id == plan.meal(slot)!!.recipeId })
        for (option in options.take(8)) {
            val swapped = planner.swap(plan, slot, option.recipe.id)
            assertEquals(option.costCents, planner.cost(swapped.meals), option.recipe.id)
            assertEquals(option.deltaCents, option.costCents - planner.cost(plan.meals))
            val list = ShoppingListBuilder.build(swapped, catalog, richProfile, Pantry(), noPrices, ShoppingState())
            assertEquals(option.costCents, list.totalCents)
            assertTrue(list.lines.map { it.id }.containsAll(option.recipe.ingredients.map { it.ingredientId }))
            assertEquals(plan.meals.filter { it.slot != slot }, swapped.meals.filter { it.slot != slot })
        }
    }

    @Test
    fun `una sostituzione non puo violare le allergie`() {
        val profile = richProfile.copy(avoidAllergens = setOf(Allergen.MILK))
        val planner = planner(profile)
        val plan = plan(profile).plan
        val unsafe = catalog.recipes.values.first { Allergen.MILK in it.allergens && RecipeFilter.suits(it, MealType.LUNCH) }
        assertFailsWith<IllegalArgumentException> { planner.swap(plan, Slot(0, MealType.LUNCH), unsafe.id) }
        assertTrue(planner.swapOptions(plan, Slot(0, MealType.LUNCH)).none { Allergen.MILK in it.recipe.allergens + it.recipe.possibleAllergens })
    }

    @Test
    fun `i pasti bloccati restano, ma non se diventano pericolosi`() {
        val first = plan(richProfile).plan
        val milk = catalog.recipes.values.first { Allergen.MILK in it.allergens && RecipeFilter.allowed(it, richProfile) && RecipeFilter.suits(it, MealType.LUNCH) }
        val kept = first.update(Slot(1, MealType.LUNCH)) { it.copy(recipeId = milk.id, locked = true) }.meals
        val again = (planner(richProfile).generate(today, 9, kept) as PlanResult.Ready).plan
        assertEquals(milk.id, again.meal(Slot(1, MealType.LUNCH))!!.recipeId)
        val safe = (planner(richProfile.copy(avoidAllergens = setOf(Allergen.MILK))).generate(today, 9, kept) as PlanResult.Ready).plan
        assertNotEquals(milk.id, safe.meal(Slot(1, MealType.LUNCH))!!.recipeId)
    }

    @Test
    fun `cambiare il profilo adatta il piano senza rifarlo`() {
        val first = plan(richProfile).plan.update(Slot(0, MealType.DINNER)) { it.copy(servings = 6) }
        val changed = richProfile.copy(avoidAllergens = setOf(Allergen.MILK), people = 3, planDays = 5, mealsPerDay = 2)
        val planner = planner(changed)
        assertTrue(planner.conflicts(first).isNotEmpty())
        val adapted = (planner.adapt(first, richProfile.people) as PlanResult.Ready).plan
        assertEquals(10, adapted.meals.size)
        assertTrue(planner.conflicts(adapted).isEmpty())
        assertTrue(adapted.meals.filter { it.slot != Slot(0, MealType.DINNER) }.all { it.servings == 3 })
        for (meal in first.meals.filter { it.slot.day < 5 && planner.stillValid(it) }) {
            assertEquals(meal.recipeId, adapted.meal(meal.slot)!!.recipeId)
        }
        val kept = first.meals.filter { it.slot == Slot(0, MealType.DINNER) && planner.stillValid(it) }
        assertTrue(kept.all { adapted.meal(it.slot)!!.servings == 6 })
    }

    @Test
    fun `un pasto fuori casa bloccato non genera costi`() {
        val out = PlannedMeal(Slot(0, MealType.LUNCH), null, 2, locked = true)
        val plan = (planner(richProfile).generate(today, 0, listOf(out)) as PlanResult.Ready).plan
        assertNull(plan.meal(out.slot)!!.recipeId)
        assertEquals(14, plan.meals.size)
    }

    @Test
    fun `la dispensa riduce il costo`() {
        val without = plan(richProfile)
        val with = planner(richProfile, Pantry(listOf(PantryItem("olio-evo"), PantryItem("sale")))).cost(without.plan.meals)
        assertTrue(with < without.budget.costCents)
    }

    @Test
    fun `resta veloce anche nel caso piu pesante`() {
        val heavy = Profile(people = 12, weeklyBudgetCents = 3000, mealsPerDay = 3, maxMinutes = 180)
        plan(heavy)
        val elapsed = measureTimeMillis { plan(heavy, seed = 1) }
        assertTrue(elapsed < 5000, "impiegati $elapsed ms")
        println("piano piu pesante: $elapsed ms")
    }

    @Test
    fun `profili fuori scala sono segnalati`() {
        assertTrue(Profile().problems().isEmpty())
        assertEquals(6, Profile(cap = "1", people = 0, weeklyBudgetCents = 1, planDays = 9, mealsPerDay = 0, maxMinutes = 1).problems().size)
    }
}
