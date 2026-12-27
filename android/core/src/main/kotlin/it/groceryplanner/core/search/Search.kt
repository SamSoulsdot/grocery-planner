package it.groceryplanner.core.search

import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.Allergen
import it.groceryplanner.core.model.Catalog
import it.groceryplanner.core.model.Diet
import it.groceryplanner.core.model.Ingredient
import it.groceryplanner.core.model.NutritionGoal
import it.groceryplanner.core.model.PlannedMeal
import it.groceryplanner.core.model.Recipe
import it.groceryplanner.core.model.family
import it.groceryplanner.core.plan.RecipeFilter
import it.groceryplanner.core.shopping.ShoppingLine
import java.text.Normalizer
import java.util.Locale

/**
 * Una domanda scritta a parole: "pollo veloce", "ceci senza cipolla", "vegetariano 20 minuti".
 * Le parole riconosciute diventano filtri, le altre si cercano nei nomi.
 */
class Query(val text: String) {
    /** Parole da trovare, senza accenti e senza desinenza. */
    val words: List<String>

    /** Ingredienti o allergeni che non ci devono essere, come li ha scritti l'utente. */
    val without: List<String>
    val maxMinutes: Int?
    val diet: Diet?
    val goals: Set<NutritionGoal>

    init {
        val found = mutableListOf<String>()
        val excluded = mutableListOf<String>()
        val wanted = mutableSetOf<NutritionGoal>()
        var minutes: Int? = null
        var limit: Diet? = null
        val tokens = tokens(text)
        var i = 0
        while (i < tokens.size) {
            val token = tokens[i]
            val next = tokens.getOrNull(i + 1)
            val number = token.toIntOrNull()
            when {
                token == "senza" && next != null -> {
                    excluded += next
                    i++
                }
                number != null && next != null && next.startsWith("min") -> {
                    minutes = number
                    i++
                }
                QUICK.any(token::startsWith) -> minutes = minOf(minutes ?: QUICK_MINUTES, QUICK_MINUTES)
                token.startsWith("vegetarian") -> limit = minOf(limit ?: Diet.VEGETARIAN, Diet.VEGETARIAN)
                token.startsWith("vegan") -> limit = Diet.VEGAN
                else -> GOALS.entries.firstOrNull { (stem, _) -> token.startsWith(stem) }?.let { wanted += it.value } ?: run { if (token !in NOISE) found += stem(token) }
            }
            i++
        }
        words = found
        without = excluded
        maxMinutes = minutes
        diet = limit
        goals = wanted
    }

    val isEmpty: Boolean get() = words.isEmpty() && !hasFilters
    val hasFilters: Boolean get() = without.isNotEmpty() || maxMinutes != null || diet != null || goals.isNotEmpty()

    /** Come è stata capita la domanda, da mostrare all'utente. */
    val explanation: List<String>
        get() = listOfNotNull(
            maxMinutes?.let { "al massimo $it minuti" },
            when (diet) {
                Diet.VEGAN -> "vegane"
                Diet.VEGETARIAN -> "vegetariane"
                else -> null
            },
        ) + without.map { "senza $it" } + goals.map { it.label.lowercase() }

    /** Ogni parola deve essere l'inizio di una parola di almeno uno dei testi. */
    fun matches(vararg texts: String): Boolean {
        if (words.isEmpty()) return true
        val haystack = texts.flatMap(::tokens)
        return words.all { word -> haystack.any { it.startsWith(word) } }
    }

    fun matches(recipe: Recipe, catalog: Catalog): Boolean {
        if (maxMinutes != null && recipe.prudentMinutes > maxMinutes) return false
        if (diet != null && recipe.diet > diet) return false
        if (goals.any { goal -> (recipe.nutrition?.let(goal::score) ?: 0.0) < GOAL_THRESHOLD }) return false
        val ingredients = recipe.ingredients.map { catalog.ingredient(it.ingredientId).name }
        if (without.any { excluded(it, recipe, ingredients) }) return false
        return matches(recipe.title, recipe.cuisine, recipe.family.label, recipe.kind.label, *ingredients.toTypedArray())
    }

    /** Gli ingredienti trovati con parole che non sono né nel titolo né nella cucina. */
    fun because(recipe: Recipe, catalog: Catalog): List<String> {
        val said = tokens("${recipe.title} ${recipe.cuisine} ${recipe.family.label} ${recipe.kind.label}")
        val missing = words.filter { word -> said.none { it.startsWith(word) } }
        return missing.mapNotNull { word -> recipe.ingredients.map { catalog.ingredient(it.ingredientId).name }.firstOrNull { name -> tokens(name).any { it.startsWith(word) } } }.distinct()
    }

