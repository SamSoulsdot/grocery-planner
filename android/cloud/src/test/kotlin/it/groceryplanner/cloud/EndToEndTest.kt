package it.groceryplanner.cloud

import it.groceryplanner.core.model.Allergen
import it.groceryplanner.core.model.AppJson
import it.groceryplanner.core.model.Catalog
import it.groceryplanner.core.model.MealPlan
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.plan.PlanResult
import it.groceryplanner.core.plan.Planner
import it.groceryplanner.core.price.PriceBook
import it.groceryplanner.core.price.PriceStatus
import it.groceryplanner.core.shopping.ShoppingListBuilder
import it.groceryplanner.core.shopping.ShoppingState
import java.time.LocalDate
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Client reale contro API e database reali. Due modi di avvio:
 * - scripts/e2e.sh: PostgreSQL e PostgREST in locale, con il solo accesso simulato;
 * - un progetto Supabase vero, con E2E_URL, E2E_KEY ed E2E_ACCOUNTS (tre account usa e getta "email:password",
 *   separati da virgole e già confermati) e, facoltativo, E2E_RECOVERY ("email:codice"). La prova elimina gli account.
 */
class EndToEndTest {
    private val server = System.getenv("E2E_URL").orEmpty()
    private val accounts = System.getenv("E2E_ACCOUNTS").orEmpty().split(',').filter { ':' in it }.map { it.substringBefore(':') to it.substringAfter(':') }
    private val config = CloudConfig(server, System.getenv("E2E_KEY").orEmpty().ifEmpty { "chiave-di-prova" })
    private val http = defaultHttpClient()

    private inner class Phone {
        val session = MemorySession()
        val auth = AuthClient(config, http, session)
        val api = ApiClient(config, http, auth)
        val documents = MemoryDocuments()
        val engine = SyncEngine(api, documents)
    }

    /** Telefono con l'accesso già effettuato e credenziali per usarlo da un altro. */
    private suspend fun account(index: Int): Triple<Phone, String, String> {
        val phone = Phone()
        val (email, password) = accounts.getOrNull(index) ?: ("${UUID.randomUUID()}@example.test" to "Password123")
        if (accounts.isEmpty()) assertIs<SignUpResult.SignedIn>(phone.auth.signUp(email, password)) else phone.auth.signIn(email, password)
        return Triple(phone, email, password)
    }

    @Before
    fun onlyWithServer() = assumeTrue("Server non avviato", server.isNotEmpty())

    @Test
    fun `due account non vedono mai i dati dell'altro`() = runTest {
        val (anna) = account(1)
        val (bruno) = account(2)
        assertIs<WriteResult.Saved>(anna.api.write(DocumentKind.PROFILE, 0, json(Profile(people = 3))))
        assertTrue(bruno.api.documents().isEmpty())
        // Conoscere tipo e revisione non basta per modificare il documento di un altro.
        assertNull(assertIs<WriteResult.Conflict>(bruno.api.write(DocumentKind.PROFILE, 1, json(Profile(people = 9)))).current)
        assertIs<WriteResult.Saved>(bruno.api.write(DocumentKind.PROFILE, 0, json(Profile(people = 5))))
        assertEquals(json(Profile(people = 3)), anna.api.documents().single().payload)
        bruno.api.deleteAccount()
        assertEquals(1, anna.api.documents().size)
        anna.api.deleteAccount()
    }

    @Test
    fun `password dimenticata, cambiata con il codice`() = runTest {
        // Su un progetto vero il codice arriva per email: si prova con un account che lo ha già ricevuto.
        val received = System.getenv("E2E_RECOVERY").orEmpty()
        assumeTrue("Nessun codice ricevuto", accounts.isEmpty() || ':' in received)
        val phone = Phone()
        val (email, code) = if (accounts.isEmpty()) "${UUID.randomUUID()}@example.test" to "123456" else received.substringBefore(':') to received.substringAfter(':')
        if (accounts.isEmpty()) {
            Phone().auth.signUp(email, "Password123")
            phone.auth.resetPassword(email)
            assertFailsWith<CloudException.Rejected> { phone.auth.changePassword(email, "000000", "NuovaPassword1") }
        }
        val password = "Nuova-${UUID.randomUUID()}"
        phone.auth.changePassword(email, code, password)
        assertTrue(phone.api.documents().isEmpty())
        assertFailsWith<CloudException.Rejected> { Phone().auth.changePassword(email, if (accounts.isEmpty()) "000000" else code, password) }
        assertFailsWith<CloudException.Rejected> { Phone().auth.signIn(email, "Password123") }
        Phone().auth.signIn(email, password)
        phone.api.deleteAccount()
    }

