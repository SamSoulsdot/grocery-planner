package it.groceryplanner.core.store

import it.groceryplanner.core.model.AppJson
import it.groceryplanner.core.model.ChainId
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive

data class GeoPoint(val lat: Double, val lon: Double) {
    /** Distanza in linea d'aria. */
    fun distanceKm(other: GeoPoint): Double {
        val rad = PI / 180
        val h = sin((other.lat - lat) * rad / 2).pow(2) + cos(lat * rad) * cos(other.lat * rad) * sin((other.lon - lon) * rad / 2).pow(2)
        return 2 * 6371.0 * asin(sqrt(h))
    }
}

data class Store(
    val id: String, val chain: ChainId, val name: String, val address: String, val city: String,
    val postcode: String, val position: GeoPoint,
)

data class NearbyStore(val store: Store, val distanceKm: Double)

data class Postcode(val cap: String, val city: String, val position: GeoPoint)

@Serializable
private data class Table(val source: String, val release: String, val columns: List<String>, val rows: List<JsonArray>)

class StoreDirectory(val stores: List<Store>, val source: String, val release: String) {
    fun near(point: GeoPoint, chain: ChainId? = null, radiusKm: Double = 15.0): List<NearbyStore> = stores
        .filter { chain == null || it.chain == chain }
        .map { NearbyStore(it, point.distanceKm(it.position)) }
        .filter { it.distanceKm <= radiusKm }
        .sortedWith(compareBy({ it.distanceKm }, { it.store.id }))

    fun nearest(point: GeoPoint): Map<ChainId, NearbyStore> =
        near(point, radiusKm = 40.0).groupBy { it.store.chain }.mapValues { it.value.first() }

    companion object {
        private val COLUMNS = listOf("id", "chain", "name", "address", "city", "postcode", "lat", "lon")

        fun parse(json: String): StoreDirectory {
            val table = AppJson.decodeFromString<Table>(json)
            require(table.columns == COLUMNS) { "Formato dei punti vendita non riconosciuto" }
            return StoreDirectory(
                table.rows.mapNotNull { row ->
                    val text = { i: Int -> row[i].jsonPrimitive.content }
                    ChainId.fromCode(text(1))?.let { chain ->
                        Store(text(0), chain, text(2), text(3), text(4), text(5), GeoPoint(row[6].jsonPrimitive.double, row[7].jsonPrimitive.double))
                    }
                },
                table.source, table.release,
            )
        }
    }
}

class PostcodeDirectory(private val entries: Map<String, Postcode>) {
    fun find(cap: String?): Postcode? = entries[cap]

    companion object {
        fun parse(json: String): PostcodeDirectory {
            val table = AppJson.decodeFromString<Table>(json)
            require(table.columns == listOf("cap", "lat", "lon", "city")) { "Formato dei CAP non riconosciuto" }
            return PostcodeDirectory(
                table.rows.associate { row ->
                    val cap = row[0].jsonPrimitive.content
                    cap to Postcode(cap, row[3].jsonPrimitive.content, GeoPoint(row[1].jsonPrimitive.double, row[2].jsonPrimitive.double))
                },
            )
        }
    }
}

/** Prodotto che la fonte associa a una catena. Non prova che sia a scaffale. */
@Serializable
data class CatalogProduct(
    val ean: String,
    val name: String,
    val brand: String,
    val amount: Double,
    val unit: String,
    @SerialName("ingredient_id") val ingredientId: String,
    val chains: List<String>,
    val availability: String,
    @SerialName("updated_at") val updatedAt: String,
)

@Serializable
private data class ProductFile(val source: String, val license: String, val attribution: String, val products: List<CatalogProduct>)

class ProductDirectory(products: List<CatalogProduct>) {
    private val index = products.flatMap { p -> p.chains.map { (it to p.ingredientId) to p } }.groupBy({ it.first }, { it.second })

    fun find(chain: ChainId?, ingredientId: String): List<CatalogProduct> = index[chain?.code to ingredientId].orEmpty()

    companion object {
        fun parse(json: String) = ProductDirectory(AppJson.decodeFromString<ProductFile>(json).products)
    }
}
