package it.groceryplanner.core

import it.groceryplanner.core.TestData.catalog
import it.groceryplanner.core.model.Allergen
import it.groceryplanner.core.model.Catalog
import it.groceryplanner.core.model.Diet
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.Test

class CatalogTest {
    @Test
    fun `il catalogo reale e coerente`() {
        assertTrue(catalog.recipes.size >= 90)
        assertEquals(14, Allergen.entries.size)
    }

    private fun corrupted(change: (it.groceryplanner.core.model.Recipe) -> it.groceryplanner.core.model.Recipe) {
        val data = catalog.data
        val index = data.recipes.indexOfFirst { it.allergens.isNotEmpty() && it.diet > Diet.VEGAN }
        assertFailsWith<IllegalArgumentException> {
            Catalog(data.copy(recipes = data.recipes.mapIndexed { i, recipe -> if (i == index) change(recipe) else recipe }))
        }
    }

    @Test
    fun `rifiuta un catalogo con allergeni, dieta o ingredienti sbagliati`() {
        corrupted { it.copy(allergens = emptySet(), possibleAllergens = emptySet()) }
        corrupted { it.copy(diet = Diet.VEGAN) }
        corrupted { recipe -> recipe.copy(ingredients = recipe.ingredients.map { it.copy(ingredientId = "inesistente") }) }
        corrupted { it.copy(servings = 0) }
    }

    @Test
    fun `una ricetta non verificata non e disponibile`() {
        val data = catalog.data
        val changed = Catalog(data.copy(recipes = data.recipes.map { it.copy(verified = it.id != data.recipes.first().id) }))
        assertEquals(data.recipes.size - 1, changed.recipes.size)
    }

    @Test
    fun `rifiuta versioni sconosciute`() {
        assertFailsWith<IllegalArgumentException> { Catalog(catalog.data.copy(schemaVersion = 2)) }
    }
}
