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

/** Client reale contro backend FastAPI e PostgreSQL reali. Avvio: scripts/e2e.sh. Solo l'accesso è simulato. */
class EndToEndTest {
    private val apiUrl = System.getenv("E2E_API_URL").orEmpty()
    private val authUrl = System.getenv("E2E_AUTH_URL").orEmpty()
    private val config = CloudConfig(apiUrl, authUrl, "chiave-di-prova")
    private val http = defaultHttpClient()

    private inner class Phone {
        val session = MemorySession()
        val auth = AuthClient(config, http, session)
        val api = ApiClient(config, http, auth)
        val documents = MemoryDocuments()
        val engine = SyncEngine(api, documents)
    }

    @Before
    fun onlyWithBackend() = assumeTrue("Backend non avviato", apiUrl.isNotEmpty())

    @Test
    fun `password dimenticata, cambiata con il codice`() = runTest {
        val email = "${UUID.randomUUID()}@example.test"
        Phone().auth.signUp(email, "Password123")
        val phone = Phone()
        phone.auth.resetPassword(email)
        assertFailsWith<CloudException.Rejected> { phone.auth.changePassword(email, "000000", "NuovaPassword1") }
        phone.auth.changePassword(email, "123456", "NuovaPassword1")
        assertTrue(phone.api.documents().isEmpty())
        assertFailsWith<CloudException.Rejected> { Phone().auth.signIn(email, "Password123") }
        Phone().auth.signIn(email, "NuovaPassword1")
    }

    @Test
    fun `dalla registrazione alla spesa su due telefoni`() = runTest {
        val email = "${UUID.randomUUID()}@example.test"
        val today = LocalDate.now()
        val first = Phone()
        assertIs<SignUpResult.SignedIn>(first.auth.signUp(email, "Password123"))

        // Catalogo e prezzi arrivano dal server.
        val update = assertNotNull(first.api.catalog(null))
        assertNull(first.api.catalog(update.version))
        val catalog = Catalog.parse(update.json)
        val prices = PriceBook(first.api.prices(), today)
        assertEquals(PriceStatus.VERIFIED, prices.quote(ChainId.LIDL, catalog.ingredient("burro")).status)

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
        second.auth.signIn(email, "Password123")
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
        assertFailsWith<CloudException.Rejected> { Phone().auth.signIn(email, "Password123") }
    }

    @Test
    fun `stato dei connettori`() = runTest {
        val chains = Phone().api.chains()
        assertEquals(ChainId.entries.map { it.code }.toSet(), chains.map { it.id }.toSet())
        assertEquals("partial", chains.single { it.id == "lidl" }.capabilities["prices"])
        assertEquals("blocked", chains.single { it.id == "aldi" }.capabilities["prices"])
    }

    @Test
    fun `senza accesso non si leggono documenti`() = runTest {
        assertFailsWith<CloudException.SignedOut> { Phone().api.documents() }
    }
}
