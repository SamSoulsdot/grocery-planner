package it.groceryplanner.core.price

import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.Ingredient
import it.groceryplanner.core.model.LocalDateSerializer
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.roundToLong
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class PriceOrigin(val label: String) {
    @SerialName("user") USER("Prezzo inserito da te"),
    @SerialName("open_prices") OPEN_PRICES("Open Prices"),
    @SerialName("feed") FEED("Listino autorizzato"),
}

/** Prezzo osservato in una catena. [price] è in euro per la confezione di [amount]. */
@Serializable
data class PriceRecord(
    val chain: ChainId,
    val ingredientId: String,
    val price: Double,
    val amount: Double,
    @Serializable(with = LocalDateSerializer::class) val observedOn: LocalDate,
    val origin: PriceOrigin,
    val sourceName: String,
    val ean: String? = null,
    val productName: String? = null,
    val storeName: String? = null,
    val isPromo: Boolean = false,
    val regularPrice: Double? = null,
    @Serializable(with = LocalDateSerializer::class) val validFrom: LocalDate? = null,
    @Serializable(with = LocalDateSerializer::class) val validTo: LocalDate? = null,
) {
    fun promoState(today: LocalDate): PromoState = when {
        !isPromo -> PromoState.NONE
        validTo == null -> PromoState.UNKNOWN
        validTo < today -> PromoState.EXPIRED
        validFrom != null && validFrom > today -> PromoState.FUTURE
        else -> PromoState.ACTIVE
    }
}

enum class PromoState { NONE, ACTIVE, EXPIRED, FUTURE, UNKNOWN }

enum class PriceStatus { VERIFIED, ESTIMATED }

data class PackOption(val amount: Double, val price: Double, val record: PriceRecord? = null)

/** Prezzi utilizzabili per un ingrediente in una catena. Lo stato vale per tutte le opzioni. */
data class Quote(val status: PriceStatus, val options: List<PackOption>, val referenceId: String?)

data class Purchase(val option: PackOption, val count: Int)

data class Basket(val purchases: List<Purchase>, val amount: Double, val cents: Long) {
    companion object {
        val EMPTY = Basket(emptyList(), 0.0, 0)
    }
}

/**
 * Sceglie i prezzi da usare. Un prezzo verificato recente vince sulla stima; le offerte
 * scadute, future o senza scadenza dichiarata non entrano mai nei calcoli.
 */
class PriceBook(records: List<PriceRecord>, private val today: LocalDate) {
    private val usable: Map<Pair<ChainId, String>, List<PriceRecord>> = records
        .mapNotNull(::effective)
        .filter { it.price > 0 && it.amount > 0 }
        .filter { ChronoUnit.DAYS.between(it.observedOn, today) in 0..MAX_AGE_DAYS }
        .groupBy { it.chain to it.ingredientId }

    /** Il prezzo pieno di un'offerta non utilizzabile resta un'osservazione valida. */
    private fun effective(record: PriceRecord): PriceRecord? = when (record.promoState(today)) {
        PromoState.NONE, PromoState.ACTIVE -> record
        else -> record.regularPrice?.let { record.copy(price = it, isPromo = false, regularPrice = null) }
    }

    fun quote(chain: ChainId?, ingredient: Ingredient): Quote {
        val verified = usable[chain to ingredient.id].orEmpty()
            .sortedWith(compareByDescending<PriceRecord> { it.promoState(today) == PromoState.ACTIVE }.thenByDescending { it.observedOn })
            .distinctBy { it.ean ?: it.amount }
            .map { PackOption(it.amount, it.price, it) }
        if (verified.isNotEmpty()) {
            val options = if (ingredient.loose) listOf(verified.minBy { it.price / it.amount }) else useful(verified)
            return Quote(PriceStatus.VERIFIED, options, null)
        }
        val reference = ingredient.referencePrice
        val sizes = if (ingredient.loose) listOf(LOOSE_PRICE_UNIT) else ingredient.packSizes
        return Quote(PriceStatus.ESTIMATED, sizes.map { PackOption(it, it * reference.perUnit) }, reference.referenceId)
    }

    /** Toglie le confezioni più piccole ma non meno care e tiene le tre più convenienti al chilo. */
    private fun useful(options: List<PackOption>): List<PackOption> = options
        .filter { a -> options.none { b -> b !== a && b.amount >= a.amount && b.price < a.price } }
        .sortedBy { it.price / it.amount }
        .take(MAX_OPTIONS)

    companion object {
        private const val MAX_OPTIONS = 3
        const val MAX_AGE_DAYS = 90L
        private const val LOOSE_PRICE_UNIT = 1000.0
    }
}

/** Calcola che cosa comprare davvero: confezioni intere, o peso arrotondato per lo sfuso. */
object Purchasing {
    private const val LOOSE_STEP = 50.0
    private const val LOOSE_UNSPECIFIED = 100.0
    private const val TOLERANCE = 0.02

    /** [needed] null: la ricetta dice "quanto basta", quindi serve la confezione più piccola. */
    fun basket(ingredient: Ingredient, needed: Double?, quote: Quote): Basket {
        if (needed != null && needed <= 0) return Basket.EMPTY
        return if (ingredient.loose) loose(ingredient, needed, quote.options.single()) else packs(needed, quote.options)
    }

    private fun loose(ingredient: Ingredient, needed: Double?, option: PackOption): Basket {
        val step = ingredient.pieceAmount ?: LOOSE_STEP
        val wanted = needed ?: ingredient.pieceAmount ?: LOOSE_UNSPECIFIED
        val amount = ceil(wanted / step - TOLERANCE).coerceAtLeast(1.0) * step
        return Basket(listOf(Purchase(option, 1)), amount, cents(option.price / option.amount * amount))
    }

    private fun packs(needed: Double?, options: List<PackOption>): Basket {
        if (needed == null) {
            val smallest = options.minWith(compareBy({ it.price }, { it.amount }))
            return Basket(listOf(Purchase(smallest, 1)), smallest.amount, cents(smallest.price))
        }
        // Una carenza sotto il 2% non giustifica una confezione in più.
        val target = needed * (1 - TOLERANCE)
        val sorted = options.sortedWith(compareByDescending<PackOption> { it.amount }.thenBy { it.price })
        var best: Basket? = null
        val counts = IntArray(sorted.size)

        fun close() {
            val purchases = sorted.indices.filter { counts[it] > 0 }.map { Purchase(sorted[it], counts[it]) }
            val candidate = Basket(purchases, purchases.sumOf { it.option.amount * it.count }, purchases.sumOf { cents(it.option.price) * it.count })
            val current = best
            if (current == null || ORDER.compare(candidate, current) < 0) best = candidate
        }

        fun explore(index: Int, remaining: Double) {
            if (remaining <= 0) return close()
            if (index == sorted.lastIndex) {
                counts[index] = ceil(remaining / sorted[index].amount).toInt()
                close()
                counts[index] = 0
                return
            }
            val most = ceil(remaining / sorted[index].amount).toInt()
            for (count in most downTo 0) {
                counts[index] = count
                explore(index + 1, remaining - count * sorted[index].amount)
            }
            counts[index] = 0
        }
        explore(0, target)
        return checkNotNull(best)
    }

    /** Meno spesa, poi meno avanzi, poi meno confezioni. */
    private val ORDER = compareBy<Basket>({ it.cents }, { it.amount }, { basket -> basket.purchases.sumOf { it.count } })

    fun cents(euros: Double): Long = (euros * 100).roundToLong()
}
