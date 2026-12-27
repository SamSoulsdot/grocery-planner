package it.groceryplanner.app

import android.content.Context
import it.groceryplanner.app.data.AppDatabase
import it.groceryplanner.app.data.CatalogStore
import it.groceryplanner.app.data.DocumentStore
import it.groceryplanner.app.data.GroceryRepository
import it.groceryplanner.app.data.KeystoreCipher
import it.groceryplanner.app.data.Preferences
import it.groceryplanner.app.data.PriceStore
import it.groceryplanner.app.data.SecureSessionStore
import it.groceryplanner.app.data.TextCipher
import it.groceryplanner.app.sync.AccountManager
import it.groceryplanner.app.sync.AccountState
import it.groceryplanner.app.sync.SyncScheduler
import it.groceryplanner.cloud.ApiClient
import it.groceryplanner.cloud.AuthClient
import it.groceryplanner.cloud.CloudConfig
import it.groceryplanner.cloud.defaultHttpClient
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** Dipendenze dell'app, costruite a mano: sono poche e non serve un framework. */
class AppContainer(
    context: Context,
    database: AppDatabase = AppDatabase.open(context),
    config: CloudConfig = CloudConfig(BuildConfig.API_URL, BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY),
    cipher: TextCipher = KeystoreCipher(),
    val clock: Clock = Clock.systemDefaultZone(),
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val http by lazy { defaultHttpClient() }
    private val sessions = SecureSessionStore(database.settings(), cipher)
    private val documents = DocumentStore(database)
    private val auth = AuthClient(config, http, sessions)

    val catalogs = CatalogStore(context.assets, context.filesDir)
    val prices = PriceStore(database.prices(), documents)
    val preferences = Preferences(database.settings())
    val repository = GroceryRepository(catalogs, documents, prices, scope, { LocalDate.now(clock) })
    val account = AccountManager(config, auth, ApiClient(config, http, auth), sessions, documents, prices, catalogs, preferences)
    val scheduler = SyncScheduler(context)

    fun time(): LocalTime = LocalTime.now(clock)

    fun start() {
        scope.launch { catalogs.load() }
        if (!account.online) return
        scheduler.schedulePeriodic()
        scope.launch {
            combine(account.state, documents.latestEdit) { state, edit -> edit.takeIf { state is AccountState.SignedIn && !state.otherOwner } }
                .distinctUntilChanged()
                .filterNotNull()
                .collect { scheduler.requestSoon() }
        }
    }
}
