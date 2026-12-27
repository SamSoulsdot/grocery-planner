package it.groceryplanner.core.shopping

import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.Ingredient
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.price.PriceBook
import it.groceryplanner.core.price.PriceStatus
import it.groceryplanner.core.price.Purchasing
import kotlin.math.roundToLong

/** Costo della stessa lista in una catena. Con sole stime il totale è uguale ovunque: non è un confronto. */
data class ChainEstimate(val chain: ChainId, val totalCents: Long, val verifiedLines: Int, val lines: Int, val distanceKm: Double?) {
    val coverage: Double get() = if (lines == 0) 0.0 else verifiedLines.toDouble() / lines
}

data class SavingLine(val ingredient: Ingredient, val hereCents: Long, val thereCents: Long) {
    val savingCents: Long get() = hereCents - thereCents
}

sealed interface StoreAdvice {
    data object NoPreferredStore : StoreAdvice

    /** Pochi prodotti hanno un prezzo osservato in due catene: nessun consiglio onesto è possibile. */
    data class InsufficientData(val comparableLines: Int, val requiredLines: Int) : StoreAdvice

    data class StayHere(val chain: ChainId, val bestAlternative: ChainId?, val bestNetCents: Long) : StoreAdvice

    data class AddSecondStore(
        val chain: ChainId, val lines: List<SavingLine>, val grossCents: Long,
        /** null se manca la distanza. */
        val travelCents: Long?, val distanceKm: Double?,
    ) : StoreAdvice {
        val netCents: Long get() = grossCents - (travelCents ?: 0)
    }
}

data class StoreComparison(val estimates: List<ChainEstimate>, val advice: StoreAdvice)

object StoreComparator {
    const val MIN_COMPARABLE_LINES = 3
    const val MIN_NET_SAVING_CENTS = 500L
    const val MIN_NET_SAVING_SHARE = 0.05

    fun compare(list: ShoppingList, prices: PriceBook, profile: Profile, distances: Map<ChainId, Double>): StoreComparison {
        // Quello che l'utente ha già destinato a un altro negozio non entra nel confronto.
        val open = list.lines.filter { !it.checked && it.chain == list.chain }
        val costs = ChainId.entries.associateWith { chain ->
            open.associate { line ->
                val quote = prices.quote(chain, line.ingredient)
                val amount = line.basket.amount.takeIf { line.edited } ?: line.needed?.minus(line.bought ?: 0.0)
                line.id to (quote.status to Purchasing.basket(line.ingredient, amount, quote).cents)
            }
        }
        val estimates = costs.map { (chain, values) ->
            ChainEstimate(chain, values.values.sumOf { it.second }, values.values.count { it.first == PriceStatus.VERIFIED }, open.size, distances[chain])
        }
        return StoreComparison(estimates, advice(list, open, costs, profile, distances))
    }

    private fun advice(
        list: ShoppingList, open: List<ShoppingLine>, costs: Map<ChainId, Map<String, Pair<PriceStatus, Long>>>,
        profile: Profile, distances: Map<ChainId, Double>,
    ): StoreAdvice {
        val home = list.chain ?: return StoreAdvice.NoPreferredStore
        val here = costs.getValue(home)
        var comparable = 0
        // Se l'utente ha scelto altri supermercati si confrontano quelli, altrimenti tutti.
        val rivals = (profile.chains - home).ifEmpty { ChainId.entries - home }
        val options = rivals.mapNotNull { other ->
            val there = costs.getValue(other)
            val shared = open.filter { here.getValue(it.id).first == PriceStatus.VERIFIED && there.getValue(it.id).first == PriceStatus.VERIFIED }
            comparable = maxOf(comparable, shared.size)
            if (shared.size < MIN_COMPARABLE_LINES) return@mapNotNull null
            val cheaper = shared.map { SavingLine(it.ingredient, here.getValue(it.id).second, there.getValue(it.id).second) }
                .filter { it.savingCents > 0 }.sortedByDescending { it.savingCents }
            // Il viaggio in più è andata e ritorno, in linea d'aria: una stima per difetto dichiarata come tale.
            val travel = distances[other]?.let { (it * 2 * profile.travelCentsPerKm).roundToLong() }
            StoreAdvice.AddSecondStore(other, cheaper, cheaper.sumOf { it.savingCents }, travel, distances[other])
        }
        if (options.isEmpty()) return StoreAdvice.InsufficientData(comparable, MIN_COMPARABLE_LINES)
        val best = options.maxWith(compareBy<StoreAdvice.AddSecondStore> { it.netCents }.thenByDescending { it.chain })
        val threshold = maxOf(MIN_NET_SAVING_CENTS, (list.totalCents * MIN_NET_SAVING_SHARE).roundToLong())
        return if (best.netCents >= threshold) best else StoreAdvice.StayHere(home, best.chain.takeIf { best.grossCents > 0 }, best.netCents)
    }
}
