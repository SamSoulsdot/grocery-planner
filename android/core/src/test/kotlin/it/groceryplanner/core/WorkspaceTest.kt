package it.groceryplanner.core

import it.groceryplanner.core.TestData.catalog
import it.groceryplanner.core.TestData.richProfile
import it.groceryplanner.core.TestData.today
import it.groceryplanner.core.model.Allergen
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.CuisineFamily
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.MealType
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.PantryItem
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.model.Slot
import it.groceryplanner.core.model.family
import it.groceryplanner.core.plan.BudgetAlternative
import it.groceryplanner.core.price.PriceRecord
import it.groceryplanner.core.price.PriceStatus
import it.groceryplanner.core.shopping.CustomItem
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class WorkspaceTest {
    private fun space(user: UserData, records: List<PriceRecord> = emptyList()) = Workspace(catalog, user, records, today)
    private fun planned(profile: Profile = richProfile): Workspace = space(space(UserData(profile)).newPlan(today).user)
    private val dinner = Slot(0, MealType.DINNER)

    @Test
    fun `sostituire un pasto aggiorna lista, spesa e budget residuo`() {
        val before = planned()
        val option = before.planner.swapOptions(before.plan!!, dinner).maxBy { it.costCents }
        val after = space(before.swap(dinner, option.recipe.id))
        assertEquals(option.costCents, after.spendCents)
        assertTrue(before.spendCents == before.planner.cost(before.plan!!.meals))
        assertEquals(after.profile.weeklyBudgetCents - after.spendCents, after.remainingCents)
        assertNotEquals(before.list.lines.map { it.id to it.needed }, after.list.lines.map { it.id to it.needed })
    }

    @Test
    fun `nella stessa settimana restano pasti bloccati, cucinati e spesa gia fatta`() {
        val first = planned()
        val locked = Slot(1, MealType.DINNER)
        val bought = first.list.lines.first().id
        var user = first.toggleLock(locked)
        user = space(user).toggleDone(dinner)
        user = space(user).check(bought)
        val next = space(user).newPlan(today).user
        assertEquals(first.plan!!.meal(locked)!!.recipeId, next.plan!!.meal(locked)!!.recipeId)
        assertEquals(user.plan!!.meal(dinner), next.plan.meal(dinner))
        assertNotEquals(first.plan!!.meals.map { it.recipeId }, next.plan.meals.map { it.recipeId })
        assertTrue(bought in next.shopping.bought)
    }

    @Test
    fun `una settimana nuova svuota la lista e puo salvare gli avanzi`() {
        var space = planned()
        for (line in space.list.lines) space = space(space.check(line.id))
        space = space(space.saveCustom(CustomItem("a", "Detersivo")))
        space = space(space.saveCustom(CustomItem("b", "Sapone")))
        space = space(space.toggleCustom("b"))
        val monday = today.plusDays(7)
        val plain = space.newPlan(monday).user
        assertEquals(Pantry(), plain.pantry)
        assertTrue(plain.shopping.bought.isEmpty())
        assertEquals(listOf("a"), plain.shopping.custom.map { it.id })
        val saved = space.newPlan(monday, keepLeftovers = true).user
        assertTrue(saved.pantry.items.isNotEmpty())
        assertTrue(space(saved).spendCents < space(plain).spendCents)
        assertEquals(monday, saved.plan!!.startDate)
    }

    @Test
    fun `una nuova allergia toglie subito i piatti a rischio`() {
        val before = planned()
        val changed = richProfile.copy(avoidAllergens = setOf(Allergen.GLUTEN, Allergen.MILK))
        val change = before.withProfile(changed)
        val after = space(change.user)
        assertTrue(change.replacedMeals > 0)
        assertTrue(after.conflicts.isEmpty())
        assertTrue(after.list.lines.none { line -> changed.avoidAllergens.any { it in line.ingredient.allergens + line.ingredient.possibleAllergens } })
    }

    @Test
    fun `senza ricette compatibili il pasto resta vuoto, mai pericoloso`() {
        val before = planned()
        val impossible = richProfile.copy(avoidAllergens = Allergen.entries.toSet(), maxMinutes = 10)
        val change = before.withProfile(impossible)
        assertNotNull(change.noRecipes)
        assertEquals(impossible, change.user.profile)
        assertTrue(space(change.user).conflicts.isEmpty())
    }

    @Test
    fun `cambiare solo il budget non tocca il piano`() {
        val before = planned()
        assertEquals(before.plan, before.withProfile(richProfile.copy(weeklyBudgetCents = 1000)).user.plan)
    }

    @Test
    fun `ogni alternativa mantiene il costo promesso`() {
        val tight = planned(richProfile.copy(weeklyBudgetCents = 2500, people = 4))
        val check = tight.budgetCheck()!!
        assertFalse(check.fits)
        assertTrue(check.alternatives.size >= 3)
        for (alternative in check.alternatives) {
            val after = space(tight.apply(alternative))
            val cost = after.planner.cost(after.plan!!.meals)
            if (alternative is BudgetAlternative.RaiseBudget) assertTrue(cost <= alternative.costCents && after.budgetCheck()!!.fits)
            else assertEquals(alternative.costCents, cost, "$alternative")
            assertEquals(after.profile.planDays, after.plan!!.days)
        }
    }

    @Test
    fun `saltare e ripristinare un pasto`() {
        val before = planned()
        // Le confezioni si comprano intere: un piatto fatto di prodotti che servono anche ad altri può non togliere nulla dal conto.
        val meals = before.plan!!.meals.map { it.slot }
        val spends = meals.map { space(before.skip(it)).spendCents }
        assertTrue(spends.all { it <= before.spendCents } && spends.count { it < before.spendCents } > meals.size / 2)
        val skipped = space(before.skip(dinner))
        assertNull(skipped.plan!!.meal(dinner)!!.recipeId)
        assertNotNull(space(skipped.restore(dinner)!!).plan!!.meal(dinner)!!.recipeId)
    }

    @Test
    fun `prossimo pasto secondo l'ora`() {
        val space = planned()
        assertEquals(Slot(0, MealType.LUNCH), space.nextMeal(LocalTime.of(9, 0))!!.slot)
        assertEquals(dinner, space.nextMeal(LocalTime.of(16, 0))!!.slot)
        assertEquals(Slot(1, MealType.LUNCH), space(space.toggleDone(dinner)).nextMeal(LocalTime.of(16, 0))!!.slot)
        assertNull(space(UserData(richProfile)).nextMeal(LocalTime.NOON))
    }

    @Test
    fun `modifiche alla lista`() {
        var space = planned()
        val line = space.list.lines.first { !it.ingredient.loose && it.needed != null }
        space = space(space.quantity(line.id, line.basket.amount * 3))
        assertTrue(space.list.lines.first { it.id == line.id }.basket.amount >= line.basket.amount * 3 * 0.98)
        space = space(space.remove(line.id))
        assertTrue(space.list.removed.any { it.id == line.id })
        space = space(space.restoreLine(line.id))
        assertEquals(line.basket, space.list.lines.first { it.id == line.id }.basket)
        space = space(space.haveAtHome(line.id))
        assertTrue(space.list.lines.none { it.id == line.id })
        assertEquals(ChainId.LIDL, space(space.chooseChain(ChainId.LIDL)).profile.preferredChain)
    }

    @Test
    fun `il prezzo pagato diventa un prezzo verificato`() {
        val space = planned()
        val line = space.list.lines.first { !it.ingredient.loose && it.basket.purchases.size == 1 }
        val record = space.observedPrice(line, 100L * line.basket.purchases.single().count)!!
        val after = space(space.user, listOf(record))
        val again = after.list.lines.first { it.id == line.id }
        assertEquals(PriceStatus.VERIFIED, again.quote.status)
        assertEquals(1.0, again.quote.options.single().price)
    }

    @Test
    fun `la dispensa senza quantita copre il fabbisogno`() {
        val space = planned()
        val line = space.list.lines.first()
        val after = space(space.user.copy(pantry = Pantry(listOf(PantryItem(line.id)))))
        assertTrue(after.list.fromPantry.any { it.id == line.id })
    }

    @Test
    fun `numeri scritti all'italiana`() {
        val cases = mapOf("1,5" to 1.5, "1.5" to 1.5, "1.200" to 1200.0, "1.200,50" to 1200.5, " € 70 " to 70.0, "0,99" to 0.99)
        for ((text, value) in cases) assertEquals(value, Format.parseNumber(text), text)
        for (text in listOf("", "-3", "abc", "1e9", "1,2,3", "NaN")) assertNull(Format.parseNumber(text), text)
        assertEquals(1999, Format.parseEuro("19,99"))
    }

    @Test
    fun `cambiando cucina il piano resta com'è oppure si rinnova, a scelta`() {
        val before = planned()
        val locked = before.plan!!.meals.first { catalog.recipes.getValue(it.recipeId!!).family != CuisineFamily.ITALIAN }
        val space = space(before.toggleLock(locked.slot))
        val italian = richProfile.copy(cuisines = setOf(CuisineFamily.ITALIAN))
        assertTrue(space.tastesDiffer(italian))
        assertFalse(space.tastesDiffer(richProfile.copy(weeklyBudgetCents = 9_000)))

        assertEquals(space.plan, space.withProfile(italian).user.plan)

        val change = space.withProfile(italian, refresh = true)
        val renewed = space(change.user)
        assertEquals(italian, renewed.profile)
        assertEquals(locked.recipeId, renewed.plan!!.meal(locked.slot)!!.recipeId)
        assertTrue(change.replacedMeals > 7, "${change.replacedMeals} pasti cambiati")
        assertTrue(renewed.otherCuisines < space(space.withProfile(italian).user).otherCuisines)
        assertEquals(1, renewed.otherCuisines)
    }
}
