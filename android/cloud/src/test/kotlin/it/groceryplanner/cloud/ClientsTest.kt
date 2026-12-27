package it.groceryplanner.cloud

import it.groceryplanner.core.price.PriceOrigin
import it.groceryplanner.core.price.PromoState
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class ClientsTest {
    private val web = MockWebServer()
    private val store = MemorySession()
    private val http = defaultHttpClient()
    private val config by lazy { CloudConfig(web.url("/").toString(), web.url("/").toString(), "chiave-di-prova") }
    private val auth by lazy { AuthClient(config, http, store) { 1_000 } }
    private val api by lazy { ApiClient(config, http, auth) }

    @Before
    fun start() = web.start()

    @After
    fun stop() = web.close()

    private fun reply(code: Int, body: String = "") = web.enqueue(MockResponse.Builder().code(code).body(body).build())

    private val token = """{"access_token":"a","refresh_token":"r","expires_in":3600,"user":{"id":"u1","email":"prova@example.test"}}"""

    @Test
    fun `accesso riuscito`() = runTest {
        reply(200, token)
        val session = auth.signIn(" prova@example.test ", "Password123")
        assertEquals(4_600, session.expiresAt)
        assertEquals(session, store.session)
        val request = web.takeRequest()
        assertEquals("chiave-di-prova", request.headers["apikey"])
        assertEquals("""{"email":"prova@example.test","password":"Password123"}""", request.body!!.utf8())
        assertFalse("a" == session.toString() || "r\"" in session.toString() || "example" in session.toString())
    }

    @Test
    fun `registrazione con e senza conferma email`() = runTest {
        reply(200, """{"id":"u1","email":"prova@example.test"}""")
        assertEquals(SignUpResult.ConfirmEmail, auth.signUp("prova@example.test", "Password123"))
        assertNull(store.session)
        reply(200, token)
        assertIs<SignUpResult.SignedIn>(auth.signUp("prova@example.test", "Password123"))
    }

    @Test
    fun `il codice ricevuto permette di cambiare password`() = runTest {
        reply(200, token)
        reply(200, """{"id":"u1"}""")
        auth.changePassword("prova@example.test", " 123 456", "NuovaPassword1")
        assertEquals("""{"type":"recovery","email":"prova@example.test","token":"123456"}""", web.takeRequest().body!!.utf8())
        val update = web.takeRequest()
        assertEquals("PUT", update.method)
        assertEquals("Bearer a", update.headers["Authorization"])
        assertEquals("""{"password":"NuovaPassword1"}""", update.body!!.utf8())
        assertEquals("a", store.session!!.accessToken)
    }

    @Test
    fun `senza una password nuova accettata non si accede`() = runTest {
        reply(403, """{"error_code":"otp_expired"}""")
        assertTrue("scaduto" in assertFailsWith<CloudException.Rejected> { auth.changePassword("a@example.test", "111111", "NuovaPassword1") }.message!!)
        reply(200, token)
        reply(422, """{"error_code":"weak_password"}""")
        assertFailsWith<CloudException.Rejected> { auth.changePassword("a@example.test", "111111", "debole12") }
        assertNull(store.session)
        // Riscrivere la password attuale non è un errore per chi ha dimostrato di possedere l'indirizzo.
        reply(200, token)
        reply(422, """{"error_code":"same_password"}""")
        auth.changePassword("a@example.test", "111111", "Password123")
        assertEquals("u1", store.session!!.userId)
    }

    @Test
    fun `gli errori di accesso sono spiegati in italiano`() = runTest {
        for ((code, text) in listOf(
            "invalid_credentials" to "non corretti", "email_not_confirmed" to "Conferma", "user_already_exists" to "Esiste già",
            "weak_password" to "debole", "over_request_rate_limit" to "Troppi", "codice_nuovo" to "non riuscito",
            "email_address_not_authorized" to "non può ancora", "over_email_send_rate_limit" to "ora",
        )) {
            reply(400, """{"error_code":"$code","msg":"English text"}""")
            assertTrue(text in assertFailsWith<CloudException.Rejected> { auth.signIn("a@example.test", "x") }.message!!)
        }
        reply(429, "<html>")
        assertTrue("Troppi" in assertFailsWith<CloudException.Rejected> { auth.signIn("a@example.test", "x") }.message!!)
        reply(200, "<html>")
        assertFailsWith<CloudException.Unreadable> { auth.signIn("a@example.test", "x") }
    }

    @Test
    fun `chiamate concorrenti rinnovano il token una volta sola`() = runTest {
        store.session = Session("u1", "prova@example.test", "vecchio", "r1", 1_030)
        reply(200, token)
        assertEquals(setOf("a"), List(5) { async { auth.accessToken() } }.awaitAll().toSet())
        assertEquals(1, web.requestCount)
    }

    @Test
    fun `l'uscita vale anche senza rete`() = runTest {
        store.session = Session("u1", "prova@example.test", "a", "r", 9_999)
        web.close()
        auth.signOut()
        assertNull(store.session)
    }

    @Test
    fun `senza configurazione non parte nessuna richiesta`() = runTest {
        val empty = CloudConfig("", "", "")
        assertFalse(empty.apiEnabled || empty.authEnabled)
        val client = AuthClient(empty, http, store)
        assertFailsWith<CloudException.NotConfigured> { client.signIn("a@example.test", "x") }
        assertFailsWith<CloudException.NotConfigured> { ApiClient(empty, http, client).catalog(null) }
    }

    @Test
    fun `catalogo aggiornato, invariato o corrotto`() = runTest {
        reply(304)
        assertNull(api.catalog("v1"))
        assertEquals("\"v1\"", web.takeRequest().headers["If-None-Match"])
        reply(200, """{"version":"v2","schemaVersion":1,"priceReferences":[],"ingredients":[],"recipes":[]}""")
        assertEquals("v2", api.catalog("v1")!!.version)
        reply(200, """{"version":"v3","schemaVersion":99,"priceReferences":[],"ingredients":[],"recipes":[]}""")
        assertFailsWith<CloudException.Unreadable> { api.catalog("v1") }
        reply(200, "{}")
        assertFailsWith<CloudException.Unreadable> { api.catalog("v1") }
    }

    @Test
    fun `i prezzi conservano origine, data e validita`() = runTest {
        fun price(extra: String) = """{"chainId":"lidl","ingredientId":"burro","price":1.99,"amount":250,"unit":"g","unitPrice":0.008,
            "observedOn":"2026-12-20","isPromo":true,"promoState":"unknown","status":"verified","source":"Open Prices"$extra}"""
        reply(200, """[${price("")},${price(""","validTo":"2026-12-31","source":"Listino X"""")},
            ${price(""","chainId":"altra"""")},${price(""","status":"estimated"""")},${price(""","ingredientId":null""")}]""")
        val prices = api.prices()
        assertEquals(listOf(PriceOrigin.OPEN_PRICES, PriceOrigin.FEED), prices.map { it.origin })
        assertEquals(LocalDate.of(2026, 12, 20), prices[0].observedOn)
        val today = LocalDate.of(2026, 12, 28)
        assertEquals(listOf(PromoState.UNKNOWN, PromoState.ACTIVE), prices.map { it.promoState(today) })
    }
}
