package it.groceryplanner.core

import it.groceryplanner.core.TestData.catalog
import it.groceryplanner.core.TestData.price
import it.groceryplanner.core.TestData.richProfile
import it.groceryplanner.core.TestData.today
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.price.PriceRecord
import it.groceryplanner.core.price.PriceStatus
import it.groceryplanner.core.shopping.StoreAdvice
import it.groceryplanner.core.shopping.StoreComparator
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/** Più supermercati insieme. I prezzi sono dati di prova. */
class StoresTest {
    private val chosen = richProfile.toggleChain(ChainId.LIDL).toggleChain(ChainId.ESSELUNGA)
    private fun space(user: UserData, records: List<PriceRecord> = emptyList()) = Workspace(catalog, user, records, today)
    private val user = space(UserData(chosen)).newPlan(today).user
    private val ids = space(user).list.lines.filter { it.ingredient.loose || it.ingredient.packSizes.isNotEmpty() }.take(6).map { it.id }

    private fun prices(vararg chains: Pair<ChainId, Double>) = chains.flatMap { (chain, factor) ->
        ids.map { id -> catalog.ingredient(id).let { price(chain, id, it.referencePrice.perUnit * 1000 * factor, 1000.0) } }
    }

    @Test
    fun `scegliere e togliere supermercati`() {
        assertEquals(listOf(ChainId.CONAD, ChainId.ESSELUNGA, ChainId.LIDL), chosen.chains.sortedBy { it != ChainId.CONAD })
        assertEquals(ChainId.CONAD, chosen.preferredChain)
        val moved = chosen.withMainChain(ChainId.LIDL)
        assertEquals(ChainId.LIDL, moved.preferredChain)
        assertEquals(chosen.chains.toSet(), moved.chains.toSet())
        val without = chosen.toggleChain(ChainId.CONAD)
        assertTrue(without.preferredChain != null && ChainId.CONAD !in without.chains)
        assertEquals(chosen, chosen.toggleChain(ChainId.COOP).toggleChain(ChainId.COOP))
        assertNull(richProfile.toggleChain(ChainId.CONAD).preferredChain)
    }

    @Test
    fun `cambiare supermercati non tocca il piano`() {
        val change = space(user).withProfile(chosen.toggleChain(ChainId.COOP))
        assertEquals(user.plan, change.user.plan)
    }

    @Test
    fun `un prodotto comprato altrove usa i prezzi di quel supermercato`() {
        val records = prices(ChainId.CONAD to 1.0, ChainId.LIDL to 0.5)
        val before = space(user, records)
        val after = space(before.buyAt(listOf(ids[0]), ChainId.LIDL), records)
        val line = after.list.lines.first { it.id == ids[0] }
        assertEquals(ChainId.LIDL, line.chain)
        assertEquals(PriceStatus.VERIFIED, line.quote.status)
        assertTrue(after.spendCents < before.spendCents)
        assertEquals(listOf(ChainId.CONAD, ChainId.LIDL), after.list.stores.map { it.first })
        assertEquals(after.list.lines.size, after.list.stores.sumOf { it.second.size })
        assertEquals(before.list.lines.map { it.id to it.chain }, space(after.buyAt(listOf(ids[0]), null), records).list.lines.map { it.id to it.chain })
        assertEquals(ChainId.LIDL, after.observedPrice(line, 200)?.chain)
    }

    @Test
    fun `spuntare un prodotto conserva dove e stato comprato`() {
        val split = space(space(user).buyAt(listOf(ids[0]), ChainId.LIDL))
        val done = space(split.check(ids[0]))
        assertEquals(ChainId.LIDL, done.list.lines.first { it.id == ids[0] }.chain)
    }

    @Test
    fun `cambiare negozio principale non lascia destinazioni inutili`() {
        val split = space(user).buyAt(ids.take(2), ChainId.LIDL)
        assertTrue(space(space(split).chooseChain(ChainId.LIDL)).user.shopping.places.isEmpty())
    }

    @Test
    fun `il confronto guarda solo i supermercati scelti`() {
        val distances = ChainId.entries.associateWith { 1.0 }
        val records = prices(ChainId.CONAD to 3.0, ChainId.LIDL to 1.5, ChainId.EUROSPIN to 0.1)
        fun advice(user: UserData) = space(user, records).let { StoreComparator.compare(it.list, it.prices, it.profile, distances).advice }
        assertEquals(ChainId.LIDL, assertIs<StoreAdvice.AddSecondStore>(advice(user)).chain)
        val alone = space(user).withProfile(richProfile).user
        assertEquals(ChainId.EUROSPIN, assertIs<StoreAdvice.AddSecondStore>(advice(alone)).chain)
    }

    @Test
    fun `dopo aver diviso la spesa il consiglio non si ripete`() {
        val records = prices(ChainId.CONAD to 3.0, ChainId.LIDL to 1.0)
        val distances = mapOf(ChainId.LIDL to 1.0)
        val before = space(user, records)
        val advice = assertIs<StoreAdvice.AddSecondStore>(StoreComparator.compare(before.list, before.prices, before.profile, distances).advice)
        val after = space(before.buyAt(advice.lines.map { it.ingredient.id }, advice.chain), records)
        assertEquals(before.spendCents - advice.grossCents, after.spendCents)
        assertNotEquals<Any>(advice, StoreComparator.compare(after.list, after.prices, after.profile, distances).advice)
    }
}
