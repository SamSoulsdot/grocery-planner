package it.groceryplanner.core

import it.groceryplanner.core.TestData.catalog
import it.groceryplanner.core.TestData.plan
import it.groceryplanner.core.TestData.planner
import it.groceryplanner.core.TestData.richProfile
import it.groceryplanner.core.TestData.today
import it.groceryplanner.core.model.Allergen
import it.groceryplanner.core.model.Catalog
import it.groceryplanner.core.model.CuisineFamily
import it.groceryplanner.core.model.MealType
import it.groceryplanner.core.model.Nutrition
import it.groceryplanner.core.model.NutritionGoal
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.model.Recipe
import it.groceryplanner.core.model.RecipeKind
import it.groceryplanner.core.model.family
import it.groceryplanner.core.plan.PlanResult
import it.groceryplanner.core.plan.Planner
import it.groceryplanner.core.plan.RecipeFilter
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/** Cucine, obiettivi nutrizionali e varietà fra una settimana e l'altra. */
class TasteTest {
    private fun mains(result: PlanResult.Ready, from: Catalog = catalog): List<Recipe> =
        result.plan.meals.filter { it.slot.type != MealType.BREAKFAST }.map { from.recipes.getValue(it.recipeId!!) }

    @Test
    fun `ogni cucina del catalogo appartiene a una famiglia`() {
        val known = CuisineFamily.entries.flatMap { it.cuisines }
        assertEquals(known.size, known.toSet().size, "una cucina è in due famiglie")
        assertEquals(emptySet(), catalog.recipes.values.map { it.cuisine }.toSet() - known.toSet())
        assertEquals(CuisineFamily.INTERNATIONAL, CuisineFamily.of("mai vista"))
    }

    @Test
    fun `con una cucina scelta il piano resta li finche ci sono piatti diversi`() {
        for (family in CuisineFamily.entries) {
            val profile = richProfile.copy(cuisines = setOf(family), maxMinutes = 90)
            val available = RecipeFilter.candidates(catalog, profile, MealType.DINNER).count { it.family == family }
            val mains = mains(plan(profile))
            val inside = mains.count { it.family == family }
            assertTrue(inside >= minOf(available, mains.size) - 1, "$family: $inside su ${mains.size}, disponibili $available")
            assertEquals(mains.size, mains.distinct().size, "$family ripete un piatto")
        }
    }

    @Test
    fun `piu cucine insieme compaiono tutte`() {
        val chosen = setOf(CuisineFamily.ITALIAN, CuisineFamily.ASIAN, CuisineFamily.INDIAN)
        val families = mains(plan(richProfile.copy(cuisines = chosen))).map { it.family }
        assertEquals(chosen, families.toSet())
    }

    @Test
    fun `le cucine non allentano mai le allergie`() {
        val profile = richProfile.copy(cuisines = setOf(CuisineFamily.ASIAN), goals = setOf(NutritionGoal.PROTEIN), avoidAllergens = setOf(Allergen.SOY, Allergen.FISH))
        for (seed in 0..3) mains(plan(profile, seed = seed)).forEach { recipe ->
            assertTrue(recipe.allergens.none { it in profile.avoidAllergens }, recipe.id)
            assertTrue(recipe.possibleAllergens.none { it in profile.avoidAllergens }, recipe.id)
        }
    }

    @Test
    fun `con un budget sufficiente nessun piatto torna nella stessa settimana`() {
        for (seed in 0..5) mains(plan(richProfile, seed = seed)).let { assertEquals(it.size, it.distinct().size, "seme $seed") }
    }

    @Test
    fun `le settimane dopo propongono piatti nuovi`() {
        val profile = richProfile.copy(maxMinutes = 90)
        var recent = emptyList<String>()
        val seen = mutableSetOf<String>()
        repeat(3) { week ->
            val result = planner(profile).generate(today.plusDays(week * 7L), week, recent = recent) as PlanResult.Ready
            val ids = mains(result).map { it.id }
            assertTrue(ids.count { it in seen } <= 1, "settimana $week ripete ${ids.filter { it in seen }}")
            seen += ids
            recent = result.plan.remembered()
        }
        assertTrue(seen.size >= 40, "solo ${seen.size} piatti diversi in tre settimane")
    }

    // ---- Obiettivi nutrizionali: i valori qui sotto sono dati di prova ------------------------

    private val lean = Nutrition.ZERO.copy(kcal = 500.0, protein = 45.0, carbs = 40.0, fat = 15.0, saturated = 3.0, fiber = 4.0, iron = 6.0)
    private val legumes = Nutrition.ZERO.copy(kcal = 450.0, protein = 20.0, carbs = 60.0, fat = 10.0, saturated = 1.0, fiber = 18.0, vitaminC = 60.0, folate = 150.0)
    private val rich = Nutrition.ZERO.copy(kcal = 900.0, protein = 18.0, carbs = 70.0, fat = 60.0, saturated = 35.0, fiber = 2.0, calcium = 600.0)

