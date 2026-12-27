package it.groceryplanner.core

import it.groceryplanner.core.TestData.catalog
import it.groceryplanner.core.TestData.price
import it.groceryplanner.core.TestData.today
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.MeasureUnit
import it.groceryplanner.core.price.PackOption
import it.groceryplanner.core.price.PriceBook
import it.groceryplanner.core.price.PriceStatus
import it.groceryplanner.core.price.PromoState
import it.groceryplanner.core.price.Purchasing
import it.groceryplanner.core.price.Quote
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class PriceTest {
    private val butter = catalog.ingredient("burro")
    private val carrots = catalog.ingredient("carote")

    private fun quote(vararg packs: Pair<Double, Double>) = Quote(PriceStatus.ESTIMATED, packs.map { PackOption(it.first, it.second) }, null)

    @Test
    fun `senza osservazioni il prezzo e una stima dichiarata`() {
        val quote = PriceBook(emptyList(), today).quote(ChainId.LIDL, butter)
        assertEquals(PriceStatus.ESTIMATED, quote.status)
        assertTrue(quote.referenceId in catalog.references)
        assertEquals(butter.packSizes, quote.options.map { it.amount })
    }

    @Test
    fun `un prezzo verificato vale solo nella sua catena`() {
        val book = PriceBook(listOf(price(ChainId.LIDL, "burro", 1.99, 250.0)), today)
        assertEquals(PriceStatus.VERIFIED, book.quote(ChainId.LIDL, butter).status)
        assertEquals(PriceStatus.ESTIMATED, book.quote(ChainId.CONAD, butter).status)
        assertEquals(PriceStatus.ESTIMATED, book.quote(null, butter).status)
    }

    @Test
    fun `offerte scadute, future o senza scadenza non entrano nei calcoli`() {
        fun quote(from: Int?, to: Int?, regular: Double?) = PriceBook(
            listOf(price(ChainId.LIDL, "burro", 1.0, 250.0, promo = true, regular = regular, from = from?.let { today.plusDays(it.toLong()) }, to = to?.let { today.plusDays(it.toLong()) })), today,
        ).quote(ChainId.LIDL, butter)
        assertEquals(1.0, quote(-3, 0, 2.5).options.single().price)
        for ((from, to) in listOf(-9 to -1, 2 to 9, null to null)) {
            assertEquals(2.5, quote(from, to, 2.5).options.single().price, "$from $to")
            assertEquals(PriceStatus.ESTIMATED, quote(from, to, null).status)
        }
    }

    @Test
    fun `gli stati delle offerte`() {
        val base = price(ChainId.LIDL, "burro", 1.0, 250.0, promo = true)
        assertEquals(PromoState.UNKNOWN, base.promoState(today))
        assertEquals(PromoState.ACTIVE, base.copy(validTo = today).promoState(today))
        assertEquals(PromoState.EXPIRED, base.copy(validTo = today.minusDays(1)).promoState(today))
        assertEquals(PromoState.FUTURE, base.copy(validFrom = today.plusDays(1), validTo = today.plusDays(5)).promoState(today))
        assertEquals(PromoState.NONE, base.copy(isPromo = false).promoState(today))
    }

    @Test
    fun `prezzi troppo vecchi o futuri sono ignorati`() {
        for (observed in listOf(today.minusDays(91), today.plusDays(1))) {
            val book = PriceBook(listOf(price(ChainId.LIDL, "burro", 1.0, 250.0, observed)), today)
            assertEquals(PriceStatus.ESTIMATED, book.quote(ChainId.LIDL, butter).status)
        }
    }

    @Test
    fun `vale l'osservazione piu recente dello stesso prodotto`() {
        val book = PriceBook(
            listOf(price(ChainId.LIDL, "burro", 3.0, 250.0, today.minusDays(20), ean = "1"), price(ChainId.LIDL, "burro", 2.0, 250.0, today.minusDays(2), ean = "1")), today,
        )
        assertEquals(listOf(2.0), book.quote(ChainId.LIDL, butter).options.map { it.price })
    }

    @Test
    fun `sceglie le confezioni piu economiche`() {
        val prices = quote(500.0 to 4.0, 250.0 to 2.5)
        assertEquals(250.0, Purchasing.basket(butter, 200.0, prices).amount)
        assertEquals(500.0, Purchasing.basket(butter, 260.0, prices).amount)
        assertEquals(750.0 to 650L, Purchasing.basket(butter, 700.0, prices).let { it.amount to it.cents })
        assertEquals(250L, Purchasing.basket(butter, null, prices).cents)
        assertEquals(0L, Purchasing.basket(butter, 0.0, prices).cents)
    }

    @Test
    fun `una carenza minima non fa comprare una confezione in piu`() {
        assertEquals(1, Purchasing.basket(butter, 254.0, quote(250.0 to 2.5)).purchases.single().count)
        assertEquals(2, Purchasing.basket(butter, 260.0, quote(250.0 to 2.5)).purchases.single().count)
    }

    @Test
    fun `la scelta delle confezioni coincide con la ricerca esaustiva`() {
        val random = Random(7)
        repeat(300) {
            val sizes = List(random.nextInt(1, 4)) { random.nextInt(1, 12) * 50.0 }.distinct()
            val options = sizes.map { it to random.nextInt(50, 900) / 100.0 }
            val needed = random.nextInt(1, 60) * 25.0
            val basket = Purchasing.basket(butter, needed, quote(*options.toTypedArray()))
            assertTrue(basket.amount >= needed * 0.98)
            var best = Long.MAX_VALUE
            fun all(index: Int, amount: Double, cents: Long) {
                if (amount >= needed * 0.98) best = minOf(best, cents)
                if (index == options.size) return
                for (count in 0..32) all(index + 1, amount + count * options[index].first, cents + count * Purchasing.cents(options[index].second))
            }
            all(0, 0.0, 0)
            assertEquals(best, basket.cents, "$options $needed")
        }
    }

    @Test
    fun `lo sfuso si compra a pezzi interi`() {
        val piece = carrots.pieceAmount!!
        val basket = Purchasing.basket(carrots, piece * 1.4, PriceBook(emptyList(), today).quote(null, carrots))
        assertEquals(piece * 2, basket.amount)
        assertEquals(Purchasing.cents(carrots.referencePrice.perUnit * piece * 2), basket.cents)
    }

    @Test
    fun `formati leggibili`() {
        assertEquals("€\u00A01.234,50", Format.euro(123_450))
        assertEquals("−€\u00A00,80", Format.euro(-80))
        assertEquals("+€\u00A01,20", Format.euroDelta(120))
        assertEquals("1,25 kg", Format.amount(1250.0, MeasureUnit.GRAM))
        assertEquals("2,5 g", Format.amount(2.5, MeasureUnit.GRAM))
        assertEquals("150 ml", Format.amount(150.0, MeasureUnit.MILLILITRE))
        assertEquals("3 pz", Format.amount(3.0, MeasureUnit.PIECE))
        assertEquals("€\u00A08,00/kg", Format.unitPrice(0.008, MeasureUnit.GRAM))
        assertEquals("1 h 30 min", Format.minutes(90))
        assertTrue("circa 2" in Format.amount(carrots.pieceAmount!! * 2, carrots))
    }
}
