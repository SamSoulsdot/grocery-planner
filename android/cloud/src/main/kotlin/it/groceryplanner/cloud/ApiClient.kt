package it.groceryplanner.cloud

import it.groceryplanner.core.model.AppJson
import it.groceryplanner.core.model.Catalog
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.LocalDateSerializer
import it.groceryplanner.core.price.PriceOrigin
import it.groceryplanner.core.price.PriceRecord
import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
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

/**
 * Client delle API di Supabase (PostgREST). Tabelle, permessi e funzioni sono in supabase/migrations:
 * ogni utente legge e scrive soltanto i propri documenti, qualunque richiesta arrivi al server.
 */
class ApiClient(private val config: CloudConfig, private val http: OkHttpClient, private val auth: AuthClient) {

    /** null se la versione installata è già quella attuale. Un catalogo incoerente viene rifiutato. */
    suspend fun catalog(currentVersion: String?): CatalogUpdate? {
        val target = table("catalog_versions").addQueryParameter("select", "payload").addQueryParameter("active", "is.true")
        currentVersion?.let { target.addQueryParameter("version", "neq.$it") }
        val json = check(http.send(request(target).build())).decode<List<CatalogRow>>().firstOrNull()?.payload?.toString() ?: return null
        val catalog = try {
            Catalog.parse(json)
        } catch (error: IllegalArgumentException) { // comprende gli errori di serializzazione
            throw CloudException.Unreadable(error)
        }
        return CatalogUpdate(json, catalog.data.version)
    }

    suspend fun prices(): List<PriceRecord> {
        val rows = mutableListOf<RemotePrice>()
        do {
            val target = table("current_prices").addQueryParameter("order", "id")
                .addQueryParameter("limit", "$PAGE").addQueryParameter("offset", "${rows.size}")
            val page = check(http.send(request(target).build())).decode<List<RemotePrice>>()
            rows += page
        } while (page.size == PAGE)
        return rows.mapNotNull { it.toRecord() }
    }

    suspend fun documents(): List<RemoteDocument> {
        val target = table("user_documents").addQueryParameter("select", "kind,revision,updatedAt:updated_at,payload").addQueryParameter("order", "kind")
        return check(authorised(target) { get() }).decode()
    }

    suspend fun write(kind: DocumentKind, baseRevision: Int, payload: JsonObject): WriteResult {
        val body = jsonBody(buildJsonObject {
            put("p_kind", kind.code)
            put("p_base_revision", baseRevision)
            put("p_payload", payload)
        })
        val answer = authorised(table("rpc/save_document")) { post(body) }
        // Un accesso ancora valido per un account appena eliminato da un altro telefono.
        if (answer.code == 409) throw CloudException.SignedOut()
        val result = check(answer).decode<SaveResult>()
        return if (result.saved && result.document != null) WriteResult.Saved(result.document) else WriteResult.Conflict(result.document)
    }

    /** Copia completa dei dati personali conservati online. */
    suspend fun exportData(): String = buildJsonObject {
        put("exportedAt", Instant.now().toString())
        put("documents", AppJson.encodeToJsonElement(documents()))
    }.toString()

    suspend fun deleteAccount() {
        check(authorised(table("rpc/delete_own_account")) { post(jsonBody(buildJsonObject { })) })
    }

    private fun table(name: String): HttpUrl.Builder {
        if (!config.enabled) throw CloudException.NotConfigured()
        return url(config.url, "/rest/v1/$name")
    }

    private fun request(target: HttpUrl.Builder) = Request.Builder().url(target.build()).header("apikey", config.publishableKey)

    private suspend fun authorised(target: HttpUrl.Builder, method: Request.Builder.() -> Request.Builder): Answer {
        suspend fun attempt(token: String) = http.send(request(target).header("Authorization", "Bearer $token").method().build())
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
    private data class CatalogRow(val payload: JsonObject)

    @Serializable
    private data class SaveResult(val saved: Boolean, val document: RemoteDocument? = null)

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

        /** Numero massimo di righe che Supabase restituisce in una risposta. */
        const val PAGE = 1000
    }
}
