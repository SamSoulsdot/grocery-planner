package it.groceryplanner.cloud

import it.groceryplanner.core.model.Allergen
import it.groceryplanner.core.model.AppJson
import it.groceryplanner.core.model.MealPlan
import it.groceryplanner.core.model.MealType
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.PantryItem
import it.groceryplanner.core.model.PlannedMeal
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.model.Slot
import it.groceryplanner.core.shopping.CustomItem
import it.groceryplanner.core.shopping.ShoppingState
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class SyncEngineTest {
    private val web = MockWebServer()
    private val server = FakeServer()
    private val session = MemorySession(Session("u1", "prova@example.test", "buono", "r1", Long.MAX_VALUE))
    private val config by lazy { CloudConfig(web.url("/").toString(), web.url("/").toString(), "chiave-di-prova") }
    private val http = defaultHttpClient()

    @Before
    fun start() {
        web.dispatcher = server
        web.start()
    }

    @After
    fun stop() = web.close()

    private fun engine(documents: LocalDocuments) = SyncEngine(ApiClient(config, http, AuthClient(config, http, session)), documents)

    private fun profileOf(documents: MemoryDocuments): Profile = AppJson.decodeFromJsonElement(documents.items.getValue(DocumentKind.PROFILE).payload)

    @Test
    fun `invia i documenti nuovi e riceve quelli mancanti`() = runTest {
        server.put(DocumentKind.PANTRY, json(Pantry(listOf(PantryItem("sale")))), 4)
        val documents = MemoryDocuments(local(DocumentKind.PROFILE, json(Profile(people = 3))))
        assertEquals(SyncReport(sent = 1, received = 1), engine(documents).sync())
        assertEquals(1, documents.items.getValue(DocumentKind.PROFILE).revision)
        assertFalse(documents.items.getValue(DocumentKind.PROFILE).dirty)
        assertEquals(4, documents.items.getValue(DocumentKind.PANTRY).revision)
        assertEquals(SyncReport(), engine(documents).sync())
    }

    @Test
    fun `accetta la versione del server se il telefono non ha modifiche`() = runTest {
        server.put(DocumentKind.PROFILE, json(Profile(people = 5)), 3)
        val documents = MemoryDocuments(local(DocumentKind.PROFILE, json(Profile(people = 2)), revision = 2, dirty = false))
        engine(documents).sync()
        assertEquals(5, profileOf(documents).people)
    }

    @Test
    fun `in un conflitto le allergie si sommano sempre`() = runTest {
        server.put(DocumentKind.PROFILE, json(Profile(people = 4, avoidAllergens = setOf(Allergen.PEANUTS))), 2, "2099-01-01T00:00:00Z")
        val documents = MemoryDocuments(local(DocumentKind.PROFILE, json(Profile(people = 2, avoidAllergens = setOf(Allergen.MILK))), revision = 1))
        assertEquals(1, engine(documents).sync().merged)
        val merged = profileOf(documents)
        assertEquals(4, merged.people)
        assertEquals(setOf(Allergen.PEANUTS, Allergen.MILK), merged.avoidAllergens)
        assertEquals(json(merged), server.documents.getValue(DocumentKind.PROFILE).payload)
        assertEquals(3, documents.items.getValue(DocumentKind.PROFILE).revision)
    }

    private val base = Profile(people = 2, avoidAllergens = setOf(Allergen.MILK, Allergen.SOY))

    private fun merge(kind: DocumentKind, base: JsonObject?, local: JsonObject, remote: JsonObject, newer: Boolean = false) =
        DocumentMerge.merge(kind, base, local, remote, newer)

    @Test
    fun `campi diversi modificati su due telefoni restano entrambi`() {
        val local = base.copy(people = 3, avoidAllergens = setOf(Allergen.MILK))
        val remote = base.copy(weeklyBudgetCents = 9000, avoidAllergens = base.avoidAllergens + Allergen.EGGS)
        for (newer in listOf(true, false)) {
            val merged = AppJson.decodeFromJsonElement<Profile>(merge(DocumentKind.PROFILE, json(base), json(local), json(remote), newer))
            assertEquals(3 to 9000L, merged.people to merged.weeklyBudgetCents)
            assertEquals(setOf(Allergen.MILK, Allergen.EGGS), merged.avoidAllergens)
        }
    }

    @Test
    fun `sullo stesso campo vince la modifica piu recente`() {
        fun people(newer: Boolean) = AppJson.decodeFromJsonElement<Profile>(
            merge(DocumentKind.PROFILE, json(base), json(base.copy(people = 3)), json(base.copy(people = 4)), newer),
        ).people
        assertEquals(listOf(3, 4), listOf(people(true), people(false)))
    }

    @Test
    fun `spunte tolte, aggiunte ed elementi rimossi sono rispettati`() {
        val start = ShoppingState(bought = mapOf("burro" to 250.0, "latte" to 1000.0), custom = listOf(CustomItem("a", "Pane"), CustomItem("b", "Carta")))
        val local = start.copy(bought = mapOf("latte" to 1000.0), custom = listOf(CustomItem("a", "Pane integrale"), CustomItem("b", "Carta")))
        val remote = start.copy(bought = start.bought + ("uova" to 6.0), custom = listOf(CustomItem("a", "Pane")))
        val merged = AppJson.decodeFromJsonElement<ShoppingState>(merge(DocumentKind.SHOPPING_LIST, json(start), json(local), json(remote)))
        assertEquals(setOf("latte", "uova"), merged.bought.keys)
        assertEquals(listOf("Pane integrale"), merged.custom.map { it.name })
    }

    @Test
    fun `due cambi di pasto si sommano, due piani diversi no`() {
        val monday = LocalDate.of(2026, 12, 28)
        fun plan(first: String, second: String, seed: Int = 0) =
            MealPlan(monday, 2, listOf(PlannedMeal(Slot(0, MealType.DINNER), first, 2), PlannedMeal(Slot(1, MealType.DINNER), second, 2)), seed, "v")
        fun recipes(local: MealPlan, remote: MealPlan) =
            AppJson.decodeFromJsonElement<MealPlan>(merge(DocumentKind.PLAN, json(plan("a", "b")), json(local), json(remote))).meals.map { it.recipeId }
        assertEquals(listOf<String?>("x", "y"), recipes(plan("x", "b"), plan("a", "y")))
        assertEquals(listOf<String?>("c", "d"), recipes(plan("x", "b"), plan("c", "d", seed = 5)))
    }

    @Test
    fun `due persone possono spuntare la stessa lista`() = runTest {
        server.put(DocumentKind.SHOPPING_LIST, json(ShoppingState(bought = mapOf("burro" to 250.0), custom = listOf(CustomItem("a", "Pane")))), 2)
        val mine = ShoppingState(bought = mapOf("latte" to 1000.0), custom = listOf(CustomItem("b", "Carta")))
        val documents = MemoryDocuments(local(DocumentKind.SHOPPING_LIST, json(mine), revision = 1))
        engine(documents).sync()
        val merged = AppJson.decodeFromJsonElement<ShoppingState>(documents.items.getValue(DocumentKind.SHOPPING_LIST).payload)
        assertEquals(setOf("burro", "latte"), merged.bought.keys)
        assertEquals(setOf("a", "b"), merged.custom.map { it.id }.toSet())
    }

    @Test
    fun `una modifica arrivata durante l'invio viene unita`() = runTest {
        server.put(DocumentKind.PANTRY, json(Pantry(listOf(PantryItem("sale")))), 1)
        server.beforeWrite = { server.put(DocumentKind.PANTRY, json(Pantry(listOf(PantryItem("sale"), PantryItem("riso-comune")))), 2) }
        val documents = MemoryDocuments(local(DocumentKind.PANTRY, json(Pantry(listOf(PantryItem("burro")))), revision = 1))
        engine(documents).sync()
        val merged = AppJson.decodeFromJsonElement<Pantry>(server.documents.getValue(DocumentKind.PANTRY).payload)
        assertEquals(setOf("sale", "riso-comune", "burro"), merged.items.map { it.ingredientId }.toSet())
    }

    @Test
    fun `una modifica dell'utente durante l'invio resta da inviare`() = runTest {
        val documents = MemoryDocuments(local(DocumentKind.PROFILE, json(Profile(people = 2))))
        server.beforeWrite = { documents.items[DocumentKind.PROFILE] = local(DocumentKind.PROFILE, json(Profile(people = 6)), updatedAt = 2_000) }
        engine(documents).sync()
        assertEquals(6, profileOf(documents).people)
        assertTrue(documents.items.getValue(DocumentKind.PROFILE).dirty)
        engine(documents).sync()
        assertEquals(json(Profile(people = 6)), server.documents.getValue(DocumentKind.PROFILE).payload)
    }

    @Test
    fun `se il server ha perso il documento lo reinvia`() = runTest {
        val documents = MemoryDocuments(local(DocumentKind.PROFILE, json(Profile()), revision = 7, dirty = false))
        engine(documents).sync()
        assertEquals(1, documents.items.getValue(DocumentKind.PROFILE).revision)
    }

    @Test
    fun `un documento remoto illeggibile non cancella quello locale`() = runTest {
        server.put(DocumentKind.PROFILE, AppJson.decodeFromString("""{"people":"molte"}"""), 9)
        val documents = MemoryDocuments(local(DocumentKind.PROFILE, json(Profile(people = 3)), revision = 1))
        engine(documents).sync()
        assertEquals(3, profileOf(documents).people)
    }

    @Test
    fun `rinnova il token rifiutato una sola volta`() = runTest {
        server.validToken = "altro"
        val documents = MemoryDocuments(local(DocumentKind.PROFILE, json(Profile())))
        engine(documents).sync()
        assertEquals("nuovo", session.session?.accessToken)
        assertEquals(1, server.requests.count { "token" in it })
    }

    @Test
    fun `se il rinnovo e rifiutato la sessione termina ma i dati restano`() = runTest {
        server.validToken = "altro"
        server.refreshStatus = 400
        val documents = MemoryDocuments(local(DocumentKind.PROFILE, json(Profile(people = 3))))
        assertFailsWith<CloudException.SignedOut> { engine(documents).sync() }
        assertNull(session.session)
        assertEquals(3, profileOf(documents).people)
    }

    @Test
    fun `server guasto o rete assente sono errori temporanei e non chiudono la sessione`() = runTest {
        val documents = MemoryDocuments(local(DocumentKind.PROFILE, json(Profile())))
        server.status = 503
        assertTrue(assertFailsWith<CloudException.Unavailable> { engine(documents).sync() }.temporary)
        web.close()
        assertTrue(assertFailsWith<CloudException.Offline> { engine(documents).sync() }.temporary)
        assertEquals("buono", session.session?.accessToken)
        assertTrue(documents.items.getValue(DocumentKind.PROFILE).dirty)
    }
}
