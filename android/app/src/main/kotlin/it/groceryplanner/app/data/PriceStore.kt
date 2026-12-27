package it.groceryplanner.app.data

import it.groceryplanner.cloud.DocumentKind
import it.groceryplanner.cloud.UserPrices
import it.groceryplanner.core.model.AppJson
import it.groceryplanner.core.price.PriceRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** Prezzi verificati: quelli del server e quelli inseriti dall'utente. */
class PriceStore(private val dao: PriceDao, private val documents: DocumentStore) {
    private val remote: Flow<List<PriceRecord>> = dao.observe().map { rows ->
        rows.mapNotNull { row ->
            try {
                AppJson.decodeFromString(PriceRecord.serializer(), row.payload)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }

    val user: Flow<List<PriceRecord>> = documents.observe(DocumentKind.PRICES, UserPrices.serializer()).map { it?.records.orEmpty() }

    val all: Flow<List<PriceRecord>> = combine(remote, user) { a, b -> a + b }

    suspend fun replaceRemote(records: List<PriceRecord>) =
        dao.replaceAll(records.map { RemotePriceRow(payload = AppJson.encodeToString(PriceRecord.serializer(), it)) })

    suspend fun add(record: PriceRecord) {
        documents.update(DocumentKind.PRICES, UserPrices.serializer()) { old ->
            val kept = old?.records.orEmpty().filterNot {
                it.chain == record.chain && it.ingredientId == record.ingredientId && it.amount == record.amount && it.observedOn == record.observedOn
            }
            UserPrices((kept + record).takeLast(MAX_USER_PRICES))
        }
    }

    suspend fun remove(record: PriceRecord) {
        documents.update(DocumentKind.PRICES, UserPrices.serializer()) { UserPrices(it?.records.orEmpty() - record) }
    }

    private companion object {
        const val MAX_USER_PRICES = 1000
    }
}
