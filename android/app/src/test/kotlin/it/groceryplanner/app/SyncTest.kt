package it.groceryplanner.app

import it.groceryplanner.app.sync.AccountState
import it.groceryplanner.cloud.CloudConfig
import it.groceryplanner.cloud.CloudException
import it.groceryplanner.core.UserData
import it.groceryplanner.core.model.Profile
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApplication::class)
class SyncTest {
    private val web = MockWebServer()
    private val requests = mutableListOf<String>()
    private var user = "anna"
    private var down = false

    @Before
    fun start() {
        web.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                requests += "${request.method} $path"
                fun answer(code: Int, body: String = "") = MockResponse.Builder().code(code).body(body).build()
                return when {
                    down -> answer(503)
                    path == "/auth/v1/token" -> answer(
                        200, """{"access_token":"t-$user","refresh_token":"r","expires_in":3600,"user":{"id":"$user","email":"$user@example.test"}}""",
                    )
                    path == "/auth/v1/logout" -> answer(204)
                    path == "/rest/v1/user_documents" -> answer(200, "[]")
                    path == SAVE -> answer(200, """{"saved":true,"document":{"kind":"profile","revision":1,"updatedAt":"2026-12-28T10:00:00Z","payload":{}}}""")
                    path == "/rest/v1/rpc/delete_own_account" -> answer(204)
                    path == "/rest/v1/catalog_versions" -> answer(200, "[]")
                    path == "/rest/v1/current_prices" -> answer(200, """[{"chainId":"lidl","ingredientId":"burro","price":1.99,"amount":250,"observedOn":"2026-12-20","isPromo":false,"status":"verified","source":"Dato di prova"}]""")
                    else -> answer(404)
                }
            }
        }
        web.start()
    }

    @After
    fun stop() = web.close()

    private fun connected() = container(CloudConfig(web.url("/").toString(), "chiave-di-prova"))

    private suspend fun AppContainer.fill(people: Int) = repository.edit { UserData(Profile(people = people)) }

    private suspend fun AppContainer.signedIn() = account.state.first { it is AccountState.SignedIn } as AccountState.SignedIn

    @Test
    fun `dopo l'accesso i dati del telefono arrivano sull'account`() = runTest {
        val app = connected()
        app.fill(3)
        app.account.signIn("anna@example.test", "Password123")
        assertEquals(1, app.account.syncDocuments()!!.sent)
        assertEquals(0, app.signedIn().pending)
        assertNull(app.signedIn().lastError)
    }

    @Test
    fun `i dati di un account non finiscono mai in un altro`() = runTest {
        val app = connected()
        app.fill(3)
        app.account.signIn("anna@example.test", "Password123")
        app.account.syncDocuments()
        app.account.signOut(deleteLocalData = false)
        app.fill(5)
        user = "bruno"
        requests.clear()
        app.account.signIn("bruno@example.test", "Password123")
        assertNull(app.account.syncDocuments())
        assertTrue(app.signedIn().otherOwner)
        assertTrue(requests.none { it.endsWith(SAVE) })
        app.account.useThisAccount()
        assertTrue(requests.none { it.endsWith(SAVE) })
        assertTrue(!app.signedIn().otherOwner)
    }

    @Test
    fun `uscire puo cancellare i dati dal telefono`() = runTest {
        val app = connected()
        app.fill(3)
        app.account.signIn("anna@example.test", "Password123")
        app.account.signOut(deleteLocalData = true)
        app.catalogs.load()
        assertNull(app.repository.workspace.first().user.profile)
    }

    @Test
    fun `eliminare l'account scollega i dati ma li lascia sul telefono`() = runTest {
        val app = connected()
        app.fill(3)
        app.account.signIn("anna@example.test", "Password123")
        app.account.syncDocuments()
        app.account.deleteAccount()
        app.catalogs.load()
        assertEquals(3, app.repository.workspace.first().user.profile!!.people)
        assertEquals(AccountState.SignedOut, app.account.state.first())
        assertNull(app.preferences.owner())
    }

    @Test
    fun `se il server non risponde l'errore resta visibile e i dati anche`() = runTest {
        val app = connected()
        app.fill(3)
        app.account.signIn("anna@example.test", "Password123")
        down = true
        assertFailsWith<CloudException.Unavailable> { app.account.syncDocuments() }
        assertIs<String>(app.signedIn().lastError)
        assertEquals(1, app.signedIn().pending)
    }

    @Test
    fun `i prezzi verificati del server entrano nei calcoli`() = runTest {
        val app = connected()
        app.account.refreshPublicData()
        app.catalogs.load()
        assertEquals("burro", app.repository.workspace.first { it.records.isNotEmpty() }.records.single().ingredientId)
    }

    @Test
    fun `senza configurazione l'app lavora solo sul telefono`() = runTest {
        val app = container()
        app.account.refreshPublicData()
        assertNull(app.account.syncDocuments())
        assertEquals(AccountState.NotConfigured, app.account.state.first())
        assertTrue(requests.isEmpty())
    }

    private companion object {
        const val SAVE = "/rest/v1/rpc/save_document"
    }
}
