package it.groceryplanner.core

import it.groceryplanner.core.TestData.catalog
import it.groceryplanner.core.TestData.noPrices
import it.groceryplanner.core.TestData.plan
import it.groceryplanner.core.TestData.planner
import it.groceryplanner.core.TestData.price
import it.groceryplanner.core.TestData.richProfile
import it.groceryplanner.core.TestData.today
import it.groceryplanner.core.model.AppJson
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.MealPlan
import it.groceryplanner.core.model.MealType
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.PantryItem
import it.groceryplanner.core.model.PlannedMeal
import it.groceryplanner.core.model.Slot
import it.groceryplanner.core.price.PriceBook
import it.groceryplanner.core.price.PriceStatus
import it.groceryplanner.core.shopping.CustomItem
import it.groceryplanner.core.shopping.Needs
import it.groceryplanner.core.shopping.ShoppingListBuilder
import it.groceryplanner.core.shopping.ShoppingState
import it.groceryplanner.core.shopping.StoreAdvice
import it.groceryplanner.core.shopping.StoreComparator
import it.groceryplanner.core.store.PostcodeDirectory
import it.groceryplanner.core.store.ProductDirectory
import it.groceryplanner.core.store.StoreDirectory
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.encodeToString
import org.junit.Test

class ShoppingTest {
    private val plan = plan(richProfile).plan

    private fun list(
        state: ShoppingState = ShoppingState(), plan: MealPlan? = this.plan, pantry: Pantry = Pantry(), prices: PriceBook = noPrices,
    ) = ShoppingListBuilder.build(plan, catalog, richProfile, pantry, prices, state)

    private fun planOf(vararg meals: Pair<String, Int>) = MealPlan(
        today, 7, meals.mapIndexed { day, (id, servings) -> PlannedMeal(Slot(day, MealType.DINNER), id, servings) }, 0, "prova",
    )

    @Test
    fun `aggrega le quantita di ricette diverse e le adatta alle persone`() {
        val (first, second) = catalog.recipes.values.filter { r -> r.ingredients.any { it.ingredientId == "carote" && it.amount != null } }.take(2)
        fun amount(id: String) = catalog.recipes.getValue(id).ingredients.filter { it.ingredientId == "carote" }.sumOf { it.amount!! }
        val need = Needs.of(planOf(first.id to 3, second.id to 5).meals, catalog).getValue("carote")
        assertEquals(amount(first.id) * 3 / first.servings + amount(second.id) * 5 / second.servings, need.amount, 1e-9)
        assertEquals(2, need.usedIn.size)
    }

    @Test
    fun `la spesa copre sempre il fabbisogno`() {
        val needs = Needs.of(plan.meals, catalog)
        val list = list()
        assertEquals(needs.keys, list.lines.map { it.id }.toSet())
        for (line in list.lines) {
            assertTrue(line.basket.amount >= needs.getValue(line.id).amount * 0.98, line.id)
            assertTrue(line.cents > 0 && line.leftover >= 0)
        }
        assertEquals(planner(richProfile).cost(plan.meals), list.totalCents)
        assertEquals(0, list.verifiedCents)
    }

    @Test
    fun `la dispensa toglie o riduce le righe`() {
        val line = list().lines.first { (it.needed ?: 0.0) > 100 && it.ingredient.loose }
        assertTrue(list(pantry = Pantry(listOf(PantryItem(line.id)))).let { l -> l.lines.none { it.id == line.id } && l.fromPantry.any { it.id == line.id } })
        val partly = list(pantry = Pantry(listOf(PantryItem(line.id, 60.0)))).lines.single { it.id == line.id }
        assertEquals(line.needed!! - 60, partly.needed!!, 1e-6)
    }

    @Test
    fun `spunta, prezzo pagato e totale nel carrello`() {
        val line = list().lines.first()
        val state = ShoppingListBuilder.check(ShoppingState(), line, paidCents = 199)
        val after = list(state)
        val checked = after.lines.single { it.id == line.id }
        assertTrue(checked.checked && checked.cents == 199L)
        assertEquals(199, after.inCartCents)
        assertEquals(199, after.verifiedCents)
        assertEquals(list().totalCents - line.cents + 199, after.totalCents)
        assertEquals(list(), list(ShoppingListBuilder.uncheck(state, line.id)))
    }