    @Test
    fun `dalla registrazione alla spesa su due telefoni`() = runTest {
        val today = LocalDate.now()
        val (first, email, password) = account(0)

        // Catalogo e prezzi arrivano dal server.
        val update = assertNotNull(first.api.catalog(null))
        assertNull(first.api.catalog(update.version))
        val catalog = Catalog.parse(update.json)
        val prices = PriceBook(first.api.prices(), today)
        if (accounts.isEmpty()) assertEquals(PriceStatus.VERIFIED, prices.quote(ChainId.LIDL, catalog.ingredient("burro")).status)

        // Il piano si calcola sul telefono e viene sincronizzato.
        val profile = Profile(cap = "20121", preferredChain = ChainId.LIDL, avoidAllergens = setOf(Allergen.PEANUTS), weeklyBudgetCents = 9000)
        val plan = assertIs<PlanResult.Ready>(Planner(catalog, profile, Pantry(), prices).generate(today)).plan
        val list = ShoppingListBuilder.build(plan, catalog, profile, Pantry(), prices, ShoppingState())
        val state = ShoppingListBuilder.check(ShoppingState(), list.lines.first(), 150)
        first.documents.items[DocumentKind.PROFILE] = local(DocumentKind.PROFILE, json(profile))
        first.documents.items[DocumentKind.PLAN] = local(DocumentKind.PLAN, json(plan))
        first.documents.items[DocumentKind.SHOPPING_LIST] = local(DocumentKind.SHOPPING_LIST, json(state))
        assertEquals(3, first.engine.sync().sent)

        // Il secondo telefono riceve tutto e ricostruisce la stessa lista.
        val second = Phone()
        second.auth.signIn(email, password)
        assertEquals(3, second.engine.sync().received)
        fun <T> read(kind: DocumentKind, decode: (JsonObject) -> T) = decode(second.documents.items.getValue(kind).payload)
        val samePlan = read(DocumentKind.PLAN) { AppJson.decodeFromJsonElement<MealPlan>(it) }
        assertEquals(plan, samePlan)
        val sameState = read(DocumentKind.SHOPPING_LIST) { AppJson.decodeFromJsonElement<ShoppingState>(it) }
        val rebuilt = ShoppingListBuilder.build(samePlan, catalog, profile, Pantry(), prices, sameState)
        assertEquals(150, rebuilt.inCartCents)

        // Modifiche contemporanee: le allergie si sommano.
        fun edit(phone: Phone, change: Profile) {
            val old = phone.documents.items.getValue(DocumentKind.PROFILE)
            phone.documents.items[DocumentKind.PROFILE] = old.copy(payload = json(change), dirty = true, updatedAt = System.currentTimeMillis())
        }
        edit(first, profile.copy(avoidAllergens = setOf(Allergen.PEANUTS, Allergen.MILK)))
        edit(second, profile.copy(people = 3))
        first.engine.sync()
        assertEquals(1, second.engine.sync().merged)
        first.engine.sync()
        for (phone in listOf(first, second)) {
            val merged = AppJson.decodeFromJsonElement<Profile>(phone.documents.items.getValue(DocumentKind.PROFILE).payload)
            assertEquals(setOf(Allergen.PEANUTS, Allergen.MILK), merged.avoidAllergens)
            assertEquals(3, merged.people)
        }

        // Dati personali: esportazione e cancellazione definitiva.
        assertTrue("shopping_list" in first.api.exportData())
        first.api.deleteAccount()
        assertTrue(second.api.documents().isEmpty())
        assertFailsWith<CloudException.Rejected> { Phone().auth.signIn(email, password) }
    }

    @Test
    fun `senza accesso non si leggono documenti`() = runTest {
        assertFailsWith<CloudException.SignedOut> { Phone().api.documents() }
    }
}