    private fun excluded(word: String, recipe: Recipe, ingredients: List<String>): Boolean {
        val stem = stem(word)
        val allergens = recipe.allergens + recipe.possibleAllergens
        return ingredients.any { name -> tokens(name).any { it.startsWith(stem) } } ||
            allergens.any { allergen -> tokens(allergen.label).any { it.startsWith(stem) } } ||
            (stem == stem("lattosio") && Allergen.MILK in allergens) || (stem == stem("carne") && recipe.diet > Diet.FISH)
    }

    companion object {
        const val QUICK_MINUTES = 30
        private const val GOAL_THRESHOLD = 0.6
        private val QUICK = listOf("veloc", "rapid", "svelt")
        private val GOALS = mapOf(
            "protei" to NutritionGoal.PROTEIN, "fibr" to NutritionGoal.FIBER, "vitamin" to NutritionGoal.VITAMINS,
            "ferro" to NutritionGoal.IRON, "calcio" to NutritionGoal.CALCIUM, "bilanciat" to NutritionGoal.BALANCED, "equilibrat" to NutritionGoal.BALANCED,
        )
        private val NOISE = setOf(
            "con", "di", "al", "alla", "allo", "ai", "agli", "alle", "e", "il", "lo", "la", "i", "gli", "le", "un", "una", "in", "da", "per", "del", "della", "piu",
            "ricetta", "ricette", "piatto", "piatti", "cucina", "qualcosa", "ricco", "ricca", "ricchi", "ricche", "minuti", "fatto", "fatta", "a", "o", "ed",
        )
        private val ACCENTS = Regex("\\p{M}+")
        private val SEPARATORS = Regex("[^a-z0-9]+")

        private fun tokens(text: String): List<String> =
            Normalizer.normalize(text.lowercase(Locale.ITALY), Normalizer.Form.NFD).replace(ACCENTS, "").split(SEPARATORS).filter { it.isNotEmpty() }

        /** "pomodori" e "pomodoro" diventano "pomodor"; le parole corte restano intere. */
        private fun stem(word: String): String = if (word.length > 4 && word.last() in "aeiou") word.dropLast(1).removeSuffix("h").removeSuffix("i") else word
    }
}

data class RecipeMatch(
    val recipe: Recipe,
    /** Rispetta allergie, dieta, tempo ed esclusioni del profilo. */
    val allowed: Boolean,
    val planned: Boolean,
    /** Ingredienti che rispondono alla domanda, quando il titolo non basta a spiegarlo. */
    val because: List<String>,
)

data class SearchResults(
    val query: Query, val meals: List<Pair<PlannedMeal, Recipe>>, val lines: List<ShoppingLine>, val pantry: List<Ingredient>, val recipes: List<RecipeMatch>,
) {
    val isEmpty: Boolean get() = meals.isEmpty() && lines.isEmpty() && pantry.isEmpty() && recipes.isEmpty()
}

/** Cerca in tutto quello che l'app sa: piano, lista, dispensa e ricettario. Le ricette adatte vengono prima. */
fun Workspace.search(text: String): SearchResults {
    val query = Query(text)
    val planned = plan?.meals.orEmpty().mapNotNull { it.recipeId }.toSet()
    // Con i soli filtri ("veloce") prodotti e dispensa non c'entrano.
    val products = query.words.isNotEmpty() && !query.hasFilters
    val recipes = catalog.recipes.values.filter { it.verified && query.matches(it, catalog) }
        .map { RecipeMatch(it, RecipeFilter.allowed(it, profile), it.id in planned, query.because(it, catalog)) }
        .sortedWith(compareBy({ !it.allowed }, { !query.matches(it.recipe.title) }, { it.recipe.title }))
    val meals = if (query.isEmpty) emptyList() else plan?.meals.orEmpty().sortedBy { it.slot }.mapNotNull { meal ->
        meal.recipeId?.let(catalog.recipes::get)?.takeIf { query.matches(it, catalog) }?.let { meal to it }
    }
    return SearchResults(
        query = query, meals = meals,
        lines = if (products) list.lines.filter { query.matches(it.ingredient.name) } else emptyList(),
        pantry = if (products) pantry.items.mapNotNull { catalog.ingredients[it.ingredientId] }.filter { query.matches(it.name) }.sortedBy { it.name } else emptyList(),
        recipes = recipes,
    )
}
