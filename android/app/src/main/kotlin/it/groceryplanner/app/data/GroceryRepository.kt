package it.groceryplanner.app.data

import it.groceryplanner.core.UserData
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.price.PriceRecord
import java.time.LocalDate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.shareIn

/** Unico punto da cui le schermate leggono e modificano i dati. */
class GroceryRepository(
    private val catalogs: CatalogStore,
    private val documents: DocumentStore,
    private val prices: PriceStore,
    scope: CoroutineScope,
    private val clock: () -> LocalDate = LocalDate::now,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val today = MutableStateFlow(clock())

    val workspace: SharedFlow<Workspace> =
        combine(catalogs.catalog.filterNotNull(), documents.user, prices.all, today) { catalog, user, records, date ->
            // La lista si calcola qui, fuori dal thread dell'interfaccia.
            Workspace(catalog, user, records, date).also { it.list }
        }.flowOn(dispatcher).shareIn(scope, SharingStarted.WhileSubscribed(5_000, 0), 1)

    /** Da chiamare quando l'app torna in primo piano: la data può essere cambiata. */
    fun refreshDate() {
        today.value = clock()
    }

    /** Applica [change] ai dati più recenti e salva il risultato. */
    suspend fun <T> change(change: (Workspace) -> Pair<UserData, T>): T {
        val catalog = catalogs.load()
        val records = prices.all.first()
        return documents.edit { user -> change(Workspace(catalog, user, records, today.value)) }
    }

    suspend fun edit(change: (Workspace) -> UserData) = change { change(it) to Unit }

    suspend fun addPrice(record: PriceRecord) = prices.add(record)

    suspend fun removePrice(record: PriceRecord) = prices.remove(record)
}