    @Test
    fun `ogni obiettivo premia il piatto giusto`() {
        assertTrue(NutritionGoal.PROTEIN.score(lean) > NutritionGoal.PROTEIN.score(legumes))
        assertTrue(NutritionGoal.FIBER.score(legumes) > NutritionGoal.FIBER.score(lean))
        assertTrue(NutritionGoal.VITAMINS.score(legumes) > NutritionGoal.VITAMINS.score(rich))
        assertTrue(NutritionGoal.CALCIUM.score(rich) > NutritionGoal.CALCIUM.score(lean))
        assertTrue(NutritionGoal.IRON.score(lean) > NutritionGoal.IRON.score(rich))
        assertTrue(NutritionGoal.LESS_SATURATED.score(legumes) > NutritionGoal.LESS_SATURATED.score(rich))
        assertTrue(NutritionGoal.BALANCED.score(legumes) > NutritionGoal.BALANCED.score(rich))
        for (goal in NutritionGoal.entries) for (dish in listOf(lean, legumes, rich, Nutrition.ZERO)) assertTrue(goal.score(dish) in 0.0..1.0)
    }

    @Test
    fun `senza valori affidabili non c'e punteggio`() {
        assertNull(NutritionGoal.score(setOf(NutritionGoal.PROTEIN), null))
        assertNull(NutritionGoal.score(emptySet(), lean))
    }

    @Test
    fun `l'obiettivo sposta il piano`() {
        // Metà del catalogo, a caso ma sempre la stessa, riceve valori di prova proteici.
        val tagged = Catalog(catalog.data.copy(recipes = catalog.data.recipes.map { it.copy(nutrition = if (it.id.length % 2 == 0) lean else rich) }))
        fun share(profile: Profile): Int {
            val result = Planner(tagged, profile, Pantry(), TestData.noPrices).generate(today) as PlanResult.Ready
            return mains(result, tagged).count { it.nutrition == lean }
        }
        assertTrue(share(richProfile.copy(goals = setOf(NutritionGoal.PROTEIN))) > share(richProfile))
        assertTrue(share(richProfile.copy(goals = setOf(NutritionGoal.PROTEIN))) >= 12)
    }

    @Test
    fun `il ricettario ha piatti principali per ogni tipo di pasto`() {
        val kinds = catalog.recipes.values.groupingBy { it.kind }.eachCount()
        assertTrue(kinds.getValue(RecipeKind.BREAKFAST) >= 15 && kinds.values.sum() >= 139, "$kinds")
    }

    @Test
    fun `ogni obiettivo si vede nei piatti veri del catalogo`() {
        fun average(goals: Set<NutritionGoal>, goal: NutritionGoal): Double =
            (0..2).flatMap { seed -> mains(plan(richProfile.copy(goals = goals), seed = seed)) }.mapNotNull { it.nutrition?.let(goal::score) }.average()
        for (goal in NutritionGoal.entries) {
            val without = average(emptySet(), goal)
            val with = average(setOf(goal), goal)
            assertTrue(with > without + 0.05, "$goal: $without senza, $with con")
        }
    }

    @Test
    fun `quattro settimane di fila non ripetono quasi nulla`() {
        var space = Workspace(catalog, UserData(richProfile), emptyList(), today)
        val seen = List(4) { week ->
            val start = today.plusDays(7L * week)
            space = Workspace(catalog, space.newPlan(start).user, emptyList(), start)
            space.plan!!.meals.filter { it.slot.type != MealType.BREAKFAST }.map { it.recipeId!! }
        }.flatten()
        assertTrue(seen.distinct().size >= seen.size * 0.85, "${seen.distinct().size} piatti diversi su ${seen.size}")
    }

    @Test
    fun `pasta o riso non tornano a pranzo e a cena dello stesso giorno`() {
        val known = catalog.ingredients.keys
        assertEquals(emptySet(), (Planner.BASES.keys + Planner.MEATLESS.keys) - known, "ingredienti che il catalogo non ha")
        fun base(recipe: Recipe) = recipe.ingredients.mapNotNull { row -> Planner.BASES[row.ingredientId]?.let { it to (row.amount ?: 0.0) } }.maxByOrNull { it.second }?.first
        val profiles = listOf(richProfile, richProfile.copy(cuisines = setOf(CuisineFamily.ITALIAN)), Profile(cuisines = setOf(CuisineFamily.ITALIAN, CuisineFamily.MEDITERRANEAN))) +
            NutritionGoal.entries.map { Profile(weeklyBudgetCents = 9_000, cuisines = setOf(CuisineFamily.ITALIAN, CuisineFamily.MEDITERRANEAN), goals = setOf(it)) }
        for (profile in profiles) for (seed in 0..3) {
            val days = plan(profile, seed = seed).plan.meals.filter { it.slot.type != MealType.BREAKFAST }.groupBy { it.slot.day }.values
            val twice = days.count { day -> day.mapNotNull { base(catalog.recipes.getValue(it.recipeId!!)) }.let { it.size > it.toSet().size } }
            assertTrue(twice == 0, "seme $seed: $twice giorni con la stessa base, budget ${profile.weeklyBudgetCents}")
        }
    }
}
