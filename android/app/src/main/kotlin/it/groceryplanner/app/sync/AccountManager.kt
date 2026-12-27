package it.groceryplanner.app.sync

import it.groceryplanner.app.data.CatalogStore
import it.groceryplanner.app.data.DocumentStore
import it.groceryplanner.app.data.Preferences
import it.groceryplanner.app.data.PriceStore
import it.groceryplanner.app.data.SecureSessionStore
import it.groceryplanner.cloud.ApiClient
import it.groceryplanner.cloud.AuthClient
import it.groceryplanner.cloud.CloudConfig
import it.groceryplanner.cloud.CloudException
import it.groceryplanner.cloud.SignUpResult
import it.groceryplanner.cloud.SyncEngine
import it.groceryplanner.cloud.SyncReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface AccountState {
    /** Questa versione dell'app non ha un server: funziona solo sul telefono. */
    data object NotConfigured : AccountState
    data object SignedOut : AccountState

    /** [otherOwner]: sul telefono ci sono dati di un altro account e la sincronizzazione è ferma. */
    data class SignedIn(val email: String, val pending: Int, val lastSync: Long?, val lastError: String?, val otherOwner: Boolean) : AccountState
}

/** Accesso, uscita e sincronizzazione. I dati di un account non vengono mai inviati a un altro. */
class AccountManager(
    private val config: CloudConfig,
    private val auth: AuthClient,
    private val api: ApiClient,
    private val sessions: SecureSessionStore,
    private val documents: DocumentStore,
    private val prices: PriceStore,
    private val catalogs: CatalogStore,
    private val preferences: Preferences,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val engine = SyncEngine(api, documents)
    private val syncing = Mutex()

    val enabled: Boolean get() = config.authEnabled
    val online: Boolean get() = config.apiEnabled

    val state: Flow<AccountState> = combine(
        sessions.session, documents.pendingCount, preferences.lastSync, preferences.lastError, preferences.owner,
    ) { session, pending, lastSync, lastError, owner ->
        when {
            !config.authEnabled -> AccountState.NotConfigured
            session == null -> AccountState.SignedOut
            else -> AccountState.SignedIn(session.email, pending, lastSync, lastError, owner != null && owner != session.userId)
        }
    }

    suspend fun signIn(email: String, password: String) {
        auth.signIn(email, password)
    }

    suspend fun signUp(email: String, password: String): SignUpResult = auth.signUp(email, password)

    suspend fun resetPassword(email: String) = auth.resetPassword(email)

    suspend fun changePassword(email: String, code: String, password: String) {
        auth.changePassword(email, code, password)
    }

    suspend fun signOut(deleteLocalData: Boolean) = syncing.withLock {
        auth.signOut()
        preferences.forgetSync()
        if (deleteLocalData) {
            documents.clear()
            preferences.setOwner(null)
        }
    }

    /** Elimina i dati dell'altro account da questo telefono e scarica quelli dell'account attuale. */
    suspend fun useThisAccount() {
        syncing.withLock {
            val session = sessions.read() ?: throw CloudException.SignedOut()
            documents.clear()
            preferences.setOwner(session.userId)
        }
        syncDocuments()
    }

    /** null: accesso non effettuato o dati di un altro account, quindi nulla da sincronizzare. */
    suspend fun syncDocuments(): SyncReport? = syncing.withLock {
        val session = sessions.read() ?: return null
        val owner = preferences.owner()
        if (owner != null && owner != session.userId) return null
        preferences.setOwner(session.userId)
        try {
            engine.sync().also { preferences.syncSucceeded(now()) }
        } catch (error: CloudException) {
            preferences.syncFailed(error.message.orEmpty())
            throw error
        }
    }

    /** Aggiorna catalogo e prezzi verificati. Se il server non risponde restano quelli presenti. */
    suspend fun refreshPublicData() {
        if (!config.apiEnabled) return
        val current = catalogs.load().data.version
        api.catalog(current)?.let { catalogs.install(it) }
        prices.replaceRemote(api.prices())
    }

    suspend fun exportData(): String = api.exportData()

    /** Cancella l'account dal server. I dati restano sul telefono, non più collegati ad alcun account. */
    suspend fun deleteAccount() = syncing.withLock {
        api.deleteAccount()
        auth.signOut()
        documents.detach()
        preferences.setOwner(null)
        preferences.forgetSync()
    }
}
