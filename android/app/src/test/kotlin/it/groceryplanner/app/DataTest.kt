package it.groceryplanner.app

import app.cash.turbine.test
import it.groceryplanner.app.data.CatalogStore
import it.groceryplanner.app.data.DocumentRow
import it.groceryplanner.app.data.DocumentStore
import it.groceryplanner.app.data.SecureSessionStore
import it.groceryplanner.cloud.CatalogUpdate
import it.groceryplanner.cloud.DocumentKind
import it.groceryplanner.cloud.LocalDocument
import it.groceryplanner.cloud.Session
import it.groceryplanner.core.UserData
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.PantryItem
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.shopping.ShoppingState
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApplication::class)
class DataTest {
    private val database = memoryDatabase()
    private var time = 1_000L
    private val documents = DocumentStore(database) { time }

    @Test
    fun `salva solo i documenti cambiati e li segna da inviare`() = runTest {
        documents.edit { UserData(Profile(people = 3)) to Unit }
        assertEquals(listOf(DocumentKind.PROFILE), documents.all().map { it.kind })
        documents.acknowledge(DocumentKind.PROFILE, 1, documents.all().single().payload, 1_000)
        assertFalse(documents.all().single().dirty)
        documents.edit { it to Unit }
        assertFalse(documents.all().single().dirty)
        documents.edit { it.copy(pantry = Pantry(listOf(PantryItem("sale")))) to Unit }
        assertEquals(setOf(DocumentKind.PANTRY), documents.all().filter { it.dirty }.map { it.kind }.toSet())
    }

    @Test
    fun `due modifiche nello stesso istante restano distinguibili`() = runTest {
        documents.edit { UserData(Profile(people = 3)) to Unit }
        val sent = documents.all().single()
        documents.edit { it.copy(profile = Profile(people = 4)) to Unit }
        documents.acknowledge(DocumentKind.PROFILE, 1, sent.payload, sent.updatedAt)
        assertTrue(documents.all().single().dirty)
    }

    @Test
    fun `una risposta del server non copre una modifica appena fatta`() = runTest {
        documents.edit { UserData(Profile(people = 3)) to Unit }
        val old = documents.all().single()
        time = 2_000
        documents.edit { it.copy(profile = Profile(people = 4)) to Unit }
        assertFalse(documents.replace(LocalDocument(DocumentKind.PROFILE, JsonObject(emptyMap()), 5, false, 3_000), old.updatedAt))
        assertEquals(4, documents.get(DocumentKind.PROFILE, Profile.serializer())!!.people)
    }

    @Test
    fun `chi osserva i dati non vede mai profilo e lista di momenti diversi`() = runBlocking {
        val torn = mutableListOf<UserData>()
        val reader = launch(Dispatchers.Default) {
            documents.user.collect { if (it.profile != null && it.shopping.bought["sale"] != it.profile!!.people.toDouble()) torn += it }
        }
        repeat(300) { round ->
            val people = 1 + round % 8
            documents.edit { it.copy(profile = Profile(people = people), shopping = ShoppingState(bought = mapOf("sale" to people.toDouble()))) to Unit }
        }
        reader.cancelAndJoin()
        assertEquals(emptyList(), torn)
    }

    @Test
    fun `un documento danneggiato non blocca l'app`() = runTest {
        database.documents().put(DocumentRow("profile", """{"people":"tante"}""", 1, false, 1, null))
        documents.user.test {
            assertNull(awaitItem().profile)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `la sessione e cifrata a riposo`() = runTest {
        val store = SecureSessionStore(database.settings(), ReversingCipher())
        val session = Session("u1", "prova@example.test", "token-di-prova", "rinnovo-di-prova", 10)
        store.write(session)
        assertFalse("token-di-prova" in database.settings().get("session")!!)
        assertEquals(session, store.read())
        store.write(null)
        assertNull(store.read())
    }

    @Test
    fun `il catalogo scaricato sostituisce quello interno solo se valido`() = runTest {
        val folder = File(context.cacheDir, "catalogo").apply { mkdirs() }
        val store = CatalogStore(context.assets, folder)
        val bundled = store.load()
        assertTrue(bundled.recipes.size > 50)
        assertFailsWith<IllegalArgumentException> { store.install(CatalogUpdate("{}", "x")) }
        assertEquals(bundled, store.catalog.value)
        val json = context.assets.open("catalog.json").bufferedReader().readText().replace(bundled.data.version, "nuova")
        store.install(CatalogUpdate(json, "nuova"))
        assertEquals("nuova", CatalogStore(context.assets, folder).load().data.version)
        folder.listFiles()!!.single().writeText("rovinato")
        assertEquals(bundled.data.version, CatalogStore(context.assets, folder).load().data.version)
    }

    @Test
    fun `dopo un aggiornamento dell'app vale il catalogo incluso`() = runTest {
        val folder = File(context.cacheDir, "catalogo-versioni").apply { mkdirs() }
        fun store(version: Int) = CatalogStore({ context.assets.open(it).bufferedReader().readText() }, folder, appVersion = version)
        val bundled = store(1).load().data.version
        val json = context.assets.open("catalog.json").bufferedReader().readText().replace(bundled, "scaricato")
        store(1).install(CatalogUpdate(json, "scaricato"))
        assertEquals("scaricato", store(1).load().data.version)
        assertEquals(bundled, store(2).load().data.version)
        store(2).install(CatalogUpdate(json, "scaricato"))
        assertEquals(listOf("catalog-2.json"), folder.listFiles()!!.map { it.name })
    }

    @Test
    fun `negozi, CAP e prodotti sono nell'app`() = runTest {
        val data = CatalogStore(context.assets, context.cacheDir).openData()
        assertEquals(7, data.stores.stores.map { it.chain }.distinct().size)
        assertNotNull(data.postcodes.find("20121"))
    }
}
