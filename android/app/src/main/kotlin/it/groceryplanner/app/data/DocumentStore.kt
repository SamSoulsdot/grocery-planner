package it.groceryplanner.app.data

import androidx.room.withTransaction
import it.groceryplanner.cloud.DocumentKind
import it.groceryplanner.cloud.LocalDocument
import it.groceryplanner.cloud.LocalDocuments
import it.groceryplanner.core.UserData
import it.groceryplanner.core.model.AppJson
import it.groceryplanner.core.model.MealPlan
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.shopping.ShoppingState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Documenti dell'utente. Ogni scrittura è atomica e segna il documento come da sincronizzare. */
class DocumentStore(private val database: AppDatabase, private val now: () -> Long = System::currentTimeMillis) : LocalDocuments {
    private val dao = database.documents()

    val pendingCount: Flow<Int> = dao.observeDirtyCount()

    /** Momento dell'ultima modifica da inviare; null se è tutto sincronizzato. */
    val latestEdit: Flow<Long?> = dao.observeLatestEdit()

    fun <T : Any> observe(kind: DocumentKind, serializer: KSerializer<T>): Flow<T?> =
        dao.observe(kind.code).map { it?.payload }.distinctUntilChanged().map { json -> json?.let { read(it, serializer) } }

    suspend fun <T : Any> get(kind: DocumentKind, serializer: KSerializer<T>): T? = dao.get(kind.code)?.let { read(it.payload, serializer) }

    suspend fun <T : Any> update(kind: DocumentKind, serializer: KSerializer<T>, change: (T?) -> T): T = database.withTransaction {
        val old = dao.get(kind.code)
        val value = change(old?.let { read(it.payload, serializer) })
        val payload = AppJson.encodeToString(serializer, value)
        if (payload != old?.payload) {
            dao.put(DocumentRow(kind.code, payload, old?.revision ?: 0, true, maxOf(now(), (old?.updatedAt ?: 0) + 1), old?.base))
        }
        value
    }

    /**
     * Una sola lettura per tutti i documenti: con letture separate, per un istante si vedrebbe un
     * profilo nuovo (per esempio con un'allergia in più) accanto al piano vecchio.
     */
    val user: Flow<UserData> = dao.observeAll()
        .map { rows -> rows.filter { it.kind != DocumentKind.PRICES.code }.associate { it.kind to it.payload } }
        .distinctUntilChanged()
        .map { payloads ->
            fun <T : Any> document(kind: DocumentKind, serializer: KSerializer<T>): T? = payloads[kind.code]?.let { read(it, serializer) }
            UserData(
                document(DocumentKind.PROFILE, Profile.serializer()), document(DocumentKind.PANTRY, Pantry.serializer()) ?: Pantry(),
                document(DocumentKind.PLAN, MealPlan.serializer()), document(DocumentKind.SHOPPING_LIST, ShoppingState.serializer()) ?: ShoppingState(),
            )
        }

    /**
     * Legge, trasforma e salva i dati dell'utente in un'unica transazione: una sincronizzazione
     * contemporanea non può infilarsi in mezzo. Sono riscritti solo i documenti cambiati.
     */
    suspend fun <T> edit(change: (UserData) -> Pair<UserData, T>): T = database.withTransaction {
        val old = UserData(
            get(DocumentKind.PROFILE, Profile.serializer()), get(DocumentKind.PANTRY, Pantry.serializer()) ?: Pantry(),
            get(DocumentKind.PLAN, MealPlan.serializer()), get(DocumentKind.SHOPPING_LIST, ShoppingState.serializer()) ?: ShoppingState(),
        )
        val (new, result) = change(old)
        new.profile?.takeIf { it != old.profile }?.let { value -> update(DocumentKind.PROFILE, Profile.serializer()) { value } }
        if (new.pantry != old.pantry) update(DocumentKind.PANTRY, Pantry.serializer()) { new.pantry }
        new.plan?.takeIf { it != old.plan }?.let { value -> update(DocumentKind.PLAN, MealPlan.serializer()) { value } }
        if (new.shopping != old.shopping) update(DocumentKind.SHOPPING_LIST, ShoppingState.serializer()) { new.shopping }
        result
    }

    /** Un documento danneggiato vale come assente: l'app resta utilizzabile. */
    private fun <T : Any> read(json: String, serializer: KSerializer<T>): T? = try {
        AppJson.decodeFromString(serializer, json)
    } catch (_: IllegalArgumentException) {
        null
    }

    suspend fun clear() = dao.clear()

    /** Scollega i dati dall'account: al prossimo accesso saranno trattati come nuovi. */
    suspend fun detach() = dao.detach()

    override suspend fun all(): List<LocalDocument> = dao.all().mapNotNull { row ->
        val kind = DocumentKind.entries.firstOrNull { it.code == row.kind } ?: return@mapNotNull null
        LocalDocument(kind, parse(row.payload), row.revision, row.dirty, row.updatedAt, row.base?.let(::parse))
    }

    override suspend fun replace(document: LocalDocument, ifUpdatedAt: Long?): Boolean = database.withTransaction {
        if (dao.get(document.kind.code)?.updatedAt != ifUpdatedAt) return@withTransaction false
        dao.put(document.toRow())
        true
    }

    override suspend fun acknowledge(kind: DocumentKind, revision: Int, sent: JsonObject, sentUpdatedAt: Long) = database.withTransaction {
        val current = dao.get(kind.code) ?: return@withTransaction
        dao.put(current.copy(revision = revision, dirty = current.updatedAt != sentUpdatedAt, base = sent.toString()))
    }

    private fun parse(json: String): JsonObject = AppJson.parseToJsonElement(json).jsonObject

    private fun LocalDocument.toRow() = DocumentRow(kind.code, payload.toString(), revision, dirty, updatedAt, base?.toString())
}
