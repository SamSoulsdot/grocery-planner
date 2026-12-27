package it.groceryplanner.cloud

import it.groceryplanner.core.model.AppJson
import it.groceryplanner.core.model.MealPlan
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.price.PriceRecord
import it.groceryplanner.core.shopping.ShoppingState
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

/**
 * Documento sul telefono. [revision] è l'ultima revisione del server su cui si basa (0: mai inviato)
 * e [base] il suo contenuto, necessario per capire chi ha cambiato cosa.
 */
data class LocalDocument(
    val kind: DocumentKind, val payload: JsonObject, val revision: Int, val dirty: Boolean, val updatedAt: Long,
    val base: JsonObject? = null,
)

interface LocalDocuments {
    suspend fun all(): List<LocalDocument>

    /** Sostituisce il documento solo se nel frattempo l'utente non l'ha modificato. */
    suspend fun replace(document: LocalDocument, ifUpdatedAt: Long?): Boolean

    /** Registra revisione e contenuto accettati dal server; resta "da inviare" se è cambiato durante l'invio. */
    suspend fun acknowledge(kind: DocumentKind, revision: Int, sent: JsonObject, sentUpdatedAt: Long)
}

@Serializable
data class UserPrices(val records: List<PriceRecord> = emptyList())

data class SyncReport(val sent: Int = 0, val received: Int = 0, val merged: Int = 0)

/**
 * Sincronizzazione a revisioni. Se telefono e server sono cambiati entrambi, i documenti sono uniti
 * da [DocumentMerge] e il risultato viene inviato: nessuna modifica sparisce in silenzio.
 */
class SyncEngine(private val api: ApiClient, private val local: LocalDocuments) {

    suspend fun sync(): SyncReport {
        val remote = api.documents().associateBy { it.kind }
        val mine = local.all().associateBy { it.kind }
        var report = SyncReport()
        for (kind in DocumentKind.entries) {
            val here = mine[kind]
            val there = remote[kind]
            report = when {
                here == null && there == null -> report
                here == null -> receive(there!!, null, report)
                there == null -> push(here.copy(revision = 0, base = null), report)
                !here.dirty && there.revision != here.revision -> receive(there, here.updatedAt, report)
                !here.dirty -> report
                there.revision == here.revision -> push(here, report)
                else -> merge(here, there, report)
            }
        }
        return report
    }

    private suspend fun receive(remote: RemoteDocument, ifUpdatedAt: Long?, report: SyncReport): SyncReport {
        val stored = local.replace(remote.toLocal(), ifUpdatedAt)
        return if (stored) report.copy(received = report.received + 1) else report
    }

    private suspend fun push(document: LocalDocument, report: SyncReport, retry: Boolean = true): SyncReport =
        when (val result = api.write(document.kind, document.revision, document.payload)) {
            is WriteResult.Saved -> {
                local.acknowledge(document.kind, result.document.revision, document.payload, document.updatedAt)
                report.copy(sent = report.sent + 1)
            }
            is WriteResult.Conflict -> when {
                !retry -> throw CloudException.Unavailable(409)
                result.current == null -> push(document.copy(revision = 0, base = null), report, retry = false)
                else -> merge(document, result.current, report, retry = false)
            }
        }

    private suspend fun merge(here: LocalDocument, there: RemoteDocument, report: SyncReport, retry: Boolean = true): SyncReport {
        val payload = DocumentMerge.merge(here.kind, here.base, here.payload, there.payload, here.updatedAt >= there.updatedMillis())
        val merged = LocalDocument(here.kind, payload, there.revision, dirty = true, updatedAt = here.updatedAt, base = there.payload)
        // Se l'utente sta modificando proprio ora, si riprova alla prossima sincronizzazione.
        if (!local.replace(merged, here.updatedAt)) return report
        return push(merged, report, retry).let { it.copy(merged = it.merged + 1) }
    }

    private fun RemoteDocument.toLocal() = LocalDocument(kind, payload, revision, dirty = false, updatedAt = updatedMillis(), base = payload)

    private fun RemoteDocument.updatedMillis(): Long = try {
        OffsetDateTime.parse(updatedAt).toInstant().toEpochMilli()
    } catch (_: DateTimeParseException) {
        Instant.EPOCH.toEpochMilli()
    }
}

/**
 * Fusione a tre vie: per ogni campo vale la modifica di chi lo ha cambiato rispetto all'ultima
 * versione comune. Solo se entrambi hanno cambiato lo stesso campo vince la versione più recente.
 */
object DocumentMerge {
    fun merge(kind: DocumentKind, base: JsonObject?, local: JsonObject, remote: JsonObject, localIsNewer: Boolean): JsonObject {
        // Due piani generati separatamente non si mescolano: resta intero il più recente.
        if (kind == DocumentKind.PLAN && listOf("startDate", "days", "seed").any { local[it] != remote[it] }) {
            return (if (localIsNewer) local else remote).takeIf { readable(kind, it) } ?: local
        }
        val merged = Merger(key(kind), localIsNewer).objects(base ?: JsonObject(emptyMap()), local, remote)
        // Un documento remoto illeggibile non deve cancellare quello buono sul telefono.
        return if (readable(kind, merged)) merged else local
    }

    /** Campo che identifica gli elementi negli elenchi di oggetti. */
    private fun key(kind: DocumentKind): String? = when (kind) {
        DocumentKind.PANTRY -> "ingredientId"
        DocumentKind.SHOPPING_LIST -> "id"
        DocumentKind.PLAN -> "slot"
        DocumentKind.PROFILE, DocumentKind.PRICES -> null
    }

    fun readable(kind: DocumentKind, value: JsonObject): Boolean = try {
        when (kind) {
            DocumentKind.PROFILE -> AppJson.decodeFromJsonElement<Profile>(value).problems().isEmpty()
            DocumentKind.PANTRY -> decodes<Pantry>(value)
            DocumentKind.PLAN -> AppJson.decodeFromJsonElement<MealPlan>(value).days > 0
            DocumentKind.SHOPPING_LIST -> decodes<ShoppingState>(value)
            DocumentKind.PRICES -> decodes<UserPrices>(value)
        }
    } catch (_: IllegalArgumentException) {
        false
    } catch (_: DateTimeParseException) {
        false
    }

    private inline fun <reified T : Any> decodes(value: JsonObject): Boolean {
        AppJson.decodeFromJsonElement<T>(value)
        return true
    }

    private class Merger(private val key: String?, private val localIsNewer: Boolean) {
        fun objects(base: JsonObject, local: JsonObject, remote: JsonObject) = JsonObject(
            (local.keys + remote.keys).mapNotNull { name -> any(base[name], local[name], remote[name])?.let { name to it } }.toMap(),
        )

        private fun any(base: JsonElement?, local: JsonElement?, remote: JsonElement?): JsonElement? = when {
            local == remote || remote == base -> local
            local == base -> remote
            local is JsonObject && remote is JsonObject -> objects(base as? JsonObject ?: JsonObject(emptyMap()), local, remote)
            local is JsonArray && remote is JsonArray -> arrays(base as? JsonArray ?: JsonArray(emptyList()), local, remote)
            else -> if (localIsNewer) local else remote
        }

        private fun arrays(base: JsonArray, local: JsonArray, remote: JsonArray): JsonArray {
            val (b, l, r) = listOf(base, local, remote).map { list -> list.associateBy(::identity) }
            return JsonArray((l.keys + r.keys).mapNotNull { any(b[it], l[it], r[it]) })
        }

        private fun identity(element: JsonElement): JsonElement = key?.let { (element as? JsonObject)?.get(it) } ?: element
    }
}
