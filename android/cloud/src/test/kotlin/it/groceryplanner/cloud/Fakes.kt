package it.groceryplanner.cloud

import it.groceryplanner.core.model.AppJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest

class MemorySession(var session: Session? = null) : SessionStore {
    override suspend fun read() = session
    override suspend fun write(session: Session?) {
        this.session = session
    }
}

class MemoryDocuments(vararg start: LocalDocument) : LocalDocuments {
    val items = start.associateBy { it.kind }.toMutableMap()

    override suspend fun all() = items.values.toList()

    override suspend fun replace(document: LocalDocument, ifUpdatedAt: Long?): Boolean {
        if (items[document.kind]?.updatedAt != ifUpdatedAt) return false
        items[document.kind] = document
        return true
    }

    override suspend fun acknowledge(kind: DocumentKind, revision: Int, sent: JsonObject, sentUpdatedAt: Long) {
        val current = items.getValue(kind)
        items[kind] = current.copy(revision = revision, dirty = current.updatedAt != sentUpdatedAt, base = sent)
    }
}

inline fun <reified T> json(value: T): JsonObject = AppJson.encodeToJsonElement(value).jsonObject

fun local(kind: DocumentKind, payload: JsonObject, revision: Int = 0, dirty: Boolean = true, updatedAt: Long = 1_000) =
    LocalDocument(kind, payload, revision, dirty, updatedAt)

/** Supabase simulato, con le stesse regole di revisione della funzione save_document. */
class FakeServer : Dispatcher() {
    val documents = mutableMapOf<DocumentKind, RemoteDocument>()
    val requests = mutableListOf<String>()
    var validToken = "buono"
    var refreshStatus = 200
    var status: Int? = null

    /** Eseguito una volta, subito prima di una scrittura: simula un altro dispositivo. */
    var beforeWrite: (() -> Unit)? = null

    fun put(kind: DocumentKind, payload: JsonObject, revision: Int, updatedAt: String = "2026-12-28T10:00:00Z") {
        documents[kind] = RemoteDocument(kind, revision, updatedAt, payload)
    }

    private fun answer(code: Int, body: String = "") = MockResponse.Builder().code(code).body(body).build()

    override fun dispatch(request: RecordedRequest): MockResponse {
        val path = request.url.encodedPath
        requests += "${request.method} $path"
        status?.let { return answer(it) }
        if (path == "/auth/v1/token") {
            if (refreshStatus != 200) return answer(refreshStatus, """{"error_code":"refresh_token_not_found"}""")
            validToken = "nuovo"
            return answer(200, """{"access_token":"nuovo","refresh_token":"r2","expires_in":3600,"user":{"id":"u1","email":"prova@example.test"}}""")
        }
        if (request.headers["Authorization"] != "Bearer $validToken" || request.headers["apikey"] == null) return answer(401, "{}")
        if (path == "/rest/v1/user_documents") return answer(200, AppJson.encodeToJsonElement(documents.values.toList()).toString())
        if (path != "/rest/v1/rpc/save_document") return answer(404, "{}")
        beforeWrite?.let {
            beforeWrite = null
            it()
        }
        val body = AppJson.parseToJsonElement(request.body!!.utf8()).jsonObject
        val kind = AppJson.decodeFromJsonElement<DocumentKind>(body.getValue("p_kind"))
        val base = body.getValue("p_base_revision").toString().toInt()
        val saved = (documents[kind]?.revision ?: 0) == base
        if (saved) put(kind, body.getValue("p_payload").jsonObject, base + 1)
        return answer(200, """{"saved":$saved,"document":${documents[kind]?.let { AppJson.encodeToJsonElement(it) }}}""")
    }
}