    @Test
    fun `se il piano cambia dopo la spesa chiede solo la differenza`() {
        val recipe = catalog.recipes.values.first { r -> r.ingredients.any { it.ingredientId == "carote" && (it.amount ?: 0.0) >= 100 } }
        val small = planOf(recipe.id to recipe.servings)
        val line = list(plan = small).lines.single { it.id == "carote" }
        val state = ShoppingListBuilder.check(ShoppingState(), line, 100)
        val bigger = list(state, planOf(recipe.id to recipe.servings * 3)).lines.single { it.id == "carote" }
        assertTrue(bigger.needsMore && !bigger.checked)
        assertTrue(bigger.basket.amount + line.basket.amount >= bigger.needed!! * 0.98)
        assertEquals(100 + bigger.basket.cents, bigger.cents)
        val closed = ShoppingListBuilder.check(state, bigger, 50)
        assertEquals(150, closed.paid["carote"])
        val gone = list(state, planOf()).lines.single()
        assertTrue(gone.noLongerNeeded && gone.checked && gone.cents == 100L)
    }

    @Test
    fun `modifiche manuali`() {
        val base = list()
        val line = base.lines.first { !it.ingredient.loose }
        val more = list(ShoppingState(overrides = mapOf(line.id to line.basket.amount * 3))).lines.single { it.id == line.id }
        assertTrue(more.edited && more.basket.amount >= line.basket.amount * 3 * 0.98)
        val removed = list(ShoppingState(removed = setOf(line.id)))
        assertEquals(base.totalCents - line.cents, removed.totalCents)
        assertEquals(listOf(line.id), removed.removed.map { it.id })
        val custom = CustomItem("x", "Detersivo", "1", 350)
        val extra = list(ShoppingState(custom = listOf(custom), customBought = setOf("x")))
        assertEquals(base.totalCents + 350, extra.totalCents)
        assertEquals(350, extra.inCartCents)
    }

    @Test
    fun `una lista senza piano contiene solo le aggiunte manuali`() {
        val list = list(ShoppingState(custom = listOf(CustomItem("a", "Pane"))), plan = null)
        assertTrue(list.lines.isEmpty() && list.count == 1 && list.totalCents == 0L)
    }

    @Test
    fun `segnala i freschi da comprare piu avanti`() {
        for (line in list().lines) {
            val first = line.usedIn.min().day
            val shelf = line.ingredient.shelfDays
            assertEquals(shelf != null && first >= shelf, line.buyCloseTo != null, line.id)
        }
    }

    @Test
    fun `a fine settimana gli avanzi passano in dispensa ma non i freschi`() {
        var state = ShoppingState()
        list().lines.forEach { state = ShoppingListBuilder.check(state, it) }
        val bought = list(state)
        val pantry = ShoppingListBuilder.pantryAfter(plan, catalog, Pantry(), bought)
        assertTrue(pantry.items.isNotEmpty())
        for (item in pantry.items) {
            val ingredient = catalog.ingredient(item.ingredientId)
            assertTrue(ingredient.shelfDays == null || ingredient.shelfDays > 7, item.ingredientId)
            val line = bought.lines.single { it.id == item.ingredientId }
            if (item.amount != null) assertEquals(line.bought!! - line.needed!!, item.amount, 1e-6)
        }
        val used = Needs.of(plan.meals, catalog).values.first { it.amount > 50 }
        val full = Pantry(listOf(PantryItem(used.ingredientId, used.amount + 500)))
        assertEquals(500.0, ShoppingListBuilder.pantryAfter(plan, catalog, full, list(pantry = full)).find(used.ingredientId)!!.amount!!, 1e-6)
    }

    @Test
    fun `lo stato e il piano resistono al salvataggio`() {
        val state = ShoppingListBuilder.check(ShoppingState(chain = ChainId.MD, custom = listOf(CustomItem("x", "Pane"))), list().lines.first(), 120)
        assertEquals(state, AppJson.decodeFromString<ShoppingState>(AppJson.encodeToString(state)))
        assertEquals(plan, AppJson.decodeFromString<MealPlan>(AppJson.encodeToString(plan)))
        assertEquals(richProfile, AppJson.decodeFromString(AppJson.encodeToString(richProfile)))
    }

