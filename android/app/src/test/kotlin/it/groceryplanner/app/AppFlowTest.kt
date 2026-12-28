package it.groceryplanner.app

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import it.groceryplanner.app.data.ThemeChoice
import it.groceryplanner.app.ui.GroceryApp
import it.groceryplanner.app.ui.LocalContainer
import it.groceryplanner.app.ui.theme.GroceryTheme
import it.groceryplanner.app.ui.theme.darkScheme
import it.groceryplanner.app.ui.theme.isDark
import it.groceryplanner.app.ui.theme.lightScheme
import it.groceryplanner.core.UserData
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.Allergen
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.CuisineFamily
import it.groceryplanner.core.model.MealType
import it.groceryplanner.core.model.NutritionGoal
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.model.Slot
import it.groceryplanner.core.model.family
import it.groceryplanner.core.price.PriceOrigin
import it.groceryplanner.core.price.PriceRecord
import it.groceryplanner.core.search.search
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Percorsi completi sull'interfaccia vera, con database e dataset reali. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApplication::class, qualifiers = "it-w393dp-h852dp-440dpi")
class AppFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = container()
    private val space: Workspace get() = runBlocking { app.repository.workspace.first() }

    /** Il tema è quello salvato, come nell'app: chiaro se nessuno ha scelto. */
    private fun launch(theme: ThemeChoice? = null, fontScale: Float = 1f) {
        if (theme != null) runBlocking { app.preferences.setTheme(theme) }
        app.start()
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalContainer provides app, LocalDensity provides Density(density.density, fontScale)) {
                val choice by app.preferences.theme.collectAsState(null)
                choice?.let { GroceryTheme(it.isDark()) { GroceryApp() } }
            }
        }
    }

    private fun prepared(profile: Profile = Profile(cap = "20121", preferredChain = ChainId.LIDL)) = runBlocking {
        app.catalogs.load()
        app.repository.edit { Workspace(it.catalog, UserData(profile), it.records, it.today).newPlan(it.today).user }
    }

    private fun waitFor(text: String) = compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    /** L'elenco della schermata: scorre in verticale, a differenza delle file di filtri. */
    private fun isLazyList() = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasScrollToNodeAction()

    /** Fa avanzare anche il thread principale, dove salvano i ViewModel. */
    private fun until(condition: () -> Boolean) = compose.waitUntil(10_000) {
        compose.waitForIdle()
        condition()
    }

    private fun tab(label: String) = compose.onNode(hasText(label) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).performClick()

    private fun shot(name: String) {
        compose.waitForIdle()
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `configurazione iniziale fino al primo piano`() {
        launch()
        waitFor("Persone a tavola")
        shot("01-inizio")
        compose.onNodeWithContentDescription("Aumenta: Persone a tavola").performClick()
        compose.onNodeWithText("Continua").performClick()
        compose.onNodeWithText("Budget settimanale").performTextReplacement("85,50")
        compose.onNodeWithText("CAP").performTextInput("20121")
        compose.onNodeWithText("Lidl").performScrollTo().performClick()
        compose.onNodeWithText("Coop").performScrollTo().performClick()
        compose.onNodeWithText("Quale è il principale?").assertExists()
        shot("02-spesa")
        compose.onNodeWithText("Continua").performClick()
        compose.onNodeWithText("Italiana", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("Mediterranea", substring = true).performScrollTo().performClick()
        shot("19-gusti")
        compose.onNodeWithText("Continua").performClick()
        compose.onNodeWithText("Arachidi").performScrollTo().performClick()
        shot("03-cibo")
        compose.onNodeWithText("Continua").performClick()
        compose.onNodeWithText("Prepara la settimana").performClick()
        waitFor("Restano")
        shot("04-home")
        val profile = space.user.profile!!
        assertEquals(listOf(3, 8550L, "20121", listOf(ChainId.LIDL, ChainId.COOP)), listOf(profile.people, profile.weeklyBudgetCents, profile.cap, profile.chains))
        assertEquals(setOf(CuisineFamily.ITALIAN, CuisineFamily.MEDITERRANEAN), profile.cuisines)
        assertEquals(setOf(Allergen.PEANUTS), profile.avoidAllergens)
        assertEquals(14, space.plan!!.meals.size)
    }

    @Test
    fun `cambiare una cena aggiorna piano, lista e costo`() {
        prepared()
        launch()
        waitFor("Restano")
        val before = space
        val dinner = Slot(0, MealType.DINNER)
        val title = before.catalog.recipes.getValue(before.plan!!.meal(dinner)!!.recipeId!!).title
        tab("Piano")
        waitFor("Domani")
        shot("05-piano")
        compose.onAllNodesWithText(title).onFirst().performClick()
        waitFor("Cambia ricetta")
        shot("06-pasto")
        compose.onNodeWithText("Cambia ricetta").performClick()
        waitFor("Scegli")
        shot("07-cambia")
        compose.onAllNodesWithText("Scegli").onFirst().performClick()
        waitFor("Domani")
        until { space.plan != before.plan }
        val after = space
        assertNotEquals(before.plan!!.meal(dinner)!!.recipeId, after.plan!!.meal(dinner)!!.recipeId)
        assertEquals(after.planner.cost(after.plan!!.meals), after.spendCents)
        assertNotEquals(before.list.lines.map { it.id to it.needed }, after.list.lines.map { it.id to it.needed })
    }

    @Test
    fun `spuntare, segnare un prezzo e aggiungere un articolo`() {
        prepared()
        launch()
        waitFor("Restano")
        tab("Lista")
        waitFor("0 su ")
        shot("08-lista")
        val line = space.list.departments.first().second.first()
        compose.onNodeWithContentDescription("Nel carrello: ${line.ingredient.name}").performClick()
        waitFor("1 su ")
        compose.onNodeWithContentDescription("Nel carrello: ${line.ingredient.name}").assertIsOn()
        val packed = space.list.departments.first().second.last { !it.checked && it.basket.purchases.size == 1 }
        compose.onNode(isLazyList()).performScrollToNode(hasText(packed.ingredient.name))
        compose.onAllNodesWithText(packed.ingredient.name).onFirst().performClick()
        waitFor("Quanto l'hai pagato")
        shot("09-prodotto")
        compose.onNodeWithText("Quanto l'hai pagato").performTextInput("2,40")
        compose.onNodeWithText("Metti nel carrello").performScrollTo().performClick()
        until { space.list.checkedCount == 2 && space.records.isNotEmpty() }
        assertEquals(240L, space.list.lines.first { it.id == packed.id }.paidCents)
        compose.onNodeWithText("Aggiungi un prodotto").performClick()
        compose.onNodeWithText("Prodotto").performTextInput("Detersivo piatti")
        shot("17-altro-prodotto")
        compose.onNodeWithText("Metti in lista").performClick()
        until { space.list.custom.isNotEmpty() }
        compose.onNode(isLazyList()).performScrollToNode(hasText("Detersivo piatti"))
        compose.onNodeWithText("Detersivo piatti").assertIsDisplayed()
    }

    @Test
    fun `supermercati con distanze e dati insufficienti dichiarati`() {
        prepared()
        launch()
        waitFor("Restano")
        tab("Supermercati")
        waitFor("Non ho abbastanza prezzi verificati")
        shot("10-supermercati")
        compose.onNodeWithText("Coop").performScrollTo().performClick()
        waitFor("Fai questa spesa qui")
        compose.onNodeWithText("Fai questa spesa qui").performScrollTo().performClick()
        until { space.list.chain == ChainId.COOP }
    }

    @Test
    fun `la ricerca capisce la domanda e apre una ricetta da mettere nel piano`() {
        prepared()
        launch()
        waitFor("Restano")
        compose.onNodeWithText("Cerca un piatto o un ingrediente").performClick()
        waitFor("ricette adatte a te")
        shot("20-ricerca-vuota")
        compose.onNode(hasSetTextAction()).performTextInput("ceci veloce")
        waitFor("al massimo 30 minuti")
        shot("21-ricerca")
        val match = space.search("ceci veloce").recipes.first { it.allowed && !it.planned }.recipe
        compose.onNode(isLazyList()).performScrollToNode(hasText(match.title))
        compose.onNodeWithText(match.title).performClick()
        waitFor("Metti nel piano")
        compose.onNodeWithText("Metti nel piano").performClick()
        waitFor("Quando la cucini?")
        shot("22-quando")
        compose.onAllNodesWithText("Al posto di", substring = true).onFirst().performClick()
        until { space.plan!!.meals.any { it.recipeId == match.id } }
    }

    @Test
    fun `nella lista si filtra e si sceglie il negozio di un prodotto`() {
        prepared(Profile(cap = "20121", preferredChain = ChainId.LIDL, otherChains = setOf(ChainId.COOP)))
        launch()
        waitFor("Restano")
        tab("Lista")
        waitFor("0 su ")
        val line = space.list.departments.first().second.first()
        compose.onNodeWithText(line.ingredient.name).performClick()
        waitFor("Dove lo compri")
        compose.onNodeWithText("Coop").performScrollTo().performClick()
        until { space.list.stores.size == 2 }
        shot("23-dove")
        assertEquals(ChainId.COOP, space.list.lines.first { it.id == line.id }.chain)
    }

    @Test
    fun `aggiungere un'allergia dal profilo ripulisce il piano`() {
        prepared()
        launch(ThemeChoice.DARK)
        waitFor("Restano")
        shot("11-home-scura")
        tab("Profilo")
        waitFor("Dieta, allergie, esclusioni")
        shot("12-profilo-scuro")
        compose.onNodeWithText("Dieta, allergie, esclusioni").performClick()
        compose.onNodeWithText("Glutine").performScrollTo().performClick()
        compose.onNodeWithText("Salva").performClick()
        until { space.user.profile!!.avoidAllergens == setOf(Allergen.GLUTEN) }
        assertTrue(space.conflicts.isEmpty())
        assertTrue(space.list.lines.none { Allergen.GLUTEN in it.ingredient.allergens + it.ingredient.possibleAllergens })
    }

    @Test
    fun `la dispensa toglie dalla lista quello che c'e in casa`() {
        prepared()
        launch()
        waitFor("Restano")
        val before = space
        val oil = before.list.lines.first { it.id in Pantry.BASICS }.ingredient
        tab("Profilo")
        waitFor("Dispensa")
        compose.onNodeWithText("Dispensa").performClick()
        waitFor("Prodotti base")
        compose.onNodeWithText(oil.name).performClick()
        waitFor("Ne ho abbastanza")
        until { space.list.lines.none { it.id == oil.id } }
        assertTrue(space.spendCents < before.spendCents)
        shot("18-dispensa")
        compose.onNodeWithText("Ne ho abbastanza").performClick()
        compose.onNodeWithText("Quantità in", substring = true).performTextInput("1")
        compose.onNodeWithText("Salva").performClick()
        until { space.pantry.find(oil.id)?.amount == 1.0 }
        assertTrue(space.list.lines.any { it.id == oil.id })
    }

    @Test
    fun `budget insufficiente con alternative applicabili`() {
        prepared(Profile(people = 4, weeklyBudgetCents = 3000))
        launch()
        waitFor("Oltre il budget")
        compose.onNodeWithText("Vedi come rientrare").performScrollTo().performClick()
        waitFor("Ecco che cosa puoi fare")
        shot("13-budget")
        compose.onNodeWithText("Porta il budget a", substring = true).performScrollTo().performClick()
        until { space.remainingCents >= 0 }
    }

    @Test
    fun `la ricetta mostra dosi, allergeni e fonte`() {
        prepared()
        launch()
        waitFor("Restano")
        val meal = space.nextMeal(app.time())!!
        val recipe = space.catalog.recipes.getValue(meal.recipeId!!)
        compose.onNodeWithText(recipe.title).assertIsDisplayed()
        compose.onNodeWithText("Apri la ricetta").performClick()
        waitFor("Ingredienti per 2")
        compose.onNodeWithText("Allergeni").assertIsDisplayed()
        shot("14-ricetta")
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(recipe.source.name))
        compose.onNodeWithText("Segna come cucinato").performClick()
        until { space.plan!!.meal(meal.slot)!!.done }
    }

    @Test
    fun `una ricetta di Wikibooks mostra valori, tempi incerti e licenza`() {
        prepared(Profile(cap = "20121", goals = setOf(NutritionGoal.FIBER)))
        launch()
        waitFor("Restano")
        compose.onNodeWithText("Cerca un piatto o un ingrediente").performClick()
        waitFor("ricette adatte a te")
        compose.onNode(hasSetTextAction()).performTextInput("pasta e fagioli freschi")
        waitFor("1 ricetta")
        compose.onNodeWithText("Pasta e fagioli freschi").performClick()
        waitFor("Almeno 35 min di cottura")
        val page = compose.onAllNodes(hasScrollAction()).onFirst()
        page.performScrollToNode(hasText("Valori per porzione"))
        page.performScrollToNode(hasText("CC BY-SA 4.0", substring = true))
        shot("24-valori")
        compose.onNodeWithText("contati 10 g a porzione", substring = true).assertExists()
        compose.onNodeWithText("Adatta ai tuoi obiettivi: più fibre.").assertExists()
    }

    @Test
    fun `le fonti dicono da dove vengono ricette e valori`() {
        prepared()
        launch()
        waitFor("Restano")
        tab("Profilo")
        waitFor("Fonti e licenze")
        compose.onNodeWithText("Fonti e licenze").performScrollTo().performClick()
        waitFor("Public Domain Recipes")
        compose.onNodeWithText("60 ricette, licenza CC BY-SA 4.0", substring = true).assertExists()
        compose.onNodeWithText("USDA", substring = true).assertExists()
        shot("25-fonti")
    }

    @Test
    fun `con caratteri grandi le azioni restano raggiungibili`() {
        prepared()
        launch(fontScale = 1.6f)
        waitFor("Restano")
        shot("15-home-caratteri-grandi")
        tab("Lista")
        waitFor("0 su ")
        shot("16-lista-caratteri-grandi")
        assertTrue(compose.onAllNodes(isToggleable()).fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithText("Aggiungi un prodotto").assertIsDisplayed()
    }

    @Test
    fun `cambiando cucina e obiettivi l'app chiede se rinnovare la settimana`() {
        prepared(Profile(cap = "20121", preferredChain = ChainId.LIDL, weeklyBudgetCents = 20_000))
        val before = space
        launch()
        waitFor("Restano")
        tab("Profilo")
        waitFor("Cucine e obiettivi")
        compose.onNodeWithText("Cucine e obiettivi").performClick()
        waitFor("Cucine che ti piacciono")
        compose.onNodeWithText("Italiana", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("Più fibre").performScrollTo().performClick()
        compose.onNodeWithText("Salva").performClick()
        waitFor("Cambio anche questa settimana?")
        shot("26-rinnova")
        assertEquals(before.user, space.user)
        compose.onNodeWithText("Cambia le ricette").performClick()
        until { space.profile.cuisines == setOf(CuisineFamily.ITALIAN) }
        val families = space.plan!!.meals.map { space.catalog.recipes.getValue(it.recipeId!!).family }
        assertEquals(List(14) { CuisineFamily.ITALIAN }, families)
        assertTrue(space.averageNutrition!!.fiber > before.averageNutrition!!.fiber)
    }

    @Test
    fun `il tema parte chiaro, si cambia dal profilo e resta salvato`() {
        prepared()
        launch()
        waitFor("Restano")
        assertEquals(lightScheme.background, corner())
        tab("Profilo")
        compose.onNodeWithText("Scuro").performScrollTo().performClick()
        until { runBlocking { app.preferences.theme.first() } == ThemeChoice.DARK }
        for (section in listOf("Home", "Piano", "Lista", "Supermercati", "Profilo")) {
            tab(section)
            compose.waitForIdle()
            assertEquals(darkScheme.background, corner(), section)
        }
        compose.onNodeWithText("Chiaro").performScrollTo().performClick()
        until { corner() == lightScheme.background }
    }

    @Test
    @Config(qualifiers = "it-w393dp-h1900dp-320dpi")
    fun `tutte le schermate con il tema chiaro`() = tour(ThemeChoice.LIGHT, "chiaro")

    @Test
    @Config(qualifiers = "it-w393dp-h1900dp-320dpi")
    fun `tutte le schermate con il tema scuro`() = tour(ThemeChoice.DARK, "scuro")

    @Test
    @Config(qualifiers = "it-w320dp-h568dp-320dpi")
    fun `tutte le schermate su un telefono piccolo con caratteri ingranditi`() = tour(ThemeChoice.LIGHT, "piccolo", 1.15f)

    /** Il colore in alto a sinistra: il fondo della schermata. */
    private fun corner(): Color = compose.onRoot().captureToImage().toPixelMap()[2, 2]

    /** Apre ogni schermata, controlla che il fondo sia quello del tema e ne salva l'immagine da guardare. */
    private fun tour(theme: ThemeChoice, folder: String, fontScale: Float = 1f) {
        prepared(Profile(cap = "20121", weeklyBudgetCents = 9000, preferredChain = ChainId.LIDL, otherChains = setOf(ChainId.COOP), avoidAllergens = setOf(Allergen.PEANUTS), cuisines = setOf(CuisineFamily.ITALIAN, CuisineFamily.MEDITERRANEAN)))
        val offered = space.list.lines.filter { !it.ingredient.loose }.take(3)
        val today = space.today
        // Prezzi inventati solo per questa prova: uno pieno e due in offerta, uno per catena scelta.
        runBlocking {
            for ((index, line) in offered.withIndex()) app.prices.add(
                PriceRecord(
                    if (index == 2) ChainId.COOP else ChainId.LIDL, line.id, 1.49 + index, line.ingredient.packSizes.first(), today, PriceOrigin.USER, "Prova",
                    isPromo = index > 0, regularPrice = 3.99, validTo = if (index > 0) today.plusDays(5) else null,
                ),
            )
            app.repository.edit { space ->
                space.plan!!.meals.first().slot.let { slot -> space.user.copy(plan = space.plan!!.copy(meals = space.plan!!.meals.map { if (it.slot == slot) it.copy(done = true) else it })) }
            }
        }
        launch(theme, fontScale)
        waitFor("Restano")
        val background = if (theme == ThemeChoice.DARK) darkScheme.background else lightScheme.background
        fun look(name: String) {
            shot("$folder/$name")
            assertEquals(background, corner(), name)
        }
        look("01-home")
        compose.onNodeWithText("Cerca un piatto o un ingrediente").performClick()
        waitFor("ricette adatte a te")
        look("02-ricerca")
        compose.onNodeWithContentDescription("Indietro").performClick()
        waitFor("Apri la ricetta")
        compose.onNodeWithText("Apri la ricetta").performScrollTo().performClick()
        waitFor("Allergeni")
        look("03-ricetta")
        compose.onNodeWithContentDescription("Indietro").performClick()
        waitFor("Restano")
        tab("Piano")
        waitFor("Spesa prevista")
        look("04-piano")
        compose.onNodeWithContentDescription("Altre azioni").performClick()
        compose.onNodeWithText("Nuova settimana").performClick()
        waitFor("Il piano attuale viene sostituito")
        shot("$folder/18-nuova-settimana")
        compose.onNodeWithText("Annulla").performClick()
        compose.onAllNodesWithContentDescription("Scambia cena").onFirst().performScrollTo().performClick()
        waitFor("Più economiche")
        look("05-cambia")
        compose.onNodeWithContentDescription("Indietro").performClick()
        tab("Lista")
        waitFor("Nel carrello €")
        look("06-lista")
        tab("Supermercati")
        waitFor("Dove vai")
        look("07-supermercati")
        compose.onNodeWithText("Lidl").performClick()
        waitFor("Prezzi verificati per la tua lista")
        shot("$folder/08-catena")
        back()
        tab("Profilo")
        waitFor("Aspetto")
        look("09-profilo")
        for ((index, page) in listOf("Chi mangia e quando", "Budget e supermercati", "Cucine e obiettivi", "Dieta, allergie, esclusioni", "Dispensa", "Prezzi che hai segnato", "Account", "Fonti e licenze").withIndex()) {
            compose.onNodeWithText(page).performScrollTo().performClick()
            compose.onNodeWithContentDescription("Indietro").assertIsDisplayed()
            look("${10 + index}-${page.lowercase().replace(Regex("[ ,]+"), "-")}")
            compose.onNodeWithContentDescription("Indietro").performClick()
            waitFor("Aspetto")
        }
    }

    @Test
    fun `senza un piano ogni sezione dice che cosa fare`() {
        runBlocking {
            app.catalogs.load()
            app.repository.edit { UserData(Profile()) }
        }
        launch()
        waitFor("La settimana è ancora vuota")
        shot("27-home-vuota")
        tab("Lista")
        waitFor("Vai al piano")
        shot("28-lista-vuota")
        compose.onNodeWithText("Vai al piano").performClick()
        waitFor("Nessun piano")
        shot("29-piano-vuoto")
        compose.onNodeWithText("Prepara la settimana").performClick()
        waitFor("Restano")
        assertEquals(14, space.plan!!.meals.size)
    }

    /** Chiude il foglio aperto, come il tasto Indietro. */
    private fun back() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
}
