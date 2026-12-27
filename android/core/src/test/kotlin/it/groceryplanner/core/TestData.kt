package it.groceryplanner.core

import it.groceryplanner.core.model.Catalog
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.plan.PlanResult
import it.groceryplanner.core.plan.Planner
import it.groceryplanner.core.price.PriceBook
import it.groceryplanner.core.price.PriceOrigin
import it.groceryplanner.core.price.PriceRecord
import java.io.File
import java.time.LocalDate

/** Catalogo reale; i prezzi verificati creati qui sono dati di prova. */
object TestData {
    val today: LocalDate = LocalDate.of(2026, 12, 28)
    fun file(name: String) = File(System.getProperty("grocery.data"), name).readText()
    val catalog: Catalog by lazy { Catalog.parse(file("catalog.json")) }
    val noPrices = PriceBook(emptyList(), today)
    val richProfile = Profile(cap = "20121", preferredChain = ChainId.CONAD, weeklyBudgetCents = 30_000)

    fun planner(profile: Profile, pantry: Pantry = Pantry(), prices: PriceBook = noPrices) = Planner(catalog, profile, pantry, prices)

    fun plan(profile: Profile, pantry: Pantry = Pantry(), seed: Int = 0) =
        (planner(profile, pantry).generate(today, seed) as PlanResult.Ready)

    fun price(
        chain: ChainId, ingredient: String, price: Double, amount: Double, observed: LocalDate = today.minusDays(3),
        promo: Boolean = false, regular: Double? = null, from: LocalDate? = null, to: LocalDate? = null, ean: String? = null,
    ) = PriceRecord(chain, ingredient, price, amount, observed, PriceOrigin.FEED, "Dato di prova", ean, isPromo = promo, regularPrice = regular, validFrom = from, validTo = to)
}
