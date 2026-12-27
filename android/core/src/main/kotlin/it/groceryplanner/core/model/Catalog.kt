package it.groceryplanner.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Configurazione unica per tutti i documenti dell'app: i campi nuovi non rompono le versioni vecchie. */
val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

@Serializable
enum class MeasureUnit(val symbol: String) {
    @SerialName("g") GRAM("g"),
    @SerialName("ml") MILLILITRE("ml"),
    @SerialName("pz") PIECE("pz"),
}

/** I 14 allergeni del Regolamento (UE) 1169/2011. */
@Serializable
enum class Allergen(val label: String) {
    @SerialName("glutine") GLUTEN("Glutine"),
    @SerialName("crostacei") CRUSTACEANS("Crostacei"),
    @SerialName("uova") EGGS("Uova"),
    @SerialName("pesce") FISH("Pesce"),
    @SerialName("arachidi") PEANUTS("Arachidi"),
    @SerialName("soia") SOY("Soia"),
    @SerialName("latte") MILK("Latte e lattosio"),
    @SerialName("guscio") NUTS("Frutta a guscio"),
    @SerialName("sedano") CELERY("Sedano"),
    @SerialName("senape") MUSTARD("Senape"),
    @SerialName("sesamo") SESAME("Sesamo"),
    @SerialName("solfiti") SULPHITES("Solfiti"),
    @SerialName("lupini") LUPIN("Lupini"),
    @SerialName("molluschi") MOLLUSCS("Molluschi"),
}

/** Ordine crescente: ogni livello comprende i precedenti. */
@Serializable
enum class Diet {
    @SerialName("vegan") VEGAN,
    @SerialName("vegetarian") VEGETARIAN,
    @SerialName("fish") FISH,
    @SerialName("meat") MEAT,
}

@Serializable
enum class RecipeKind(val label: String) {
    @SerialName("primo") FIRST("Primo"),
    @SerialName("secondo") SECOND("Secondo"),
    @SerialName("piatto_unico") SINGLE("Piatto unico"),
    @SerialName("zuppa") SOUP("Zuppa"),
    /** Porzioni da accompagnamento: si può scegliere a mano, il piano non lo propone come pasto. */
    @SerialName("contorno") SIDE("Contorno"),
    @SerialName("colazione") BREAKFAST("Colazione"),
}

@Serializable
data class PriceReference(
    val id: String,
    val kind: String,
    val source: String,
    val url: String? = null,
    val area: String,
    val period: String,
    val note: String,
)

/** Prezzo di riferimento in euro per grammo, millilitro o pezzo. È sempre una stima. */
@Serializable
data class ReferencePrice(val perUnit: Double, val referenceId: String)

@Serializable
data class Ingredient(
    val id: String,
    val name: String,
    val department: String,
    val unit: MeasureUnit,
    val diet: Diet,
    val allergens: Set<Allergen>,
    val possibleAllergens: Set<Allergen>,
    val pieceAmount: Double? = null,
    val density: Double? = null,
    val loose: Boolean,
    val packSizes: List<Double>,
    val shelfDays: Int? = null,
    val referencePrice: ReferencePrice,
)

@Serializable
data class RecipeIngredient(
    val ingredientId: String,
    /** null quando la fonte non indica una dose ("quanto basta"). */
    val amount: Double? = null,
    val sourceText: String,
    val note: String? = null,
)

@Serializable
data class OmittedIngredient(val sourceText: String, val reason: String)

@Serializable
data class RecipeSource(
    val name: String,
    val author: String? = null,
    val url: String,
    val license: String,
    val licenseUrl: String,
    val retrievedOn: String,
    val sha256: String,
    /** Che cosa ha cambiato l'app rispetto all'originale, quando la licenza chiede di dirlo. */
    val notice: String? = null,
)

@Serializable
data class Recipe(
    val id: String,
    val title: String,
    val cuisine: String,
    val kind: RecipeKind,
    val servings: Int,
    val prepMinutes: Int? = null,
    val cookMinutes: Int? = null,
    val restMinutes: Int = 0,
    val totalMinutes: Int,
    val difficulty: String,
    val diet: Diet,
    val flags: Set<String> = emptySet(),
    val allergens: Set<Allergen>,
    val possibleAllergens: Set<Allergen>,
    val ingredients: List<RecipeIngredient>,
    val steps: List<String>,
    val omitted: List<OmittedIngredient> = emptyList(),
    val source: RecipeSource,
    val verified: Boolean,
    /** Per porzione. null se per una parte importante degli ingredienti mancano dose o valori. */
    val nutrition: Nutrition? = null,
    /** Dosi presunte dietro i valori, per gli ingredienti che la fonte lascia a piacere. */
    val nutritionNote: String? = null,
) {
    val containsAlcohol: Boolean get() = "alcol" in flags
    val mayUseAnimalRennet: Boolean get() = "caglio_animale" in flags

    /** La fonte non dice quanto dura la preparazione: [totalMinutes] è solo la parte dichiarata. */
    val timeIsPartial: Boolean get() = prepMinutes == null

    /** Tempo da usare nei filtri: con la preparazione ignota si resta larghi, per non promettere piatti troppo veloci. */
    val prudentMinutes: Int get() = totalMinutes + if (timeIsPartial) UNKNOWN_PREP_MINUTES else 0

    companion object {
        const val UNKNOWN_PREP_MINUTES = 15
    }
}

@Serializable
data class CatalogData(
    val version: String,
    val schemaVersion: Int,
    val priceReferences: List<PriceReference>,
    val ingredients: List<Ingredient>,
    val recipes: List<Recipe>,
)

/** Catalogo indicizzato. Rifiuta dati incoerenti invece di ignorarli. */
class Catalog(val data: CatalogData) {
    val ingredients: Map<String, Ingredient> = data.ingredients.associateBy { it.id }
    val recipes: Map<String, Recipe> = data.recipes.filter { it.verified }.associateBy { it.id }
    val references: Map<String, PriceReference> = data.priceReferences.associateBy { it.id }

    init {
        require(data.schemaVersion == SUPPORTED_SCHEMA) { "Versione del catalogo non supportata: ${data.schemaVersion}" }
        for (recipe in recipes.values) {
            require(recipe.servings > 0) { "${recipe.id}: porzioni non valide" }
            val rows = recipe.ingredients.map {
                requireNotNull(ingredients[it.ingredientId]) { "${recipe.id}: ingrediente ${it.ingredientId} assente" }
            }
            // Difesa in profondità: la scheda deve dichiarare ogni allergene dei suoi ingredienti.
            val declared = recipe.allergens + recipe.possibleAllergens
            require(rows.all { declared.containsAll(it.allergens + it.possibleAllergens) }) {
                "${recipe.id}: allergeni incompleti"
            }
            require(rows.all { it.diet <= recipe.diet }) { "${recipe.id}: dieta incoerente" }
        }
        require(ingredients.values.all { it.referencePrice.referenceId in references }) { "Prezzo senza riferimento" }
    }

    fun ingredient(id: String): Ingredient = ingredients.getValue(id)

    companion object {
        const val SUPPORTED_SCHEMA = 1

        fun parse(json: String): Catalog = Catalog(AppJson.decodeFromString<CatalogData>(json))
    }
}