    // Confronto fra catene

    private fun compare(prices: PriceBook, distances: Map<ChainId, Double> = mapOf(ChainId.LIDL to 2.0)) =
        StoreComparator.compare(list(prices = prices), prices, richProfile, distances)

    private fun prices(count: Int, there: Double) = PriceBook(
        list().lines.filter { (it.needed ?: 0.0) > 0 }.sortedByDescending { it.cents }.take(count).flatMap { line ->
            val amount = line.basket.purchases.first().option.amount
            listOf(price(ChainId.CONAD, line.id, 6.0, amount), price(ChainId.LIDL, line.id, 6.0 * there, amount))
        }, today,
    )

    @Test
    fun `con sole stime non da consigli`() {
        val result = compare(noPrices)
        assertIs<StoreAdvice.InsufficientData>(result.advice)
        assertEquals(1, result.estimates.map { it.totalCents }.distinct().size)
        assertTrue(result.estimates.all { it.verifiedLines == 0 && it.coverage == 0.0 })
        assertEquals(2, assertIs<StoreAdvice.InsufficientData>(compare(prices(2, 0.5)).advice).comparableLines)
    }

    @Test
    fun `prezzi di una sola catena non bastano per un confronto`() {
        val one = PriceBook(list().lines.map { price(ChainId.LIDL, it.id, 0.01, 1000.0) }, today)
        assertIs<StoreAdvice.InsufficientData>(compare(one).advice)
    }

    @Test
    fun `propone un secondo negozio solo se conviene davvero`() {
        val advice = assertIs<StoreAdvice.AddSecondStore>(compare(prices(8, 0.4)).advice)
        assertEquals(ChainId.LIDL, advice.chain)
        assertEquals(advice.lines.sumOf { it.savingCents }, advice.grossCents)
        assertEquals(100, advice.travelCents)
        assertTrue(advice.netCents >= StoreComparator.MIN_NET_SAVING_CENTS && advice.lines.all { it.savingCents > 0 })
        assertIs<StoreAdvice.StayHere>(compare(prices(8, 0.98)).advice)
        assertIs<StoreAdvice.StayHere>(compare(prices(8, 1.5)).advice)
        assertIs<StoreAdvice.StayHere>(compare(prices(8, 0.4), mapOf(ChainId.LIDL to 400.0)).advice)
        assertNull(assertIs<StoreAdvice.AddSecondStore>(compare(prices(8, 0.4), emptyMap()).advice).travelCents)
    }

    @Test
    fun `senza catena preferita lo dice`() {
        val profile = richProfile.copy(preferredChain = null)
        val list = ShoppingListBuilder.build(plan, catalog, profile, Pantry(), noPrices, ShoppingState())
        assertEquals(StoreAdvice.NoPreferredStore, StoreComparator.compare(list, noPrices, profile, emptyMap()).advice)
    }

    @Test
    fun `cambiare catena cambia i prezzi verificati`() {
        val book = prices(5, 0.5)
        val conad = list(prices = book)
        val lidl = list(ShoppingState(chain = ChainId.LIDL), prices = book)
        assertTrue(lidl.totalCents < conad.totalCents)
        assertEquals(5, lidl.lines.count { it.quote.status == PriceStatus.VERIFIED })
    }

    // Dati aperti reali

    @Test
    fun `trova i negozi reali vicino a un CAP`() {
        val stores = StoreDirectory.parse(TestData.file("stores.json"))
        val milan = assertNotNull(PostcodeDirectory.parse(TestData.file("postcodes.json")).find("20121"))
        val near = stores.near(milan.position, radiusKm = 5.0)
        assertTrue(near.size > 20 && near.zipWithNext().all { (a, b) -> a.distanceKm <= b.distanceKm })
        assertTrue(stores.nearest(milan.position).keys.containsAll(ChainId.entries))
        assertEquals("Milano", milan.city)
        assertFalse(stores.stores.isEmpty())
    }

    @Test
    fun `i prodotti sono solo dichiarati`() {
        val products = ProductDirectory.parse(TestData.file("products.json"))
        val butter = products.find(ChainId.COOP, "burro")
        assertTrue(butter.isNotEmpty() && butter.all { it.availability == "declared" })
        assertTrue(products.find(null, "burro").isEmpty())
    }
}
