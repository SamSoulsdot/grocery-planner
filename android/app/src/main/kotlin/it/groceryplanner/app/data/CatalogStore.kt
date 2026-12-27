package it.groceryplanner.app.data

import android.content.res.AssetManager
import it.groceryplanner.app.BuildConfig
import it.groceryplanner.cloud.CatalogUpdate
import it.groceryplanner.core.model.Catalog
import it.groceryplanner.core.store.PostcodeDirectory
import it.groceryplanner.core.store.ProductDirectory
import it.groceryplanner.core.store.StoreDirectory
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class OpenData(val stores: StoreDirectory, val postcodes: PostcodeDirectory, val products: ProductDirectory)

/** Dati distribuiti con l'app, più l'eventuale catalogo aggiornato scaricato dal server. */
class CatalogStore(
    private val readAsset: (String) -> String,
    private val folder: File,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    appVersion: Int = BuildConfig.VERSION_CODE,
) {
    constructor(assets: AssetManager, folder: File) : this({ name -> assets.open(name).bufferedReader().use { it.readText() } }, folder)

    private val current = MutableStateFlow<Catalog?>(null)
    val catalog: StateFlow<Catalog?> = current.asStateFlow()

    private val lock = Mutex()
    private var openData: OpenData? = null

    // Il catalogo scaricato vale solo per questa versione: dopo un aggiornamento dell'app quello incluso può essere più recente.
    private val downloaded = File(folder, "catalog-$appVersion.json")

    suspend fun load(): Catalog = withContext(dispatcher) {
        lock.withLock {
            current.value ?: (readDownloaded() ?: Catalog.parse(readAsset("catalog.json"))).also { current.value = it }
        }
    }

    /** Negozi, CAP e prodotti servono solo in alcune schermate: si leggono alla prima richiesta. */
    suspend fun openData(): OpenData = withContext(dispatcher) {
        lock.withLock {
            openData ?: OpenData(
                StoreDirectory.parse(readAsset("stores.json")),
                PostcodeDirectory.parse(readAsset("postcodes.json")),
                ProductDirectory.parse(readAsset("products.json")),
            ).also { openData = it }
        }
    }

    /** Il file nuovo sostituisce il vecchio solo se completo e coerente. */
    suspend fun install(update: CatalogUpdate) = withContext(dispatcher) {
        val catalog = Catalog.parse(update.json)
        lock.withLock {
            val temporary = File(folder, "catalog.json.tmp")
            temporary.writeText(update.json)
            if (!temporary.renameTo(downloaded)) throw IOException("Aggiornamento del catalogo non salvato")
            folder.listFiles { file -> OLD.matches(file.name) && file != downloaded }?.forEach { it.delete() }
            current.value = catalog
        }
    }

    private fun readDownloaded(): Catalog? = try {
        if (downloaded.exists()) Catalog.parse(downloaded.readText()) else null
    } catch (_: IllegalArgumentException) {
        downloaded.delete()
        null
    } catch (_: IOException) {
        null
    }

    private companion object {
        val OLD = Regex("catalog-\\d+\\.json")
    }
}
