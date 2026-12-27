package it.groceryplanner.core

import it.groceryplanner.core.TestData.catalog
import it.groceryplanner.core.TestData.richProfile
import it.groceryplanner.core.TestData.today
import it.groceryplanner.core.model.Allergen
import it.groceryplanner.core.model.Diet
import it.groceryplanner.core.model.NutritionGoal
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.PantryItem
import it.groceryplanner.core.search.Query
import it.groceryplanner.core.search.search
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class SearchTest {
    private val space = Workspace(catalog, Workspace(catalog, UserData(richProfile), emptyList(), today).newPlan(today).user, emptyList(), today)

    @Test
    fun `le parole diventano filtri`() {
        val query = Query("Ricette veloci con ceci, senza cipolla")
        assertEquals(Query.QUICK_MINUTES, query.maxMinutes)
        assertEquals(listOf("cipolla"), query.without)
        assertEquals(1, query.words.size)
        assertEquals(Diet.VEGAN, Query("cena vegana").diet)
        assertEquals(20, Query("zuppa 20 minuti").maxMinutes)
        assertEquals(setOf(NutritionGoal.PROTEIN, NutritionGoal.FIBER), Query("piatto proteico ricco di fibre").goals)
        assertTrue(Query("  ").isEmpty && !Query("veloce").isEmpty)
    }

    @Test
    fun `i risultati rispettano la domanda`() {
        val recipes = space.search("pollo veloce senza latte").recipes.map { it.recipe }
        assertTrue(recipes.isNotEmpty())
        for (recipe in recipes) {
            assertTrue(recipe.prudentMinutes <= Query.QUICK_MINUTES, recipe.id)
            assertFalse(Allergen.MILK in recipe.allergens + recipe.possibleAllergens, recipe.id)
            assertTrue(recipe.ingredients.any { "pollo" in catalog.ingredient(it.ingredientId).name.lowercase() } || "pollo" in recipe.title.lowercase(), recipe.id)
        }
    }

    @Test
    fun `accenti, plurali e maiuscole non contano`() {
        val single = space.search("pomodoro").recipes.map { it.recipe.id }.toSet()
        assertTrue(single.isNotEmpty())
        assertEquals(single, space.search("POMODORI").recipes.map { it.recipe.id }.toSet())
        assertTrue(space.search("rosti").recipes.any { it.recipe.id == "roesti" })
    }

    @Test
    fun `spiega perche una ricetta compare`() {
        val match = space.search("ceci").recipes.first { "ceci" !in it.recipe.title.lowercase() }
        assertTrue(match.because.single().startsWith("Ceci"))
        assertTrue(space.search("risotto").recipes.first().because.isEmpty())
    }

    @Test
    fun `le ricette non adatte vengono dopo e sono segnalate`() {
        val vegetarian = Workspace(catalog, UserData(richProfile.copy(avoidAllergens = setOf(Allergen.GLUTEN))), emptyList(), today)
        val matches = vegetarian.search("pasta").recipes
        assertTrue(matches.any { !it.allowed })
        assertEquals(matches.sortedBy { !it.allowed }.map { it.recipe.id }, matches.map { it.recipe.id })
        assertTrue(matches.filter { it.allowed }.none { Allergen.GLUTEN in it.recipe.allergens })
    }

    @Test
    fun `cerca anche in piano, lista e dispensa`() {
        val meal = space.plan!!.meals.first { it.recipeId != null }
        val title = catalog.recipes.getValue(meal.recipeId!!).title
        assertTrue(space.search(title).meals.any { it.first.slot == meal.slot })
        val line = space.list.lines.first()
        assertTrue(space.search(line.ingredient.name).lines.any { it.id == line.id })
        val stocked = Workspace(catalog, UserData(richProfile, Pantry().with(PantryItem("olio-evo"))), emptyList(), today)
        assertEquals(listOf("olio-evo"), stocked.search("olio").pantry.map { it.id })
        assertTrue(space.search("zzzz").isEmpty)
    }
}
