package it.groceryplanner.cloud

import it.groceryplanner.core.model.Catalog
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.LocalDateSerializer
import it.groceryplanner.core.price.PriceOrigin
import it.groceryplanner.core.price.PriceRecord
import java.time.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
enum class DocumentKind(val code: String) {
    @SerialName("profile") PROFILE("profile"),
    @SerialName("pantry") PANTRY("pantry"),
    @SerialName("plan") PLAN("plan"),
    @SerialName("shopping_list") SHOPPING_LIST("shopping_list"),
    @SerialName("prices") PRICES("prices"),
}

@Serializable
data class RemoteDocument(val kind: DocumentKind, val revision: Int, val updatedAt: String, val payload: JsonObject)

sealed interface WriteResult {
    data class Saved(val document: RemoteDocument) : WriteResult
    data class Conflict(val current: RemoteDocument?) : WriteResult
}

data class CatalogUpdate(val json: String, val version: String)

@Serializable
data class SourceStatus(val source: String, val lastSuccess: String? = null, val lastAttempt: String? = null, val lastError: String? = null)

@Serializable
data class ChainStatus(
    val id: String, val name: String, val verifiedPrices: Int, val capabilities: Map<String, String>,
    val notes: List<String>, val sources: List<SourceStatus>,
)

/** Client dell'API v1 di Grocery Planner. */
class ApiClient(private val config: CloudConfig, private val http: OkHttpClient, private val auth: AuthClient) {

    /** null se la versione installata è già quella attuale. Un catalogo incoerente viene rifiutato. */
    suspend fun catalog(currentVersion: String?): CatalogUpdate? {
        val request = Request.Builder().url(url(config.apiUrl, "/v1/catalog").build())
            .apply { currentVersion?.let { header("If-None-Match", "\"$it\"") } }.build()
        val answer = http.send(request)
        if (answer.code == 304) return null
        check(answer)
        val catalog = try {
            Catalog.parse(answer.body)
        } catch (error: IllegalArgumentException) { // comprende gli errori di serializzazione
            throw CloudException.Unreadable(error)
        }
        return CatalogUpdate(answer.body, catalog.data.version)
    }

    suspend fun prices(): List<PriceRecord> {
        val request = Request.Builder().url(url(config.apiUrl, "/v1/prices").addQueryParameter("limit", "2000").build()).build()
        return check(http.send(request)).decode<List<RemotePrice>>().mapNotNull { it.toRecord() }
    }

    suspend fun chains(): List<ChainStatus> =
        check(http.send(Request.Builder().url(url(config.apiUrl, "/v1/chains").build()).build())).decode()

    suspend fun documents(): List<RemoteDocument> = check(authorised("/v1/me/documents") { get() }).decode()

    suspend fun write(kind: DocumentKind, baseRevision: Int, payload: JsonObject): WriteResult {
        val body = jsonBody(buildJsonObject {
            put("baseRevision", baseRevision)
            put("payload", payload)
        })
        val answer = authorised("/v1/me/documents/${kind.code}") { put(body) }
        if (answer.code == 409) return WriteResult.Conflict(answer.decode<ConflictBody>().current)
        return WriteResult.Saved(check(answer).decode())
    }

    suspend fun exportData(): String = check(authorised("/v1/me/export") { get() }).body

    suspend fun deleteAccount() {
        check(authorised("/v1/me") { delete() })
    }

    private suspend fun authorised(path: String, method: Request.Builder.() -> Request.Builder): Answer {
        val target = url(config.apiUrl, path).build()
        suspend fun attempt(token: String) = http.send(Request.Builder().url(target).header("Authorization", "Bearer $token").method().build())
        val token = auth.accessToken()
        val answer = attempt(token)
        if (answer.code != 401) return answer
        return attempt(auth.accessToken(forceRefresh = true, rejected = token))
    }

    private fun check(answer: Answer): Answer = when {
        answer.ok -> answer
        answer.code == 401 -> throw CloudException.SignedOut()
        answer.code >= 500 || answer.code == 429 -> throw CloudException.Unavailable(answer.code)
        else -> throw CloudException.Rejected("Richiesta non accettata dal server (${answer.code})")
    }

    @Serializable
    private data class ConflictBody(val current: RemoteDocument? = null)

    @Serializable
    private data class RemotePrice(
        val chainId: String, val storeRef: String? = null, val ean: String? = null, val ingredientId: String? = null,
        val price: Double, val amount: Double,
        @Serializable(with = LocalDateSerializer::class) val observedOn: LocalDate,
        val isPromo: Boolean, val regularPrice: Double? = null,
        @Serializable(with = LocalDateSerializer::class) val validFrom: LocalDate? = null,
        @Serializable(with = LocalDateSerializer::class) val validTo: LocalDate? = null,
        val status: String, val source: String,
    ) {
        fun toRecord(): PriceRecord? {
            if (status != "verified") return null
            return PriceRecord(
                chain = ChainId.fromCode(chainId) ?: return null, ingredientId = ingredientId ?: return null, price = price, amount = amount,
                observedOn = observedOn, origin = if (source == OPEN_PRICES) PriceOrigin.OPEN_PRICES else PriceOrigin.FEED, sourceName = source,
                ean = ean, storeName = storeRef, isPromo = isPromo, regularPrice = regularPrice, validFrom = validFrom, validTo = validTo,
            )
        }
    }

    private companion object {
        const val OPEN_PRICES = "Open Prices"
    }
}
